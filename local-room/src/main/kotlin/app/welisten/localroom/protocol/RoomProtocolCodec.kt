package app.welisten.localroom.protocol

import app.welisten.localroom.model.PlaybackState
import app.welisten.localroom.model.QueueItem
import app.welisten.localroom.model.RoomInfo
import app.welisten.localroom.model.RoomMember
import app.welisten.localroom.model.RoomTrackMeta
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Error thrown when a payload is not a valid protocol message. */
class ProtocolException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * JSON codec for the WebSocket envelope and the HTTP DTOs defined in
 * `docs/ARQUITECTURA.md`. All messages use the plain shape
 * `{ "type": "...", "payload": { ... } }`.
 */
object RoomProtocolCodec {

    // ---------------------------------------------------------------------
    // WebSocket envelope
    // ---------------------------------------------------------------------

    fun encode(message: WsMessage): String = encodeToJson(message).toString()

    fun encodeToJson(message: WsMessage): JSONObject {
        val payload = when (message) {
            is PingMessage -> JSONObject()
                .put("seq", message.seq)
                .put("t1", message.t1)

            is QueueAddMessage -> JSONObject()
                .put("trackHash", message.trackHash)
                .put("meta", message.meta.toQueueAddMetaJson())

            is TrackReadyMessage -> JSONObject()
                .put("trackHash", message.trackHash)

            LeaveMessage -> JSONObject()

            is WelcomeMessage -> JSONObject()
                .put("roomInfo", message.roomInfo.toJson())
                .put("members", message.members.membersToJson())
                .put("queue", message.queue.queueItemsToJson())
                .put("playbackState", message.playbackState?.toJson() ?: JSONObject.NULL)
                .put("readyByTrack", message.readyByTrack.toJson())

            is PongMessage -> JSONObject()
                .put("seq", message.seq)
                .put("t1", message.t1)
                .put("t2", message.t2)
                .put("t3", message.t3)

            is QueueUpdatedMessage -> JSONObject()
                .put("version", message.version)
                .put("queue", message.queue.queueItemsToJson())

            is MemberUpdatedMessage -> JSONObject()
                .put("members", message.members.membersToJson())

            is PlayScheduledMessage -> JSONObject()
                .put("queueItemId", message.queueItemId)
                .put("trackHash", message.trackHash)
                .put("positionMs", message.positionMs)
                .put("startAtHostMs", message.startAtHostMs)
                .put("playbackSeq", message.playbackSeq)

            is PauseAtMessage -> JSONObject()
                .put("positionMs", message.positionMs)
                .put("atHostMs", message.atHostMs)
                .put("playbackSeq", message.playbackSeq)

            is SeekScheduledMessage -> JSONObject()
                .put("positionMs", message.positionMs)
                .put("startAtHostMs", message.startAtHostMs)
                .put("isPlaying", message.isPlaying)
                .put("playbackSeq", message.playbackSeq)

            is SyncHeartbeatMessage -> JSONObject()
                .put("queueItemId", message.queueItemId)
                .put("positionMs", message.positionMs)
                .put("hostNowMs", message.hostNowMs)
                .put("isPlaying", message.isPlaying)
                .put("playbackSeq", message.playbackSeq)

            is ErrorMessage -> JSONObject()
                .put("code", message.code)
                .put("message", message.message)

            is RoomClosedMessage -> JSONObject()
                .put("reason", message.reason)
        }

        return JSONObject()
            .put("type", message.type)
            .put("payload", payload)
    }

    fun decode(json: String): WsMessage =
        try {
            decode(JSONObject(json))
        } catch (e: JSONException) {
            throw ProtocolException("Malformed protocol JSON", e)
        }

