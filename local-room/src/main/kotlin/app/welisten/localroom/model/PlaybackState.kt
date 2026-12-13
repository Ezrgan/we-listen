package app.welisten.localroom.model

/**
 * Authoritative playback state held by the Host.
 *
 * `anchorHostMs` is the Host monotonic instant the position refers to and
 * `playbackSeq` monotonically increases with every playback command so clients
 * can discard stale messages.
 */
data class PlaybackState(
    val queueItemId: String,
    val trackHash: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val anchorHostMs: Long,
    val playbackSeq: Int,
)
