package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartAcousticsModelsTest {

    @Test
    fun autoCalibratorComputesQuietAndNoisyRoomThresholds() {
        assertNull(AcousticAutoCalibrator.analyze(emptyList()))

        val quietSamples = listOf(-62.0, -60.5, -59.0, -58.5, -61.0, -57.0, -60.0)
        val quiet = AcousticAutoCalibrator.analyze(quietSamples)
        assertNotNull(quiet)
        assertEquals(RoomNoiseCategory.QUIET, quiet!!.roomCategory)
        assertTrue(quiet.recommendedAcousticThresholdDbfs in -60f..-40f)

        val noisySamples = listOf(-33.0, -31.0, -29.5, -32.0, -28.0, -30.0)
        val noisy = AcousticAutoCalibrator.analyze(noisySamples)
        assertNotNull(noisy)
        assertEquals(RoomNoiseCategory.NOISY, noisy!!.roomCategory)
        assertTrue(noisy.recommendedAcousticThresholdDbfs > quiet.recommendedAcousticThresholdDbfs)
    }

    @Test
    fun adaptiveMaskingControllerFollowsSpeechWithSafeBounds() {
        val cfg = AdaptiveMaskingConfig(enabled = true, minGain = 0.20f, maxGain = 0.80f)
        val rising = AdaptiveMaskingController.nextGain(currentGain = 0.25f, ambientDbfs = -20.0, config = cfg)
        assertTrue("Gain should rise when loud speech occurs", rising > 0.25f && rising <= 0.80f)

        val falling = AdaptiveMaskingController.nextGain(currentGain = 0.70f, ambientDbfs = -60.0, config = cfg)
        assertTrue("Gain should decay gently in quiet pauses", falling < 0.70f && falling >= 0.20f)
        // Attack should be faster than release
        assertTrue((rising - 0.25f) > (0.70f - falling))
    }

    @Test
    fun ultrasonicClassifierSeparatesSteadyPsuHumFromModulatedFskBeacon() {
        val psuSamples = List(6) { idx ->
            UltrasonicPeakSample(frequencyHz = 18_000.0 + (idx % 2) * 4.0, snrDb = 16.0 + (idx % 2) * 0.5, timestampMs = idx * 500L)
        }
        val psu = UltrasonicSignalClassifier.classify(psuSamples, BeaconSignalKind.STEADY_TONE)
        assertEquals(UltrasonicClassification.PSU_OR_DISPLAY_INTERFERENCE, psu.classification)
        assertTrue(psu.confidencePercent >= 75)

        val fskFreqs = listOf(18_400.0, 18_750.0, 18_410.0, 18_900.0, 18_405.0, 18_760.0)
        val fskSamples = fskFreqs.mapIndexed { idx, f ->
            UltrasonicPeakSample(frequencyHz = f, snrDb = 19.0 + (idx % 3), timestampMs = idx * 300L)
        }
        val fsk = UltrasonicSignalClassifier.classify(fskSamples, BeaconSignalKind.MODULATED_BEACON)
        assertEquals(UltrasonicClassification.MODULATED_FSK_BEACON, fsk.classification)
        assertTrue(fsk.confidencePercent >= 75)
        assertTrue(fsk.frequencyDriftHz >= 45.0)
    }
}
