package app.welisten.localroom.protocol

import app.welisten.localroom.model.RoomInfo

/** Body of `POST /api/join`. */
data class JoinRequest(
    val pin: String,
    val deviceName: String,
    val protocolVersion: Int = 1,
)

/** Body of a successful `POST /api/join` response. */
data class JoinResponse(
    val memberId: String,
    val sessionToken: String,
    val room: RoomInfo,
)
