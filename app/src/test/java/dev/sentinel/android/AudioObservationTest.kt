package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class AudioObservationTest {
    @Test
    fun partialReadsAccumulateWithoutSendingOneSampleToFft() {
        val frame = PcmFrameBuffer(4)
        frame.samples[0] = 7
        assertFalse(frame.advance(1))
        assertEquals(1, frame.filled)
        assertEquals(3, frame.remaining)
        frame.samples[1] = 8
        frame.samples[2] = 9
        frame.samples[3] = 10
        assertTrue(frame.advance(3))
        assertArrayEquals(shortArrayOf(7, 8, 9, 10), frame.samples)
        frame.reset()
        assertEquals(4, frame.remaining)
        frame.clear()
        assertArrayEquals(ShortArray(4), frame.samples)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsReadBeyondRemainingCapacity() {
        val frame = PcmFrameBuffer(4)
        frame.advance(3)
        frame.advance(2)
    }

    @Test
    fun rmsCrossingsUseHysteresisAndTrackSessionPeak() {
        val summary = listOf(-45.0, -30.0, -29.0, -31.0, -30.0, -33.0, -28.0)
            .fold(AudioLevelSummary()) { state, level -> state.observe(level, -30.0) }
        assertEquals(2, summary.crossings)
        assertEquals(-28.0, summary.peakDbfs!!, 0.0)
        assertNull(AudioLevelSummary().peakDbfs)
    }

    @Test
    fun silenceDoesNotTriggerThreshold() {
        val summary = AudioLevelSummary().observe(-120.0, -60.0)
        assertEquals(0, summary.crossings)
        assertEquals(-120.0, summary.peakDbfs!!, 0.0)
    }
}