    fun decode(json: JSONObject): WsMessage {
        val type = json.optString("type", "")
        if (type.isBlank()) {
            throw ProtocolException("Protocol message without type")
        }
        val payload = json.optJSONObject("payload")
            ?: throw ProtocolException("Protocol message $type without payload")

        return try {
            when (type) {
                MessageType.PING -> PingMessage(
                    seq = payload.getLong("seq"),
                    t1 = payload.getLong("t1"),
                )

                MessageType.QUEUE_ADD -> {
                    // El contrato solo envía `trackHash` fuera de `meta`; el hash
                    // dentro de la metadata es redundante y se ignora al decodificar.
                    val trackHash = payload.getString("trackHash")
                    QueueAddMessage(
                        trackHash = trackHash,
                        meta = payload.getJSONObject("meta").toRoomTrackMeta(sha256Override = trackHash),
                    )
                }

                MessageType.TRACK_READY -> TrackReadyMessage(
                    trackHash = payload.getString("trackHash"),
                )

                MessageType.LEAVE -> LeaveMessage

                MessageType.WELCOME -> WelcomeMessage(
                    roomInfo = payload.getJSONObject("roomInfo").toRoomInfo(),
                    members = payload.getJSONArray("members").toRoomMembers(),
                    queue = payload.getJSONArray("queue").toQueueItems(),
                    playbackState = payload.optPlaybackState("playbackState"),
                    readyByTrack = payload.getJSONObject("readyByTrack").toReadyByTrack(),
                )

                MessageType.PONG -> PongMessage(
                    seq = payload.getLong("seq"),
                    t1 = payload.getLong("t1"),
                    t2 = payload.getLong("t2"),
                    t3 = payload.getLong("t3"),
                )

                MessageType.QUEUE_UPDATED -> QueueUpdatedMessage(
                    version = payload.getInt("version"),
                    queue = payload.getJSONArray("queue").toQueueItems(),
                )

                MessageType.MEMBER_UPDATED -> MemberUpdatedMessage(
                    members = payload.getJSONArray("members").toRoomMembers(),
                )

                MessageType.PLAY_SCHEDULED -> PlayScheduledMessage(
                    queueItemId = payload.getString("queueItemId"),
                    trackHash = payload.getString("trackHash"),
                    positionMs = payload.getLong("positionMs"),
                    startAtHostMs = payload.getLong("startAtHostMs"),
                    playbackSeq = payload.getInt("playbackSeq"),
                )

                MessageType.PAUSE_AT -> PauseAtMessage(
                    positionMs = payload.getLong("positionMs"),
                    atHostMs = payload.getLong("atHostMs"),
                    playbackSeq = payload.getInt("playbackSeq"),
                )

                MessageType.SEEK_SCHEDULED -> SeekScheduledMessage(
                    positionMs = payload.getLong("positionMs"),
                    startAtHostMs = payload.getLong("startAtHostMs"),
                    isPlaying = payload.getBoolean("isPlaying"),
                    playbackSeq = payload.getInt("playbackSeq"),
                )

                MessageType.SYNC_HEARTBEAT -> SyncHeartbeatMessage(
                    queueItemId = payload.getString("queueItemId"),
                    positionMs = payload.getLong("positionMs"),
                    hostNowMs = payload.getLong("hostNowMs"),
                    isPlaying = payload.getBoolean("isPlaying"),
                    playbackSeq = payload.getInt("playbackSeq"),
                )

                MessageType.ERROR -> ErrorMessage(
                    code = payload.getString("code"),
                    message = payload.getString("message"),
                )

                MessageType.ROOM_CLOSED -> RoomClosedMessage(
                    reason = payload.getString("reason"),
                )

                else -> throw ProtocolException("Unknown message type: $type")
            }
        } catch (e: JSONException) {
            throw ProtocolException("Invalid payload for message $type", e)
        }
    }

    // ---------------------------------------------------------------------
    // HTTP DTOs
    // ---------------------------------------------------------------------

    fun encodeJoinRequest(request: JoinRequest): String =
        JSONObject()
            .put("pin", request.pin)
            .put("deviceName", request.deviceName)
            .put("protocolVersion", request.protocolVersion)
            .toString()

    fun decodeJoinRequest(json: String): JoinRequest =
        try {
            val obj = JSONObject(json)
            JoinRequest(
                pin = obj.getString("pin"),
                deviceName = obj.getString("deviceName"),
                protocolVersion = obj.optInt("protocolVersion", 1),
            )
        } catch (e: JSONException) {
            throw ProtocolException("Malformed join request", e)
        }

    fun encodeJoinResponse(response: JoinResponse): String =
        JSONObject()
            .put("memberId", response.memberId)
            .put("sessionToken", response.sessionToken)
            .put("room", response.room.toJson())
            .toString()

    fun decodeJoinResponse(json: String): JoinResponse =
        try {
            val obj = JSONObject(json)
            JoinResponse(
                memberId = obj.getString("memberId"),
                sessionToken = obj.getString("sessionToken"),
                room = obj.getJSONObject("room").toRoomInfo(),
            )
        } catch (e: JSONException) {
            throw ProtocolException("Malformed join response", e)
        }
}

// ---------------------------------------------------------------------------
// Model JSON mapping
// ---------------------------------------------------------------------------

private fun RoomInfo.toJson(): JSONObject =
    JSONObject()
        .put("roomId", roomId)
        .put("name", name)
        .put("hostDeviceName", hostDeviceName)
        .put("hostAddress", hostAddress)
        .put("port", port)
        .put("protocolVersion", protocolVersion)

