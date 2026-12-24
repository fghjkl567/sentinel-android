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
}
