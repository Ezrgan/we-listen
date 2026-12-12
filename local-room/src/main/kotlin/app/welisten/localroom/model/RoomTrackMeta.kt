package app.welisten.localroom.model

/**
 * Metadata required to identify and download a track inside a room.
 *
 * `sha256` is the content hash used both for deduplication and for local storage paths.
 */
data class RoomTrackMeta(
    val sha256: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long,
    val mimeType: String,
    val sizeBytes: Long,
    val hasArtwork: Boolean = false,
)
