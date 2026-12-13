package app.welisten.localroom.model

/**
 * Result of the NTP-style clock filter.
 *
 * `hostTimeMs ~= clientTimeMs + offsetMs`. `minRttMs` is the smallest RTT of the
 * samples used to build the estimate and `updatedAtLocalMs` the client monotonic
 * instant of the last accepted sample.
 */
data class ClockEstimate(
    val offsetMs: Long,
    val minRttMs: Long,
    val sampleCount: Int,
    val updatedAtLocalMs: Long,
)
