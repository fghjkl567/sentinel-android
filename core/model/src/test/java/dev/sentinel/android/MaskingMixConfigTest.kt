package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskingMixConfigTest {

    @Test
    fun mixMathRespectsSafeCeilingWithAndWithoutTracks() {
        assertEquals(0.40f, MaskingMixMath.effectiveNoiseGain(0.40f, 0.50f, hasTracks = false), 0.001f)
        assertEquals(0.0f, MaskingMixMath.effectiveTrackGain(0.40f, 0.50f, hasTracks = false), 0.001f)

        assertEquals(0.28f, MaskingMixMath.effectiveNoiseGain(0.40f, 0.70f, hasTracks = true), 0.001f)
        assertEquals(0.12f, MaskingMixMath.effectiveTrackGain(0.40f, 0.70f, hasTracks = true), 0.001f)

        assertTrue(MaskingMixMath.effectiveNoiseGain(2.0f, 1.0f, hasTracks = true) <= NoiseGenerator.MAX_SAFE_GAIN)
        assertTrue(MaskingMixMath.effectiveTrackGain(2.0f, 0.0f, hasTracks = true) <= NoiseGenerator.MAX_SAFE_GAIN)
    }

    @Test
    fun playbackOrdersAdvanceDeterministicallyAndSafely() {
        assertEquals(1, MaskingPlaybackOrder.SEQUENTIAL.nextIndex(0, 3))
        assertEquals(0, MaskingPlaybackOrder.SEQUENTIAL.nextIndex(2, 3))
        assertEquals(1, MaskingPlaybackOrder.REPEAT_ONE.nextIndex(1, 3))
        assertEquals(2, MaskingPlaybackOrder.SHUFFLE.nextIndex(1, 3) { 1 }) // avoids repeating same index when size > 1
        assertEquals(0, MaskingPlaybackOrder.SHUFFLE.nextIndex(0, 1) { 0 })
        assertEquals(-1, MaskingPlaybackOrder.SEQUENTIAL.nextIndex(0, 0))
    }

    @Test
    fun presetsCycleAcrossStandardProfiles() {
        var preset = MaskingPreset.OFFICE_VOICE
        val seen = mutableListOf(preset)
        repeat(4) {
            preset = preset.nextStandard()
            seen += preset
        }
        assertEquals(
            listOf(
                MaskingPreset.OFFICE_VOICE,
                MaskingPreset.CAFE_AMBIENT,
                MaskingPreset.SOFT_FOCUS,
                MaskingPreset.NIGHT_SOFT,
                MaskingPreset.OFFICE_VOICE
            ),
            seen
        )
    }
}
