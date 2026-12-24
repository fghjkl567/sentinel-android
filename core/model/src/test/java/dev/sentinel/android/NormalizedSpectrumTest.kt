package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class NormalizedSpectrumTest {
    private val rate = 48_000
    private val n = 4_096

    private fun tone(bin: Int, amplitude: Double = 0.5): ShortArray =
        ShortArray(n) { (32768.0 * amplitude * sin(2 * PI * bin * it / n)).toInt().toShort() }

    @Test
    fun centeredSineHasCorrectPeakAndIntegratedRms() {
        val spectrum = SpectrumAnalyzer.analyzeFrame(tone(128), rate).normalized
        assertEquals(11.71875, spectrum.binWidthHz, 1e-10)
        assertEquals(0.5, spectrum.binPeakAmplitude(128), 0.001)
        assertEquals(-6.0206, 20 * log10(spectrum.binPeakAmplitude(128)), 0.1)
        assertEquals(0.125, spectrum.fullBandPower(), 0.001)
        assertEquals(-9.0309, spectrum.fullBandRmsDbfs(), 0.1)
    }

    @Test
    fun dcAndNyquistAreNotDoubled() {
        val dc = SpectrumAnalyzer.analyzeFrame(ShortArray(n) { 8192 }, rate).normalized
        val nyquist = SpectrumAnalyzer.analyzeFrame(
            ShortArray(n) { if (it % 2 == 0) 8192 else -8192 }, rate
        ).normalized
        assertEquals(0.25, dc.binPeakAmplitude(0), 1e-9)
        assertEquals(0.25, nyquist.binPeakAmplitude(n / 2), 1e-9)
        assertEquals(0.0625, dc.fullBandPower(), 1e-9)
        assertEquals(0.0625, nyquist.fullBandPower(), 1e-9)
        assertEquals(0.0, nyquist.bandPower(0.0, rate / 2.0) -
            (nyquist.fullBandPower() - nyquist.binPower(n / 2)), 1e-10)
    }

    @Test
    fun adjacentHalfOpenBandsDoNotShareBins() {
        val spectrum = SpectrumAnalyzer.analyzeFrame(tone(128), rate).normalized
        val edge = spectrum.frequencyHz(128)
        val left = spectrum.bandPower(0.0, edge)
        val right = spectrum.bandPower(edge, spectrum.nyquistHz)
        assertEquals(spectrum.fullBandPower() - spectrum.binPower(n / 2), left + right, 1e-10)
        assertTrue(right >= spectrum.binPower(128))
        assertTrue(left < spectrum.binPower(128))
    }

    @Test
    fun silenceIsFiniteAndFloored() {
        val spectrum = SpectrumAnalyzer.analyzeFrame(ShortArray(n), rate).normalized
        assertEquals(-120.0, spectrum.fullBandRmsDbfs(), 0.0)
        assertEquals(0.0, spectrum.fullBandPower(), 0.0)
        assertEquals(-120.0, spectrum.bandRmsDbfs(100.0, 1000.0), 0.0)
        for (i in 0 until spectrum.binCount) {
            assertEquals(0.0, spectrum.powerSpectralDensity(i), 0.0)
            assertEquals(0.0, spectrum.binPeakAmplitude(i), 0.0)
        }
    }

    @Test
    fun periodogramMatchesIndependentWindowWeightedTimeDomainEnergy() {
        val samples = ShortArray(n) { ((it * 127 + 41) % 65536 - 32768).toShort() }
        val spectrum = SpectrumAnalyzer.analyzeFrame(samples, rate).normalized
        var energy = 0.0
        var weight = 0.0
        for (i in samples.indices) {
            val w = 0.5 - 0.5 * cos(2 * PI * i / (n - 1))
            val x = samples[i] / 32768.0
            energy += w * w * x * x
            weight += w * w
        }
        assertEquals(energy / weight, spectrum.fullBandPower(), 1e-10)
        assertEquals(spectrum.fullBandPower(),
            (0 until spectrum.binCount).sumOf { spectrum.powerSpectralDensity(it) * spectrum.binWidthHz },
            1e-10)
    }

    @Test
    fun highFrequencyFixtureIsRepresentedBeyondLegacyDisplayLimit() {
        val bin = 1792 // 21 kHz in a digital-only fixture, no playback.
        val spectrum = SpectrumAnalyzer.analyzeFrame(tone(bin), rate).normalized
        val dominant = (1 until spectrum.binCount - 1).maxByOrNull { spectrum.binPower(it) }
        assertEquals(bin, dominant)
        assertEquals(21000.0, spectrum.frequencyHz(bin), 1e-8)
        assertEquals(20000, SpectrumAnalyzer.maxFrequency(rate))
    }

    @Test
    fun fullFrameApiPreservesLegacyBandValues() {
        val samples = tone(128)
        assertEquals(SpectrumAnalyzer.analyze(samples, samples.size, rate),
            SpectrumAnalyzer.analyzeFrame(samples, rate).legacyBandsDbfs)
    }

    @Test
    fun rejectsInvalidFrameSizesRatesAndBands() {
        for (size in listOf(0, 2, 3000, 16384)) {
            assertThrows(IllegalArgumentException::class.java) {
                SpectrumAnalyzer.analyzeFrame(ShortArray(size), rate)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            SpectrumAnalyzer.analyzeFrame(ShortArray(n), 0)
        }
        val spectrum = SpectrumAnalyzer.analyzeFrame(ShortArray(n), rate).normalized
        for ((low, high) in listOf(-1.0 to 10.0, 100.0 to 100.0,
            0.0 to 24001.0, Double.NaN to 100.0)) {
            assertThrows(IllegalArgumentException::class.java) { spectrum.bandPower(low, high) }
        }
    }

    @Test
    fun legacyNonPowerOfTwoBehaviorIsUnchanged() {
        val samples = tone(128)
        val partial = samples.copyOf(3000)
        assertEquals(SpectrumAnalyzer.analyze(partial, 2048, rate),
            SpectrumAnalyzer.analyze(partial, 3000, rate))
    }
}