private fun JSONObject.toRoomInfo(): RoomInfo =
    RoomInfo(
        roomId = getString("roomId"),
        name = getString("name"),
        hostDeviceName = getString("hostDeviceName"),
        hostAddress = getString("hostAddress"),
        port = getInt("port"),
        protocolVersion = getInt("protocolVersion"),
    )

private fun RoomMember.toJson(): JSONObject =
    JSONObject()
        .put("memberId", memberId)
        .put("name", name)
        .put("isHost", isHost)
        .put("isConnected", isConnected)
        .put("rttMs", rttMs)

private fun JSONObject.toRoomMember(): RoomMember =
    RoomMember(
        memberId = getString("memberId"),
        name = getString("name"),
        isHost = getBoolean("isHost"),
        isConnected = getBoolean("isConnected"),
        rttMs = getLong("rttMs"),
    )

private fun RoomTrackMeta.toJson(): JSONObject =
    JSONObject()
        .put("sha256", sha256)
        .put("title", title)
        .put("artist", artist)
        .put("album", album ?: JSONObject.NULL)
        .put("durationMs", durationMs)
        .put("mimeType", mimeType)
        .put("sizeBytes", sizeBytes)
        .put("hasArtwork", hasArtwork)

private fun RoomTrackMeta.toQueueAddMetaJson(): JSONObject =
    JSONObject()
        .put("title", title)
        .put("artist", artist)
        .put("album", album ?: JSONObject.NULL)
        .put("durationMs", durationMs)
        .put("mimeType", mimeType)
        .put("sizeBytes", sizeBytes)
        .put("hasArtwork", hasArtwork)

private fun JSONObject.toRoomTrackMeta(sha256Override: String? = null): RoomTrackMeta =
    RoomTrackMeta(
        sha256 = sha256Override ?: getString("sha256"),
        title = getString("title"),
        artist = getString("artist"),
        album = if (isNull("album")) null else getString("album"),
        durationMs = getLong("durationMs"),
        mimeType = getString("mimeType"),
        sizeBytes = getLong("sizeBytes"),
        hasArtwork = getBoolean("hasArtwork"),
    )

private fun QueueItem.toJson(): JSONObject =
    JSONObject()
        .put("itemId", itemId)
        .put("track", track.toJson())
        .put("addedByMemberId", addedByMemberId)
        .put("addedByName", addedByName)
        .put("addedAtHostMs", addedAtHostMs)

private fun JSONObject.toQueueItem(): QueueItem =
    QueueItem(
        itemId = getString("itemId"),
        track = getJSONObject("track").toRoomTrackMeta(),
        addedByMemberId = getString("addedByMemberId"),
        addedByName = getString("addedByName"),
        addedAtHostMs = getLong("addedAtHostMs"),
    )

private fun PlaybackState.toJson(): JSONObject =
    JSONObject()
        .put("queueItemId", queueItemId)
        .put("trackHash", trackHash)
        .put("isPlaying", isPlaying)
        .put("positionMs", positionMs)
        .put("anchorHostMs", anchorHostMs)
        .put("playbackSeq", playbackSeq)

private fun JSONObject.toPlaybackState(): PlaybackState =
    PlaybackState(
        queueItemId = getString("queueItemId"),
        trackHash = getString("trackHash"),
        isPlaying = getBoolean("isPlaying"),
        positionMs = getLong("positionMs"),
        anchorHostMs = getLong("anchorHostMs"),
        playbackSeq = getInt("playbackSeq"),
    )

private fun List<RoomMember>.membersToJson(): JSONArray =
    JSONArray().also { array -> forEach { array.put(it.toJson()) } }

private fun List<QueueItem>.queueItemsToJson(): JSONArray =
    JSONArray().also { array -> forEach { array.put(it.toJson()) } }

private fun Map<String, Set<String>>.toJson(): JSONObject =
    JSONObject().also { obj ->
        forEach { (trackHash, members) -> obj.put(trackHash, JSONArray(members)) }
    }

private fun JSONArray.toRoomMembers(): List<RoomMember> =
    (0 until length()).map { getJSONObject(it).toRoomMember() }

private fun JSONArray.toQueueItems(): List<QueueItem> =
    (0 until length()).map { getJSONObject(it).toQueueItem() }

private fun JSONObject.toReadyByTrack(): Map<String, Set<String>> {
    val result = linkedMapOf<String, Set<String>>()
    val keys = keys()
    while (keys.hasNext()) {
        val key = keys.next()
        val array = getJSONArray(key)
        result[key] = (0 until array.length()).map { array.getString(it) }.toSet()
    }
    return result
}

private fun JSONObject.optPlaybackState(name: String): PlaybackState? =
    if (!has(name) || isNull(name)) null else getJSONObject(name).toPlaybackState()
