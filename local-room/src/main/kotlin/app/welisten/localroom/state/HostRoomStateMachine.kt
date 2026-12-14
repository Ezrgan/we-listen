package app.welisten.localroom.state

import app.welisten.localroom.clock.LEAD_TIME_MS
import app.welisten.localroom.clock.MonotonicClock
import app.welisten.localroom.model.PlaybackState
import app.welisten.localroom.model.QueueItem
import app.welisten.localroom.model.RoomInfo
import app.welisten.localroom.model.RoomMember
import app.welisten.localroom.model.RoomSnapshot
import app.welisten.localroom.model.RoomTrackMeta
import app.welisten.localroom.model.TrackTransferStatus
import kotlin.math.max

/**
 * Máquina de estados autoritativa del Host.
 *
 * Mantiene miembros, cola compartida, versión de cola, estado de reproducción y el
 * conjunto de miembros que ya tienen copia local de cada pista (`readyByTrack`).
 *
 * Reglas de permisos (ver `docs/ARQUITECTURA.md` §3):
 * - Host y Clientes pueden añadir a la cola, reportar `TRACK_READY` y salir.
 * - Solo el Host puede borrar, reordenar, controlar la reproducción, expulsar y cerrar.
 *
 * Cualquier operación rechazada devuelve [RoomResult.Failure] y **no muta el estado**.
 * Todos los accesos son seguros entre hilos.
 */
