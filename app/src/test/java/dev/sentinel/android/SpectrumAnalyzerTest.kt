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
        val samples = ShortArray(2_048) { index ->
            (12_000.0 * sin(2.0 * PI * 1_000.0 * index / sampleRate)).toInt().toShort()
        }
        val levels = SpectrumAnalyzer.analyze(samples, samples.size, sampleRate)
        assertEquals(7, levels.size)
        assertEquals(3, levels.indices.maxByOrNull { levels[it] })
        assertTrue(levels[3] > levels[0])
    }

    @Test
    fun highFrequencyToneIsReportedWhenHighSampleRateIsAvailable() {
        val sampleRate = 48_000
        val samples = ShortArray(4_096) { index ->
            (12_000.0 * sin(2.0 * PI * 12_000.0 * index / sampleRate)).toInt().toShort()
        }
        val levels = SpectrumAnalyzer.analyze(samples, samples.size, sampleRate)
        assertEquals(10, levels.size)
        assertEquals(8, levels.indices.maxByOrNull { levels[it] })
    }

    @Test
    fun availableBandsRespectNyquistLimit() {
        assertEquals(7, SpectrumAnalyzer.bandLabels(16_000).size)
        assertEquals(9, SpectrumAnalyzer.bandLabels(32_000).size)
        assertEquals(10, SpectrumAnalyzer.bandLabels(48_000).size)
        assertEquals(20_000, SpectrumAnalyzer.maxFrequency(48_000))
    }

    @Test
    fun silentInputReturnsFloorForEveryAvailableBand() {
        val levels = SpectrumAnalyzer.analyze(ShortArray(2_048), 2_048, 16_000)
        assertEquals(7, levels.size)
        assertTrue(levels.all { it == -120.0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSampleCount() {
        SpectrumAnalyzer.analyze(ShortArray(16), 17, 16_000)
    }

    @Test
    fun singleSampleDoesNotCrashAndHasNoResolvableSpectrum() {
        val levels = SpectrumAnalyzer.analyze(shortArrayOf(1234), 1, 16_000)
        assertEquals(7, levels.size)
        assertTrue(levels.all { it == -120.0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptySampleCount() {
        SpectrumAnalyzer.analyze(ShortArray(16), 0, 16_000)
    }

    @Test
    fun boundaryToneBelongsToUpperBandAndIsNotCountedTwice() {
        val samples = ShortArray(2048) { (16000 * sin(2 * PI * 1250 * it / 16000)).toInt().toShort() }
        val levels = SpectrumAnalyzer.analyze(samples, samples.size, 16000)
        // The Hann side lobe remains in the lower band, but the center bin must be unique.
        assertTrue("levels=$levels", levels[4] > levels[3] + 5.0)
    }

    @Test
    fun equallyLoudBinAlignedTonesHaveEqualBandLevels() {
        for ((band, frequency) in listOf(0 to 125, 3 to 1000, 5 to 4000, 8 to 12000)) {
            val samples = ShortArray(4096) { (16384 * sin(2 * PI * frequency * it / 32000)).toInt().toShort() }
            val levels = SpectrumAnalyzer.analyze(samples, samples.size, 32000)
            // A half-scale sine has RMS 0.5 / sqrt(2), independent of bandwidth.
            assertEquals(-9.031, levels[band], 0.03)
        }
    }
}
