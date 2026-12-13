package app.welisten.localroom

import app.welisten.localroom.clock.MonotonicClock

/** Manually advanceable monotonic clock for deterministic tests. */
class FakeClock(
    var now: Long = 0L,
) : MonotonicClock {
    override fun nowMs(): Long = now

    fun advanceBy(deltaMs: Long) {
        now += deltaMs
    }
}
