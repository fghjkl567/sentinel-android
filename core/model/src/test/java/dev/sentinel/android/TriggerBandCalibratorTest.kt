package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerBandCalibratorTest {

    @Test
    fun extractsBarkAndHfFloorsSeparatelyWithoutBeingBiasedByLowRumbleOrSteadyHum() {
        val sampleRate = 48_000
        val pcm = ShortArray(2_048)
        // Strong 100 Hz rumble + moderate 900 Hz bark-band tone + steady 19.2 kHz PSU hum
        for (i in pcm.indices) {
            val lowRumble = 0.25 * sin(2.0 * PI * 100.0 * i / sampleRate)
            val barkMid = 0.03 * sin(2.0 * PI * 900.0 * i / sampleRate)
            val psuHum = 0.02 * sin(2.0 * PI * 19_200.0 * i / sampleRate)
            pcm[i] = ((lowRumble + barkMid + psuHum) * Short.MAX_VALUE).roundToInt().toShort()
        }
        val frame = SpectrumAnalyzer.analyzeFrame(pcm, sampleRate, FftWindowFunction.HANN)
        val scratch = DoubleArray(BandNoiseExtractor.SCRATCH_CAPACITY)
        val out = BandNoiseExtractor.ReusableBandMetrics()

        BandNoiseExtractor.extractInto(frame.normalized, scratch, out)

        assertTrue(out.barkBandDbfs.isFinite())
        assertTrue(out.hfFloorDbfs.isFinite())
        assertTrue(out.hfSpreadDb.isFinite())
        // Bark band should stay well below the loud 100 Hz rumble
        assertTrue("Expected bark band (${out.barkBandDbfs}) < -25 dBFS", out.barkBandDbfs < -25.0)
        // HF floor excludes the narrow 19.2 kHz peak bins, staying very quiet (< -70 dBFS)
        assertTrue("Expected HF floor (${out.hfFloorDbfs}) < -70 dBFS", out.hfFloorDbfs < -70.0)
        // Steady 19.2 kHz peak still reported with high SNR
        assertEquals(19_200.0, out.hfPeakHz, 60.0)
        assertTrue("Expected high SNR on 19.2 kHz hum (${out.hfPeakSnrDb})", out.hfPeakSnrDb > 20.0)
    }

    @Test
    fun roomCalibrationSessionClustersPersistentSteadyHumAndComputes3BandThresholds() {
        val sampleRate = 48_000
        val pcm = ShortArray(2_048)
        val session = TriggerBandCalibrationSession(AutoTriggerDefenseLevel.BALANCED_MASKING)

        for (frameIdx in 0 until 12) {
            for (i in pcm.indices) {
                val room = 0.005 * sin(2.0 * PI * 800.0 * i / sampleRate)
                val hum = 0.015 * sin(2.0 * PI * 18_900.0 * i / sampleRate)
                pcm[i] = ((room + hum) * Short.MAX_VALUE).roundToInt().toShort()
            }
            val spec = SpectrumAnalyzer.analyzeFrame(pcm, sampleRate, FftWindowFunction.HANN)
            session.addSample(dbfs = -52.0, spectrum = spec.normalized)
        }

        val res = session.finish()
        assertEquals(12, res.sampleCount)
        assertNotNull(res.broadbandFloorDbfs)
        assertNotNull(res.barkBandFloorDbfs)
        assertNotNull(res.hfFloorDbfs)
        assertEquals(-40.0, res.recommendedPeakThresholdDbfs, 0.5)
        assertTrue(res.recommendedBarkThresholdDbfs in -32.0..-8.0)
        assertTrue(res.recommendedUsMinPeakDbfs in -90.0..-45.0)
        assertTrue(res.recommendedUsMinSnrDb in 10.0..24.0)
        assertEquals(1, res.detectedSteadyHumFrequenciesHz.size)
        assertEquals(18_900.0, res.detectedSteadyHumFrequenciesHz.first(), 100.0)
    }

    @Test
    fun antiSpamTrackerLiftsOnRepeatedBurstSeriesAndDecaysWhenQuiet() {
        val tracker = TriggerAntiSpamTracker(windowMs = 60_000L, quietDecayMs = 120_000L)
        assertEquals(0.0, tracker.recordFiring(1_000L), 0.01)
        assertEquals(0.0, tracker.recordFiring(20_000L), 0.01)
        // 3rd firing inside window -> +2 dB lift
        assertEquals(2.0, tracker.recordFiring(40_000L), 0.01)
        assertEquals(2.0, tracker.evaluateLiftDb(100_000L), 0.01)

        // Another 3 firings -> +4 dB lift
        tracker.recordFiring(110_000L)
        tracker.recordFiring(120_000L)
        assertEquals(4.0, tracker.recordFiring(130_000L), 0.01)

        // Quiet for 1 decay interval -> decays by 2 dB
        assertEquals(2.0, tracker.evaluateLiftDb(260_000L), 0.01)
        // Quiet for another decay interval -> back to 0 dB
        assertEquals(0.0, tracker.evaluateLiftDb(390_000L), 0.01)
    }

    @Test
    fun autoProfileUsesPerBandFloorsAndAntiSpamLiftUnlessHighThreatOrDisabled() {
        val cfg = AutoProfileConfig(
            enabled = true,
            autoCalibrateNoiseThreshold = true,
            autoAdaptTriggers = true,
            autoAntiSpamLiftEnabled = true,
            defenseLevel = AutoTriggerDefenseLevel.BALANCED_MASKING
        )
        // Loud low rumble (-28 dBFS broadband), quiet bark band (-50 dBFS), quiet HF band (-92 dBFS), +4 dB anti-spam lift
        val calm = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                ambientDbfs = -28.0,
                barkBandFloorDbfs = -50.0,
                hfFloorDbfs = -92.0,
                hfSpreadDb = 3.0,
                peakAntiSpamLiftDb = 4.0,
                barkAntiSpamLiftDb = 2.0,
                hourOfDay24 = 14
            ),
            config = cfg
        )
        // Peak: -28 + 12 + 4 = -12 dBFS
        assertEquals(-12.0, calm.calibratedThresholdDbfs, 0.5)
        // Bark uses barkBandFloor (-50 + 14 + 2 = -34 -> clamped to -32 dBFS), NOT broadband -28!
        assertEquals(-32.0, calm.triggerPlan.barkThresholdDbfs, 0.5)
        // US uses real HF floor (-92 + 12 = -80 dBFS), and noisy ambient (-28 > -36) uses 15 dB SNR
        assertEquals(-80.0, calm.triggerPlan.ultrasonicMinPeakDbfs, 0.5)
        assertEquals(15.0, calm.triggerPlan.ultrasonicMinSnrDb, 0.5)
        assertEquals(4.0, calm.appliedPeakAntiSpamLiftDb, 0.01)

        // Quiet room (-56 dBFS) with quiet HF floor (-92 dBFS) and low spread -> 13 dB SNR
        val quietRoom = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                ambientDbfs = -56.0,
                barkBandFloorDbfs = -58.0,
                hfFloorDbfs = -92.0,
                hfSpreadDb = 3.0,
                hourOfDay24 = 14
            ),
            config = cfg
        )
        assertEquals(-80.0, quietRoom.triggerPlan.ultrasonicMinPeakDbfs, 0.5)
        assertEquals(13.0, quietRoom.triggerPlan.ultrasonicMinSnrDb, 0.5)

        // During live ultrasonic attack, anti-spam lift must drop to 0 dB (fail-safe defense)
        val attack = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                ambientDbfs = -28.0,
                barkBandFloorDbfs = -50.0,
                hfFloorDbfs = -92.0,
                peakAntiSpamLiftDb = 6.0,
                liveUltrasonicDetected = true,
                hourOfDay24 = 14
            ),
            config = cfg
        )
        assertEquals(0.0, attack.appliedPeakAntiSpamLiftDb, 0.01)
        assertFalse(attack.cooldownActive)
    }
}
