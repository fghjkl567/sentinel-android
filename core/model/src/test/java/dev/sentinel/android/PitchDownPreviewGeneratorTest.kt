package dev.sentinel.android

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PitchDownPreviewGeneratorTest {

    @Test
    fun mapsUltrasonicFrequencyIntoSafeAudibleRange() {
        assertEquals(2_000.0, PitchDownPreviewGenerator.mappedAudibleFrequencyHz(18_500.0), 0.1)
        assertEquals(1_000.0, PitchDownPreviewGenerator.mappedAudibleFrequencyHz(17_500.0), 0.1)
        assertEquals(400.0, PitchDownPreviewGenerator.mappedAudibleFrequencyHz(16_000.0), 0.1)
    }

    @Test
    fun fillsFadedLowAmplitudePreviewBuffer() {
        val buf = ShortArray(11_025)
        PitchDownPreviewGenerator.fillPreviewPcm16(buf, 44_100, 18_200.0, modulated = true)
        assertEquals(0, buf.first().toInt())
        assertTrue(abs(buf.last().toInt()) < 50)
        val peak = buf.maxOf { abs(it.toInt()) }
        assertTrue("Expected audible peak, got $peak", peak in 2_000..9_000)
    }
}