class HostRoomStateMachine(
    val roomInfo: RoomInfo,
    hostId: String,
    hostName: String,
    private val clock: MonotonicClock,
    private val maxMembers: Int = MAX_ROOM_MEMBERS,
) {
    private val hostMemberId: String = hostId.also {
        require(it.isNotBlank()) { "hostId must not be blank" }
    }
    private val members = mutableListOf(
        RoomMember(
            memberId = hostMemberId,
            name = hostName,
            isHost = true,
            isConnected = true,
        ),
    )
    private val queue = mutableListOf<QueueItem>()
    private val readyByTrack = linkedMapOf<String, MutableSet<String>>()

    private var queueVersionValue = 0
    private var playbackValue: PlaybackState? = null
    private var playbackSeqValue = 0
    private var nextItemId = 1
    private var closed = false

    init {
        require(maxMembers >= 2) { "maxMembers must allow a Host and at least one client" }
    }

    // ---------------------------------------------------------------------
    // Estado observable
    // ---------------------------------------------------------------------

    @get:Synchronized
    val membersSnapshot: List<RoomMember>
        get() = members.toList()

    @get:Synchronized
    val queueSnapshot: List<QueueItem>
        get() = queue.toList()

    @get:Synchronized
    val queueVersion: Int
        get() = queueVersionValue

    @get:Synchronized
    val playback: PlaybackState?
        get() = playbackValue

    @get:Synchronized
    val playbackSeq: Int
        get() = playbackSeqValue

    @get:Synchronized
    val isClosed: Boolean
        get() = closed

    @get:Synchronized
    val readyMembersByTrack: Map<String, Set<String>>
        get() = readyByTrack.mapValues { (_, value) -> value.toSet() }

    @Synchronized
    fun snapshot(trackStatuses: Map<String, TrackTransferStatus> = emptyMap()): RoomSnapshot =
        RoomSnapshot(
            info = roomInfo,
            members = members.toList(),
            queue = queue.toList(),
            playback = playbackValue,
            trackStatuses = trackStatuses.toMap(),
        )

    // ---------------------------------------------------------------------
    // Miembros
    // ---------------------------------------------------------------------

    @Synchronized
    fun join(memberId: String, name: String): RoomResult<RoomMember> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        if (memberId.isBlank() || name.isBlank()) {
            return failure(RoomErrorCode.INVALID_ARGUMENT, "memberId and name must not be blank")
        }
        if (members.any { it.memberId == memberId }) {
            return failure(RoomErrorCode.MEMBER_EXISTS, "Member $memberId already joined")
        }
        if (members.size >= maxMembers) {
            return failure(RoomErrorCode.ROOM_FULL, "Room reached its $maxMembers member limit")
        }
        val member = RoomMember(
            memberId = memberId,
            name = name,
            isHost = false,
            isConnected = true,
        )
        members += member
        return RoomResult.Success(member)
    }

    @Synchronized
    fun leave(memberId: String): RoomResult<Unit> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val member = findMember(memberId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $memberId")
        if (member.isHost) {
            closed = true
            return RoomResult.Success(Unit)
        }
        removeMemberInternal(memberId)
        return RoomResult.Success(Unit)
    }

    @Synchronized
    fun kickMember(actorId: String, targetId: String): RoomResult<Unit> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val actor = findMember(actorId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $actorId")
        if (!actor.isHost) return failure(RoomErrorCode.HOST_ONLY, "Only the Host can kick members")
        if (targetId == hostMemberId) {
            return failure(RoomErrorCode.INVALID_ARGUMENT, "The Host cannot be kicked")
        }
        if (findMember(targetId) == null) {
            return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $targetId")
        }
        removeMemberInternal(targetId)
        return RoomResult.Success(Unit)
    }

    /** Actualiza el RTT medido para un miembro (usado por el heartbeat de conexión). */
    @Synchronized
    fun updateMemberRtt(memberId: String, rttMs: Long): RoomResult<Unit> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        if (rttMs < 0L) {
            return failure(RoomErrorCode.INVALID_ARGUMENT, "rttMs must not be negative")
        }
        val index = members.indexOfFirst { it.memberId == memberId }
        if (index < 0) return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $memberId")
        members[index] = members[index].copy(rttMs = rttMs)
        return RoomResult.Success(Unit)
    }

    // ---------------------------------------------------------------------
    // Cola compartida
    // ---------------------------------------------------------------------

    @Synchronized
    fun addToQueue(memberId: String, meta: RoomTrackMeta): RoomResult<QueueItem> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val member = findMember(memberId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $memberId")
        validateTrackMeta(meta)?.let { return it }
        if (queue.any { it.track.sha256 == meta.sha256 }) {
            return failure(RoomErrorCode.QUEUE_ITEM_EXISTS, "Track ${meta.sha256} is already queued")
        }
        val item = QueueItem(
            itemId = "q_${nextItemId++}",
            track = meta,
            addedByMemberId = member.memberId,
            addedByName = member.name,
            addedAtHostMs = clock.nowMs(),
        )
        queue += item
        queueVersionValue += 1
        return RoomResult.Success(item)
    }

    @Synchronized
    fun removeFromQueue(actorId: String, itemId: String): RoomResult<QueueItem> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val actor = findMember(actorId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $actorId")
        if (!actor.isHost) return failure(RoomErrorCode.HOST_ONLY, "Only the Host can remove queue items")
        val index = queue.indexOfFirst { it.itemId == itemId }
        if (index < 0) return failure(RoomErrorCode.UNKNOWN_QUEUE_ITEM, "Unknown queue item $itemId")
        val removed = queue.removeAt(index)
        queueVersionValue += 1
        if (playbackValue?.queueItemId == itemId) {
            playbackValue = null
        }
        if (queue.none { it.track.sha256 == removed.track.sha256 } &&
            playbackValue?.trackHash != removed.track.sha256
        ) {
            readyByTrack.remove(removed.track.sha256)
        }
        return RoomResult.Success(removed)
    }

    @Synchronized
    fun moveQueueItem(actorId: String, itemId: String, targetIndex: Int): RoomResult<Unit> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val actor = findMember(actorId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $actorId")
        if (!actor.isHost) return failure(RoomErrorCode.HOST_ONLY, "Only the Host can reorder the queue")
        val index = queue.indexOfFirst { it.itemId == itemId }
        if (index < 0) return failure(RoomErrorCode.UNKNOWN_QUEUE_ITEM, "Unknown queue item $itemId")
        if (targetIndex !in queue.indices) {
            return failure(RoomErrorCode.INVALID_ARGUMENT, "targetIndex $targetIndex is out of bounds")
        }
        if (index == targetIndex) return RoomResult.Success(Unit)
        val item = queue.removeAt(index)
        queue.add(targetIndex, item)
        queueVersionValue += 1
        return RoomResult.Success(Unit)
    }

    /** Registra que un miembro ya tiene copia local verificada de una pista. */
    @Synchronized
    fun markTrackReady(memberId: String, trackHash: String): RoomResult<Unit> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        findMember(memberId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $memberId")
        if (!SHA256_REGEX.matches(trackHash)) {
            return failure(RoomErrorCode.INVALID_ARGUMENT, "Invalid sha256")
        }
        val known = queue.any { it.track.sha256 == trackHash } ||
            playbackValue?.trackHash == trackHash
        if (!known) return failure(RoomErrorCode.UNKNOWN_TRACK, "Unknown track $trackHash")
        readyByTrack.getOrPut(trackHash) { linkedSetOf() } += memberId
        return RoomResult.Success(Unit)
    }

    /** `true` si todos los miembros actuales ya reportaron la pista como lista. */
    @Synchronized
    fun isTrackReadyForEveryone(trackHash: String): Boolean {
        if (members.isEmpty()) return false
        val ready = readyByTrack[trackHash] ?: return false
        return members.all { it.memberId in ready }
    }

    @Synchronized
    fun readyMembersFor(trackHash: String): Set<String> =
        readyByTrack[trackHash]?.toSet() ?: emptySet()

    // ---------------------------------------------------------------------
    // Reproducción (solo Host)
    // ---------------------------------------------------------------------

    /**
     * Inicia o reanuda la reproducción. Si [queueItemId] es `null` reanuda la pista actual
     * o, si no hay ninguna, empieza la primera de la cola.
     */
    @Synchronized
    fun play(
        actorId: String,
        queueItemId: String? = null,
        positionMs: Long = 0L,
    ): RoomResult<PlaybackState> {
        hostOnly(actorId)?.let { return it }
        if (queue.isEmpty()) return failure(RoomErrorCode.EMPTY_QUEUE, "Queue is empty")

        val current = playbackValue
        val item = when {
            queueItemId != null -> queue.firstOrNull { it.itemId == queueItemId }
                ?: return failure(RoomErrorCode.UNKNOWN_QUEUE_ITEM, "Unknown queue item $queueItemId")

            current != null && queue.any { it.itemId == current.queueItemId } ->
                queue.first { it.itemId == current.queueItemId }

            else -> queue.first()
        }
        // Reproducir sin pista explícita sobre algo que ya suena es un no-op:
        // no se reinicia la pista ni se incrementa la secuencia.
        if (queueItemId == null && current != null && current.isPlaying &&
            current.queueItemId == item.itemId
        ) {
            return RoomResult.Success(current)
        }
        val resumeCurrent = queueItemId == null && current != null &&
            current.queueItemId == item.itemId && !current.isPlaying
        val startPosition = if (resumeCurrent) current.positionMs else clampPosition(positionMs, item)

        return RoomResult.Success(
            newPlayback(
                item = item,
                isPlaying = true,
                positionMs = startPosition,
                anchorHostMs = clock.nowMs() + LEAD_TIME_MS,
            ),
        )
    }

    @Synchronized
    fun pause(actorId: String): RoomResult<PlaybackState> {
        hostOnly(actorId)?.let { return it }
        val current = playbackValue
            ?: return failure(RoomErrorCode.NOTHING_PLAYING, "Nothing is playing")
        val now = clock.nowMs()
        val position = if (current.isPlaying) {
            current.positionMs + max(0L, now - current.anchorHostMs)
        } else {
            current.positionMs
        }
        return RoomResult.Success(
            newPlayback(
                item = requireQueueItem(current.queueItemId),
                isPlaying = false,
                positionMs = position,
                anchorHostMs = now,
            ),
        )
    }

    @Synchronized
    fun seek(actorId: String, positionMs: Long): RoomResult<PlaybackState> {
        hostOnly(actorId)?.let { return it }
        val current = playbackValue
            ?: return failure(RoomErrorCode.NOTHING_PLAYING, "Nothing is playing")
        val item = requireQueueItem(current.queueItemId)
        val now = clock.nowMs()
        return RoomResult.Success(
            newPlayback(
                item = item,
                isPlaying = current.isPlaying,
                positionMs = clampPosition(positionMs, item),
                anchorHostMs = if (current.isPlaying) now + LEAD_TIME_MS else now,
            ),
        )
    }

    @Synchronized
    fun next(actorId: String): RoomResult<PlaybackState> {
        hostOnly(actorId)?.let { return it }
        val current = playbackValue
            ?: return failure(RoomErrorCode.NOTHING_PLAYING, "Nothing is playing")
        val index = queue.indexOfFirst { it.itemId == current.queueItemId }
        if (index < 0) return failure(RoomErrorCode.UNKNOWN_QUEUE_ITEM, "Current item is not in queue")
        if (index + 1 >= queue.size) {
            return failure(RoomErrorCode.END_OF_QUEUE, "Already at the last queue item")
        }
        val item = queue[index + 1]
        return RoomResult.Success(
            newPlayback(
                item = item,
                isPlaying = true,
                positionMs = 0L,
                anchorHostMs = clock.nowMs() + LEAD_TIME_MS,
            ),
        )
    }

    @Synchronized
    fun previous(actorId: String): RoomResult<PlaybackState> {
        hostOnly(actorId)?.let { return it }
        val current = playbackValue
            ?: return failure(RoomErrorCode.NOTHING_PLAYING, "Nothing is playing")
        val index = queue.indexOfFirst { it.itemId == current.queueItemId }
        if (index < 0) return failure(RoomErrorCode.UNKNOWN_QUEUE_ITEM, "Current item is not in queue")
        val item = if (index > 0) queue[index - 1] else queue[index]
        return RoomResult.Success(
            newPlayback(
                item = item,
                isPlaying = true,
                positionMs = 0L,
                anchorHostMs = clock.nowMs() + LEAD_TIME_MS,
            ),
        )
    }

    @Synchronized
    fun closeRoom(actorId: String): RoomResult<Unit> {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val actor = findMember(actorId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $actorId")
        if (!actor.isHost) return failure(RoomErrorCode.HOST_ONLY, "Only the Host can close the room")
        closed = true
        playbackValue = null
        return RoomResult.Success(Unit)
    }

    // ---------------------------------------------------------------------
    // Internos
    // ---------------------------------------------------------------------

    private fun findMember(memberId: String): RoomMember? =
        members.firstOrNull { it.memberId == memberId }

    private fun removeMemberInternal(memberId: String) {
        members.removeAll { it.memberId == memberId }
        readyByTrack.values.forEach { it.remove(memberId) }
    }

    private fun hostOnly(actorId: String): RoomResult.Failure? {
        if (closed) return failure(RoomErrorCode.ROOM_CLOSED, "Room is closed")
        val actor = findMember(actorId)
            ?: return failure(RoomErrorCode.UNKNOWN_MEMBER, "Unknown member $actorId")
        if (!actor.isHost) return failure(RoomErrorCode.HOST_ONLY, "Only the Host can control playback")
        return null
    }

    private fun newPlayback(
        item: QueueItem,
        isPlaying: Boolean,
        positionMs: Long,
        anchorHostMs: Long,
    ): PlaybackState {
        playbackSeqValue += 1
        val state = PlaybackState(
            queueItemId = item.itemId,
            trackHash = item.track.sha256,
            isPlaying = isPlaying,
            positionMs = positionMs,
            anchorHostMs = anchorHostMs,
            playbackSeq = playbackSeqValue,
        )
        playbackValue = state
        return state
    }

    private fun requireQueueItem(itemId: String): QueueItem =
        queue.first { it.itemId == itemId }

    private fun clampPosition(positionMs: Long, item: QueueItem): Long {
        val upper = if (item.track.durationMs > 0L) item.track.durationMs else Long.MAX_VALUE
        return positionMs.coerceIn(0L, upper)
    }

    private fun validateTrackMeta(meta: RoomTrackMeta): RoomResult.Failure? = when {
        !SHA256_REGEX.matches(meta.sha256) ->
            failure(RoomErrorCode.INVALID_ARGUMENT, "Invalid sha256")

        meta.title.isBlank() ->
            failure(RoomErrorCode.INVALID_ARGUMENT, "Track title must not be blank")

        meta.durationMs < 0L || meta.sizeBytes < 0L ->
            failure(RoomErrorCode.INVALID_ARGUMENT, "Track duration and size must not be negative")

        else -> null
    }

    private fun failure(code: String, message: String): RoomResult.Failure =
        RoomResult.Failure(RoomError(code = code, message = message))

    companion object {
        /** Límite de miembros por sala (Host incluido), ver `docs/ARQUITECTURA.md` §8. */
        const val MAX_ROOM_MEMBERS: Int = 10

        private val SHA256_REGEX = Regex("^[a-f0-9]{64}$")
    }
}
