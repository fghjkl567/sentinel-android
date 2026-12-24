package dev.sentinel.android

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseGeneratorTest {

    @Test
    fun zeroGainProducesExactSilence() {
        val gen = NoiseGenerator(sampleRateHz = 44_100, seed = 42L)
        val buffer = ShortArray(1024) { 1234 }
        gen.fillPcm16(buffer, buffer.size, MaskingNoiseProfile.WHITE, gain = 0.0f)
        assertTrue(buffer.all { it == 0.toShort() })
    }

    @Test
    fun allProfilesProduceBoundedNonZeroSignal() {
        val buffer = ShortArray(4096)
        for (profile in MaskingNoiseProfile.entries) {
            val gen = NoiseGenerator(sampleRateHz = 44_100, seed = 100L)
            gen.fillPcm16(buffer, buffer.size, profile, gain = 0.5f)
            val maxAbs = buffer.maxOf { abs(it.toInt()) }
            assertTrue("Expected non-zero output for $profile", maxAbs > 200)
            assertTrue("Expected bounded output for $profile, got $maxAbs", maxAbs <= 28_500)
        }
    }

    @Test
    fun speechShapedNoiseAttenuatesHighFrequenciesComparedToWhite() {
        val whiteBuf = ShortArray(4096)
        val speechBuf = ShortArray(4096)
        NoiseGenerator(sampleRateHz = 44_100, seed = 7L).fillPcm16(whiteBuf, whiteBuf.size, MaskingNoiseProfile.WHITE, 0.5f)
        NoiseGenerator(sampleRateHz = 44_100, seed = 7L).fillPcm16(speechBuf, speechBuf.size, MaskingNoiseProfile.SPEECH_SHAPED, 0.5f)

        val whiteBands = SpectrumAnalyzer.analyze(whiteBuf, whiteBuf.size, 44_100)
        val speechBands = SpectrumAnalyzer.analyze(speechBuf, speechBuf.size, 44_100)
        val whiteDropDb = whiteBands.last() - whiteBands[3]
        val speechDropDb = speechBands.last() - speechBands[3]
        assertTrue(
            "Speech-shaped noise should attenuate high frequencies ($speechDropDb dB vs $whiteDropDb dB)",
            speechDropDb < whiteDropDb - 6.0
        )
    }

    @Test
    fun gainIsClampedToSafeCeiling() {
        val a = ShortArray(512)
        val b = ShortArray(512)
        NoiseGenerator(seed = 9L).fillPcm16(a, a.size, MaskingNoiseProfile.WHITE, gain = NoiseGenerator.MAX_SAFE_GAIN)
        NoiseGenerator(seed = 9L).fillPcm16(b, b.size, MaskingNoiseProfile.WHITE, gain = 5.0f)
        assertEquals(a.toList(), b.toList())
    }
}
