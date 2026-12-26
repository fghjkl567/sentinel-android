package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UltrasonicBeaconDetectorTest {

    private fun sineFrame(freqHz: Double, sampleRate: Int = 48_000, size: Int = 4_096, amplitude: Double = 0.05): ShortArray =
        ShortArray(size) { i ->
            (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude * Short.MAX_VALUE).roundToInt().toShort()
        }

    @Test
    fun detectsSteadyToneAndModulatedFskBeaconAbove17500HzOnly() {
        val detector = UltrasonicBeaconDetector()

        // Speech-band tone (1 kHz) must not trigger ultrasonic beacon detection.
        val speechSpectrum = SpectrumAnalyzer.analyzeFrame(sineFrame(1_000.0), 48_000).normalized
        assertEquals(BeaconScanResult.Quiet, detector.analyze(speechSpectrum))

        // Steady 19 kHz tone at 48 kHz sample rate.
        val toneSpectrum = SpectrumAnalyzer.analyzeFrame(sineFrame(19_000.0), 48_000).normalized
        val first = detector.analyze(toneSpectrum) as BeaconScanResult.Detected
        assertEquals(19_000.0, first.detection.frequencyHz, 25.0)
        assertTrue(first.detection.snrDb >= 12.0)
        assertEquals(BeaconSignalKind.STEADY_TONE, first.detection.kind)
        assertEquals(BeaconAction.ASK, first.detection.action)

        // Frequency hop to 19.6 kHz marks modulated beacon pattern.
        val hoppedSpectrum = SpectrumAnalyzer.analyzeFrame(sineFrame(19_600.0), 48_000).normalized
        val second = detector.analyze(hoppedSpectrum) as BeaconScanResult.Detected
        assertEquals(BeaconSignalKind.MODULATED_BEACON, second.detection.kind)
        assertEquals(2, second.detection.consecutiveFrames)
    }

    @Test
    fun reportsUnsupportedBelow44100HzAndAppliesIgnoreRulesRoundTrip() {
        val detector = UltrasonicBeaconDetector()
        val lowRate = SpectrumAnalyzer.analyzeFrame(sineFrame(5_000.0, sampleRate = 32_000, size = 2_048), 32_000).normalized
        assertTrue(detector.analyze(lowRate) is BeaconScanResult.UnsupportedSampleRate)

        val rules = BeaconRuleEngine.addOrUpdate(
            emptyList(),
            BeaconRule(19_000.0, toleranceHz = 150.0, action = BeaconAction.IGNORE)
        )
        val restored = BeaconRuleEngine.deserialize(BeaconRuleEngine.serialize(rules))
        assertEquals(rules, restored)

        val tone = SpectrumAnalyzer.analyzeFrame(sineFrame(19_050.0), 48_000).normalized
        val detected = detector.analyze(tone, restored) as BeaconScanResult.Detected
        assertEquals(BeaconAction.IGNORE, detected.detection.action)
    }

    @Test
    fun gatesUltrasonicAnalysisWhenHardwareUnsupportedAndSupportsLocationScopedRules() {
        val detector = UltrasonicBeaconDetector()
        val tone = SpectrumAnalyzer.analyzeFrame(sineFrame(19_000.0), 48_000).normalized

        // When hardware explicitly reports no near-ultrasound microphone support, analysis is gated off.
        assertEquals(
            BeaconScanResult.HardwareUnsupported,
            detector.analyze(tone, hardwareNearUltrasoundSupported = false)
        )

        // Location-scoped rule applies only in matching location tag and serializes cleanly.
        val scopedRules = BeaconRuleEngine.addOrUpdate(
            emptyList(),
            BeaconRule(19_000.0, toleranceHz = 150.0, action = BeaconAction.IGNORE, locationTag = "office")
        )
        val restored = BeaconRuleEngine.deserialize(BeaconRuleEngine.serialize(scopedRules))
        assertEquals(scopedRules, restored)

        val inOffice = detector.analyze(tone, restored, activeLocationTag = "office") as BeaconScanResult.Detected
        assertEquals(BeaconAction.IGNORE, inOffice.detection.action)

        val outside = detector.analyze(tone, restored, activeLocationTag = "home") as BeaconScanResult.Detected
        assertEquals(BeaconAction.ASK, outside.detection.action)
    }

    @Test
    fun qualificationGateFiltersIgnoredRulesSteadyElectronicsHumAndWeakTransientsButPassesModulatedBeacons() {
        val gate = UltrasonicTriggerQualificationGate()
        val strictCfg = UltrasonicTriggerConfig(
            minConsecutiveFrames = 3,
            minSnrDb = 14.0,
            minPeakDbfs = -75.0,
            ignoreSteadyElectronicsHum = true
        )

        fun scan(
            freqHz: Double,
            peakDbfs: Double = -55.0,
            snrDb: Double = 20.0,
            kind: BeaconSignalKind = BeaconSignalKind.STEADY_TONE,
            action: BeaconAction = BeaconAction.ASK
        ) = BeaconScanResult.Detected(
            BeaconDetection(
                frequencyHz = freqHz,
                peakDbfs = peakDbfs,
                snrDb = snrDb,
                kind = kind,
                consecutiveFrames = 1,
                action = action
            )
        )

        // 1. User-ignored frequency is suppressed immediately
        val ignored = gate.evaluate(scan(19_000.0, action = BeaconAction.IGNORE), strictCfg)
        assertTrue(!ignored.qualified && ignored.ignoredByRule)
        assertEquals(1, ignored.suppressedIgnoredRuleEpisodes)

        // 2. Weak peak below configured dBFS/SNR threshold is rejected
        val weak = gate.evaluate(scan(19_000.0, peakDbfs = -82.0, snrDb = 13.0), strictCfg)
        assertTrue(!weak.qualified && !weak.suppressedAsElectronicsHum)

        // 3. Steady unmodulated PSU/charger carrier (18 kHz +- 3 Hz) is suppressed after 4 frames
        assertTrue(gate.evaluate(scan(18_000.0, snrDb = 18.0), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_002.0, snrDb = 18.2), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_001.0, snrDb = 18.1), strictCfg).pendingConfirmation)
        val psu = gate.evaluate(scan(18_003.0, snrDb = 18.0), strictCfg)
        assertTrue(!psu.qualified && psu.suppressedAsElectronicsHum)
        assertEquals(1, psu.suppressedElectronicsEpisodes)

        // 4. Disabling steady-hum filter allows steady tones once minConsecutiveFrames is met
        val allowSteadyCfg = strictCfg.copy(ignoreSteadyElectronicsHum = false, minConsecutiveFrames = 2)
        gate.resetStreak()
        assertTrue(gate.evaluate(scan(18_000.0), allowSteadyCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_000.0), allowSteadyCfg).qualified)

        // 5. Modulated FSK beacon qualifies once secondary frequency is confirmed (4 frames = 0.34s)
        gate.resetStreak()
        assertTrue(gate.evaluate(scan(18_400.0, kind = BeaconSignalKind.STEADY_TONE), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_850.0, kind = BeaconSignalKind.MODULATED_BEACON), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_410.0, kind = BeaconSignalKind.MODULATED_BEACON), strictCfg).pendingConfirmation)
        val fsk = gate.evaluate(scan(18_860.0, kind = BeaconSignalKind.MODULATED_BEACON), strictCfg)
        assertTrue(fsk.qualified && !fsk.suppressedAsElectronicsHum)

        // 5b. Single glitch frame [A, glitch, A, A] must NEVER trigger on frame 3 or 4
        gate.resetStreak()
        assertTrue(gate.evaluate(scan(18_500.0), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(19_100.0), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_500.0), strictCfg).pendingConfirmation)
        val singleGlitchTriad = gate.evaluate(scan(18_500.0), strictCfg)
        assertTrue(!singleGlitchTriad.qualified && singleGlitchTriad.suppressedAsElectronicsHum)

        // 6. Real-world steady PSU hum with 1-bin FFT jitter (23.44 Hz @ 48k/2048) and room SNR variation is suppressed
        gate.resetStreak()
        assertTrue(gate.evaluate(scan(18_492.0, snrDb = 22.0), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_515.6, snrDb = 27.5), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_492.0, snrDb = 19.0), strictCfg).pendingConfirmation)
        val binJitterPsu = gate.evaluate(scan(18_515.6, snrDb = 24.0), strictCfg)
        assertTrue(!binJitterPsu.qualified && binJitterPsu.suppressedAsElectronicsHum)

        // 7. Steady PSU hum with a 1-frame startup click (even if detector hinted MODULATED_BEACON) is still suppressed
        gate.resetStreak()
        assertTrue(gate.evaluate(scan(18_950.0, kind = BeaconSignalKind.STEADY_TONE), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_500.0, kind = BeaconSignalKind.MODULATED_BEACON), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_515.0, kind = BeaconSignalKind.MODULATED_BEACON), strictCfg).pendingConfirmation)
        val startupClickPsu = gate.evaluate(scan(18_500.0, kind = BeaconSignalKind.MODULATED_BEACON), strictCfg)
        assertTrue(!startupClickPsu.qualified && startupClickPsu.suppressedAsElectronicsHum)

        // 8. Steady PSU hum with steep fade-in SNR jump (15 dB -> 38 dB) is still suppressed as steady carrier
        gate.resetStreak()
        assertTrue(gate.evaluate(scan(18_500.0, snrDb = 15.0), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_500.0, snrDb = 36.0), strictCfg).pendingConfirmation)
        assertTrue(gate.evaluate(scan(18_500.0, snrDb = 38.0), strictCfg).pendingConfirmation)
        val fadeInPsu = gate.evaluate(scan(18_500.0, snrDb = 37.5), strictCfg)
        assertTrue(!fadeInPsu.qualified && fadeInPsu.suppressedAsElectronicsHum)

        // 9. Noisy speaker turn-on bounces followed by 4 steady 18.5 kHz frames -> suppressed as steady PSU carrier
        gate.resetStreak()
        gate.evaluate(scan(19_100.0, snrDb = 16.0), strictCfg)
        gate.evaluate(scan(18_500.0, snrDb = 24.0), strictCfg)
        gate.evaluate(scan(18_515.0, snrDb = 25.0), strictCfg)
        gate.evaluate(scan(18_495.0, snrDb = 26.0), strictCfg)
        val settledPsu = gate.evaluate(scan(18_500.0, snrDb = 25.5), strictCfg)
        assertTrue(!settledPsu.qualified && settledPsu.suppressedAsElectronicsHum)

        // 10. Single glitch frame (19.2 kHz) after a long steady 18.5 kHz PSU hum -> MUST NOT fire!
        gate.resetStreak()
        repeat(10) {
            val d = gate.evaluate(scan(18_503.9, snrDb = 30.0), strictCfg)
            assertTrue(!d.qualified)
        }
        val singleGlitch = gate.evaluate(scan(19_200.0, snrDb = 20.0), strictCfg)
        assertTrue(!singleGlitch.qualified)
        val backToSteady = gate.evaluate(scan(18_503.9, snrDb = 30.0), strictCfg)
        assertTrue(!backToSteady.qualified)

        // 11. Realistic slow-symbol FSK beacon (340 ms/symbol = 4 frames @ 18.1 kHz, then 2 frames @ 18.55 kHz) qualifies cleanly
        gate.resetStreak()
        repeat(4) { gate.evaluate(scan(18_105.5, snrDb = 24.0), strictCfg) }
        gate.evaluate(scan(18_550.8, snrDb = 24.0), strictCfg)
        val slowFsk = gate.evaluate(scan(18_550.8, snrDb = 24.0), strictCfg)
        assertTrue(slowFsk.qualified && !slowFsk.suppressedAsElectronicsHum)
    }
}
