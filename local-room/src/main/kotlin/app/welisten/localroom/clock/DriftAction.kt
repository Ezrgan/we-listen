package app.welisten.localroom.clock

/** Action the client must apply to keep playback aligned with the Host. */
sealed interface DriftAction {
    /** Within the dead zone: leave the player untouched. */
    data object None : DriftAction

    /** Micro-adjust playback speed until the drift falls back under 20 ms. */
    data class SpeedAdjust(val speed: Float) : DriftAction

    /** Seek directly to the expected Host position. */
    data class HardSeek(val targetPositionMs: Long) : DriftAction
}

/** Resolved scheduled start for the local player. */
data class ScheduledStart(
    val localStartMs: Long,
    val immediate: Boolean,
    val targetPositionMs: Long,
)
