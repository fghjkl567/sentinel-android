package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FftWindowAndMicHoldTest {

    @Test
    fun allFourFftWindowsPreserveBinCenteredToneAmplitudeAndPeakBin() {
        val sampleRate = 48_000
        val n = 4_096
        val targetBin = 128 // 1500 Hz exactly bin-centered
        val freqHz = targetBin.toDouble() * sampleRate / n
        val amplitude = 0.5
        val pcm = ShortArray(n) { i ->
            (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude * 32767.0).toInt().toShort()
        }

        for (window in FftWindowFunction.entries) {
            val frame = SpectrumAnalyzer.analyzeFrame(pcm, sampleRate, window)
            val norm = frame.normalized
            val maxIndex = (0 until norm.binCount).maxByOrNull { norm.binPeakAmplitude(it) } ?: -1
            assertEquals("Peak bin mismatch for $window", targetBin, maxIndex)
            assertEquals(
                "Coherent-gain compensated amplitude mismatch for $window",
                amplitude,
                norm.binPeakAmplitude(targetBin),
                0.03
            )
            assertTrue("Legacy bands should be non-empty for $window", frame.legacyBandsDbfs.size == 10)
        }
    }

    @Test
    fun fftWindowCycleWrapsAcrossAllFourWindows() {
        var w = FftWindowFunction.HANN
        val visited = mutableListOf(w)
        repeat(4) {
            w = w.next()
            visited += w
        }
        assertEquals(
            listOf(
                FftWindowFunction.HANN,
                FftWindowFunction.HAMMING,
                FftWindowFunction.BLACKMAN,
                FftWindowFunction.RECTANGULAR,
                FftWindowFunction.HANN
            ),
            visited
        )
    }

    @Test
    fun micHoldEvaluatorReportsHonestCapabilitiesAcrossAndroidVersions() {
        val api23 = MicHoldEvaluator.evaluate(23)
        assertEquals(MicHoldCapability.EXCLUSIVE_LEGACY, api23.capability)
        assertFalse(api23.supportsSystemMicSwitch)
        assertTrue(api23.summary(isRussian = true).contains("монопольно"))

        val api28 = MicHoldEvaluator.evaluate(28)
        assertEquals(MicHoldCapability.EXCLUSIVE_LEGACY, api28.capability)
        assertFalse(api28.supportsSystemMicSwitch)

        val api29 = MicHoldEvaluator.evaluate(29)
        assertEquals(MicHoldCapability.CONCURRENT_CAPTURE_LIMITATION, api29.capability)
        assertFalse(api29.supportsSystemMicSwitch)
        assertTrue(api29.summary(isRussian = false).contains("concurrent"))

        val api34 = MicHoldEvaluator.evaluate(34)
        assertEquals(MicHoldCapability.CONCURRENT_CAPTURE_LIMITATION, api34.capability)
        assertTrue(api34.supportsSystemMicSwitch)
    }
}
