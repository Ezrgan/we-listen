package app.welisten.localroom.model

/** Complete room state sent to a client on join or reconnection. */
data class RoomSnapshot(
    val info: RoomInfo,
    val members: List<RoomMember>,
    val queue: List<QueueItem>,
    val playback: PlaybackState?,
    val trackStatuses: Map<String, TrackTransferStatus>,
)
