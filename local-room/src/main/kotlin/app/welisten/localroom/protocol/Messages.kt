package app.welisten.localroom.protocol

import app.welisten.localroom.model.PlaybackState
import app.welisten.localroom.model.QueueItem
import app.welisten.localroom.model.RoomInfo
import app.welisten.localroom.model.RoomMember
import app.welisten.localroom.model.RoomTrackMeta

/** Wire type strings used by the `{ "type": ..., "payload": ... }` envelope. */
object MessageType {
    // Client -> Host
    const val PING = "PING"
    const val QUEUE_ADD = "QUEUE_ADD"
    const val TRACK_READY = "TRACK_READY"
    const val LEAVE = "LEAVE"

    // Host -> Client
    const val WELCOME = "WELCOME"
    const val PONG = "PONG"
    const val QUEUE_UPDATED = "QUEUE_UPDATED"
    const val MEMBER_UPDATED = "MEMBER_UPDATED"
    const val PLAY_SCHEDULED = "PLAY_SCHEDULED"
    const val PAUSE_AT = "PAUSE_AT"
    const val SEEK_SCHEDULED = "SEEK_SCHEDULED"
    const val SYNC_HEARTBEAT = "SYNC_HEARTBEAT"
    const val ERROR = "ERROR"
    const val ROOM_CLOSED = "ROOM_CLOSED"
}

/** A WebSocket envelope message. */
sealed class WsMessage {
    abstract val type: String
}

sealed class ClientToHostMessage : WsMessage()

sealed class HostToClientMessage : WsMessage()

data class PingMessage(
    val seq: Long,
    val t1: Long,
) : ClientToHostMessage() {
    override val type: String get() = MessageType.PING
}

data class QueueAddMessage(
    val trackHash: String,
    val meta: RoomTrackMeta,
) : ClientToHostMessage() {
    override val type: String get() = MessageType.QUEUE_ADD
}

data class TrackReadyMessage(
    val trackHash: String,
) : ClientToHostMessage() {
    override val type: String get() = MessageType.TRACK_READY
}

data object LeaveMessage : ClientToHostMessage() {
    override val type: String get() = MessageType.LEAVE
}

data class WelcomeMessage(
    val roomInfo: RoomInfo,
    val members: List<RoomMember>,
    val queue: List<QueueItem>,
    val playbackState: PlaybackState?,
    val readyByTrack: Map<String, Set<String>>,
) : HostToClientMessage() {
    override val type: String get() = MessageType.WELCOME
}

data class PongMessage(
    val seq: Long,
    val t1: Long,
    val t2: Long,
    val t3: Long,
) : HostToClientMessage() {
    override val type: String get() = MessageType.PONG
}

data class QueueUpdatedMessage(
    val version: Int,
    val queue: List<QueueItem>,
) : HostToClientMessage() {
    override val type: String get() = MessageType.QUEUE_UPDATED
}

data class MemberUpdatedMessage(
    val members: List<RoomMember>,
) : HostToClientMessage() {
    override val type: String get() = MessageType.MEMBER_UPDATED
}

data class PlayScheduledMessage(
    val queueItemId: String,
    val trackHash: String,
    val positionMs: Long,
    val startAtHostMs: Long,
    val playbackSeq: Int,
) : HostToClientMessage() {
    override val type: String get() = MessageType.PLAY_SCHEDULED
}

data class PauseAtMessage(
    val positionMs: Long,
    val atHostMs: Long,
    val playbackSeq: Int,
) : HostToClientMessage() {
    override val type: String get() = MessageType.PAUSE_AT
}

data class SeekScheduledMessage(
    val positionMs: Long,
    val startAtHostMs: Long,
    val isPlaying: Boolean,
    val playbackSeq: Int,
) : HostToClientMessage() {
    override val type: String get() = MessageType.SEEK_SCHEDULED
}

data class SyncHeartbeatMessage(
    val queueItemId: String,
    val positionMs: Long,
    val hostNowMs: Long,
    val isPlaying: Boolean,
    val playbackSeq: Int,
) : HostToClientMessage() {
    override val type: String get() = MessageType.SYNC_HEARTBEAT
}

data class ErrorMessage(
    val code: String,
    val message: String,
) : HostToClientMessage() {
    override val type: String get() = MessageType.ERROR
}

data class RoomClosedMessage(
    val reason: String,
) : HostToClientMessage() {
    override val type: String get() = MessageType.ROOM_CLOSED
}
