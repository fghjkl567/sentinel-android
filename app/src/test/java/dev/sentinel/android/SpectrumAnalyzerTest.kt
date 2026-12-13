package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumAnalyzerTest {
    @Test
    fun dominantToneIsReportedInItsFrequencyBand() {
        val sampleRate = 16_000
        val frequency = 1_000.0
        val samples = ShortArray(2_048) { index ->
            (12_000.0 * sin(2.0 * PI * frequency * index / sampleRate)).toInt().toShort()
        }

        val levels = SpectrumAnalyzer.analyze(samples, samples.size, sampleRate)

        assertEquals(7, levels.size)
        assertEquals(3, levels.indices.maxByOrNull { levels[it] })
        assertTrue(levels[3] > levels[0])
    }

    @Test
    fun silentInputReturnsFloorForEveryBand() {
        val levels = SpectrumAnalyzer.analyze(ShortArray(2_048), 2_048, 16_000)

        assertEquals(7, levels.size)
        assertTrue(levels.all { it == -120.0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSampleCount() {
        SpectrumAnalyzer.analyze(ShortArray(16), 17, 16_000)
    }
}
