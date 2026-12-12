package app.welisten.localroom.model

/** An entry of the shared, ordered queue owned by the Host. */
data class QueueItem(
    val itemId: String,
    val track: RoomTrackMeta,
    val addedByMemberId: String,
    val addedByName: String,
    val addedAtHostMs: Long,
)
