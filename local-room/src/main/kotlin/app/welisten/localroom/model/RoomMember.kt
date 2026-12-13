package app.welisten.localroom.model

/** A phone participating in a local room. */
data class RoomMember(
    val memberId: String,
    val name: String,
    val isHost: Boolean,
    val isConnected: Boolean,
    val rttMs: Long = 0L,
)
