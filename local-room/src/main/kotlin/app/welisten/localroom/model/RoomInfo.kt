package app.welisten.localroom.model

/**
 * Identity and network coordinates of a local room.
 *
 * `hostAddress` is the LAN address announced by the Host and `port` the HTTP/WS port.
 */
data class RoomInfo(
    val roomId: String,
    val name: String,
    val hostDeviceName: String,
    val hostAddress: String,
    val port: Int,
    val protocolVersion: Int = 1,
)
