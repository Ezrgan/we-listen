package app.welisten.localroom.model

/** Per-track transfer status tracked by each client. */
sealed class TrackTransferStatus {
    data object Pending : TrackTransferStatus()

    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long,
    ) : TrackTransferStatus()

    data object Ready : TrackTransferStatus()

    data class Failed(val reason: String) : TrackTransferStatus()
}
