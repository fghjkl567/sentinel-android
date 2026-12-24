package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseFloorCalibratorTest {

    @Test
    fun cyclesAdjustableDurationAndComputesMedianBaselineAndDelta() {
        val calibrator = NoiseFloorCalibrator()
        assertEquals(5, calibrator.clearAll().durationSec)

        val cycled = calibrator.cycleDuration()
        assertEquals(10, cycled.durationSec)

        val custom = calibrator.setDurationSec(3)
        assertEquals(3, custom.durationSec)

        val started = calibrator.start(nowMs = 1_000L)
        assertTrue(started.isCalibrating)
        assertEquals(0f, started.progress, 0.001f)

        calibrator.observe(-52.0, 2_000L)
        calibrator.observe(-50.0, 2_500L)
        calibrator.observe(-12.0, 3_000L) // transient spike rejected by median
        val mid = calibrator.observe(-51.0, 3_500L)
        assertTrue(mid.isCalibrating)

        val done = calibrator.observe(-49.0, 4_000L)
        assertFalse(done.isCalibrating)
        assertEquals(1f, done.progress, 0.001f)
        assertEquals(-50.0, done.baselineDbfs!!, 0.01)
        assertEquals(5, done.sampleCount)
        assertEquals(6.5, done.deltaDb(-43.5)!!, 0.01)
        assertEquals(-2.0, done.deltaDb(-52.0)!!, 0.01)
    }

    @Test
    fun cancelKeepsPreviousBaselineAndClearAllResetsIt() {
        val calibrator = NoiseFloorCalibrator(3)
        calibrator.start(0L)
        calibrator.observe(-48.0, 3_000L)

        calibrator.start(4_000L)
        calibrator.observe(-20.0, 4_500L)
        val cancelled = calibrator.cancel()
        assertFalse(cancelled.isCalibrating)
        assertEquals(-48.0, cancelled.baselineDbfs!!, 0.01)

        val cleared = calibrator.clearAll()
        assertNull(cleared.baselineDbfs)
        assertNull(cleared.deltaDb(-40.0))
    }
}
