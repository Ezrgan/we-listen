package app.welisten.localroom.clock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ClockSynchronizerTest {

    /** Genera los cuatro timestamps NTP con retardos explícitos de ida y vuelta. */
    private fun sample(
        t1: Long,
        offsetMs: Long,
        forwardMs: Long = 10L,
        serviceMs: Long = 5L,
        backwardMs: Long = 10L,
    ): LongArray {
        val t2 = t1 + offsetMs + forwardMs
        val t3 = t2 + serviceMs
        val t4 = t1 + forwardMs + serviceMs + backwardMs
        return longArrayOf(t1, t2, t3, t4)
    }

    private fun add(sync: ClockSynchronizer, sample: LongArray) {
        sync.addSample(sample[0], sample[1], sample[2], sample[3])
    }

    @Test
    fun `rtt and offset follow the NTP formulas`() {
        val sync = ClockSynchronizer()
        val estimate = sync.addSample(*sample(t1 = 1_000L, offsetMs = 500L))

        requireNotNull(estimate)
        assertEquals(500L, estimate.offsetMs)
        assertEquals(20L, estimate.minRttMs)
        assertEquals(1, estimate.sampleCount)
    }

    @Test
    fun `negative rtt samples are discarded`() {
        val sync = ClockSynchronizer()
        val estimate = sync.addSample(t1 = 100L, t2 = 200L, t3 = 400L, t4 = 110L)

        assertNull(estimate)
        assertNull(sync.estimate())
        assertEquals(0, sync.sampleCount())
    }

    @Test
    fun `samples with rtt at or above two seconds are discarded`() {
        val sync = ClockSynchronizer()
        val exactlyTwoSeconds = sample(t1 = 1_000L, offsetMs = 10L, forwardMs = 1_500L, backwardMs = 500L)
        assertNull(sync.addSample(*exactlyTwoSeconds))
        assertEquals(0, sync.sampleCount())

        val valid = sample(t1 = 1_000L, offsetMs = 10L, forwardMs = 1_000L, backwardMs = 999L)
        requireNotNull(sync.addSample(*valid))
        assertEquals(1, sync.sampleCount())
    }

    @Test
    fun `sliding window keeps only the last eight valid samples`() {
        val sync = ClockSynchronizer()
        repeat(10) { index ->
            add(sync, sample(t1 = 1_000L + index * 1_000L, offsetMs = index.toLong()))
        }

        val estimate = requireNotNull(sync.estimate())
        assertEquals(8, estimate.sampleCount)
        // Las tres muestras mas rapidas de la ventana (offsets 2, 3 y 4) median 3.
        assertEquals(3L, estimate.offsetMs)
    }

    @Test
    fun `estimate uses the median of the three fastest samples and ignores outliers`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 1_000L, offsetMs = 900L, forwardMs = 950L, backwardMs = 950L))
        add(sync, sample(t1 = 2_000L, offsetMs = 10L, forwardMs = 50L, backwardMs = 50L))
        add(sync, sample(t1 = 3_000L, offsetMs = 20L, forwardMs = 25L, backwardMs = 25L))
        add(sync, sample(t1 = 4_000L, offsetMs = 30L, forwardMs = 20L, backwardMs = 20L))
        add(sync, sample(t1 = 5_000L, offsetMs = 40L, forwardMs = 45L, backwardMs = 45L))
        add(sync, sample(t1 = 6_000L, offsetMs = 50L, forwardMs = 40L, backwardMs = 40L))

        val estimate = requireNotNull(sync.estimate())
        // Top 3 por RTT: 20 ms (offset 30), 40 ms (offset 50), 45 ms (offset 40).
        assertEquals(30L, estimate.offsetMs)
        assertEquals(40L, estimate.minRttMs)
        assertEquals(6, estimate.sampleCount)
        assertEquals(6_085L, estimate.updatedAtLocalMs)
    }

    @Test
    fun `jitter with zero mean does not change the offset estimate`() {
        val sync = ClockSynchronizer()
        val jitter = longArrayOf(15L, 5L, 25L, 10L, 35L, 20L, 45L, 30L)
        jitter.forEachIndexed { index, extra ->
            add(
                sync,
                sample(
                    t1 = 1_000L + index * 2_000L,
                    offsetMs = 250L,
                    forwardMs = extra,
                    backwardMs = extra,
                ),
            )
        }

        val estimate = requireNotNull(sync.estimate())
        assertEquals(250L, estimate.offsetMs)
        assertEquals(5L * 2, estimate.minRttMs)
    }

    @Test
    fun `project start waits for the scheduled host instant without bluetooth offset`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 250L))

        val start = sync.projectStart(
            startAtHostMs = 10_000L,
            positionMs = 1_500L,
            localNowMs = 8_000L,
        )

        assertEquals(9_750L, start.localStartMs)
        assertEquals(1_500L, start.targetPositionMs)
        assertFalse(start.startImmediately)
        assertEquals(1_750L, start.waitMs)
    }

    @Test
    fun `bluetooth offset advances the local start`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 250L))

        val start = sync.projectStart(
            startAtHostMs = 10_000L,
            positionMs = 0L,
            localNowMs = 8_000L,
            bluetoothOffsetMs = 120L,
        )

        assertEquals(9_630L, start.localStartMs)
        assertFalse(start.startImmediately)
        assertEquals(1_630L, start.waitMs)
    }

    @Test
    fun `late start projects the position instead of waiting`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 250L))

        val start = sync.projectStart(
            startAtHostMs = 10_000L,
            positionMs = 1_500L,
            localNowMs = 10_000L,
            bluetoothOffsetMs = 100L,
        )

        assertEquals(9_650L, start.localStartMs)
        assertTrue(start.startImmediately)
        assertEquals(1_850L, start.targetPositionMs)
        assertEquals(0L, start.waitMs)
    }

    @Test
    fun `start exactly at local time fires immediately without projection`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 250L))

        val start = sync.projectStart(
            startAtHostMs = 10_000L,
            positionMs = 700L,
            localNowMs = 9_750L,
        )

        assertTrue(start.startImmediately)
        assertEquals(700L, start.targetPositionMs)
    }

    @Test
    fun `expected position accounts for clock and bluetooth offsets`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 250L))

        val expected = sync.expectedPositionMs(
            positionMs = 10_000L,
            hostNowMs = 5_000L,
            localNowMs = 6_000L,
            bluetoothOffsetMs = 50L,
        )

        assertEquals(11_300L, expected)
    }

    @Test
    fun `drift inside the deadband does nothing`() {
        val sync = ClockSynchronizer()

        listOf(-35L, -10L, 0L, 10L, 35L).forEach { drift ->
            val action = sync.driftAction(actualPositionMs = 1_000L + drift, expectedPositionMs = 1_000L)
            assertEquals("drift $drift", DriftMode.NONE, action.mode)
            assertEquals(1.0f, action.playbackSpeed)
            assertNull(action.seekToPositionMs)
        }
    }

    @Test
    fun `micro adjustment slows down when ahead and speeds up when behind`() {
        val sync = ClockSynchronizer()

        val ahead = sync.driftAction(actualPositionMs = 1_100L, expectedPositionMs = 1_000L)
        assertEquals(DriftMode.SPEED_ADJUST, ahead.mode)
        assertEquals(0.98f, ahead.playbackSpeed)

        val behind = sync.driftAction(actualPositionMs = 900L, expectedPositionMs = 1_000L)
        assertEquals(DriftMode.SPEED_ADJUST, behind.mode)
        assertEquals(1.02f, behind.playbackSpeed)
    }

    @Test
    fun `two hundred fifty milliseconds still micro adjust and one more hard seeks`() {
        val sync = ClockSynchronizer()

        val soft = sync.driftAction(actualPositionMs = 1_250L, expectedPositionMs = 1_000L)
        assertEquals(DriftMode.SPEED_ADJUST, soft.mode)
        assertEquals(0.98f, soft.playbackSpeed)

        val hard = sync.driftAction(actualPositionMs = 1_251L, expectedPositionMs = 1_000L)
        assertEquals(DriftMode.HARD_SEEK, hard.mode)
        assertEquals(1.0f, hard.playbackSpeed)
        assertEquals(1_000L, hard.seekToPositionMs)

        val hardBehind = sync.driftAction(actualPositionMs = 700L, expectedPositionMs = 1_000L)
        assertEquals(DriftMode.HARD_SEEK, hardBehind.mode)
        assertEquals(1_000L, hardBehind.seekToPositionMs)
    }

    @Test
    fun `speed returns to normal once inside twenty milliseconds`() {
        val sync = ClockSynchronizer()

        val restored = sync.driftAction(
            actualPositionMs = 1_019L,
            expectedPositionMs = 1_000L,
            currentSpeed = 1.02f,
        )
        assertEquals(DriftMode.NONE, restored.mode)
        assertEquals(1.0f, restored.playbackSpeed)

        val stillAdjusting = sync.driftAction(
            actualPositionMs = 1_025L,
            expectedPositionMs = 1_000L,
            currentSpeed = 1.02f,
        )
        assertEquals(DriftMode.NONE, stillAdjusting.mode)
        assertEquals(1.02f, stillAdjusting.playbackSpeed)
    }

    @Test
    fun `reset clears samples and estimate`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 100L))
        requireNotNull(sync.estimate())

        sync.reset()

        assertNull(sync.estimate())
        assertEquals(0, sync.sampleCount())
        try {
            sync.toLocalTime(1_000L)
            fail("toLocalTime must fail without an estimate")
        } catch (expected: IllegalStateException) {
            assertEquals(true, expected.message!!.contains("estimate"))
        }
    }

    @Test
    fun `host and local time conversions are inverse`() {
        val sync = ClockSynchronizer()
        add(sync, sample(t1 = 0L, offsetMs = 300L))

        assertEquals(1_300L, sync.toHostTime(1_000L))
        assertEquals(1_000L, sync.toLocalTime(1_300L))
        assertEquals(900L, sync.toLocalTime(1_300L, bluetoothOffsetMs = 100L))
    }
}
