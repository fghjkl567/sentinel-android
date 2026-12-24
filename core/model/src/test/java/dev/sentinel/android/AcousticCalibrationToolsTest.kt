package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticCalibrationToolsTest {

    @Test
    fun calibrationToneGeneratorProducesExpectedAudiblePeakAndRejectsUltrasound() {
        val sr = 48_000
        val pcm = ShortArray(4_096)
        CalibrationToneGenerator.fillPcm16(pcm, sr, CalibrationTonePreset.TONE_1000_HZ.frequencyHz, amplitude = 0.25f)

        val frame = SpectrumAnalyzer.analyzeFrame(pcm, sr)
        val norm = frame.normalized
        val peakBin = (0 until norm.binCount).maxByOrNull { norm.binPeakAmplitude(it) } ?: -1
        val peakHz = norm.frequencyHz(peakBin)
        assertEquals(1_000.0, peakHz, 25.0)
        // Smooth Hanning fade-in starts at 0
        assertEquals(0, pcm[0].toInt())
        assertEquals(0, pcm[pcm.lastIndex].toInt())

        var rejected = false
        try {
            CalibrationToneGenerator.fillPcm16(pcm, sr, 19_000.0)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Ultrasonic calibration tone must be rejected (ADR-04)", rejected)
    }

    @Test
    fun ultrasonicDetectorRespectsConfigurableBandPreset() {
        val sr = 48_000
        val n = 4_096
        val pcm17600 = ShortArray(n) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 17_600.0 * i / sr) * 0.08 * Short.MAX_VALUE).toInt().toShort()
        }
        val frame = SpectrumAnalyzer.analyzeFrame(pcm17600, sr)

        val detector = UltrasonicBeaconDetector()
        val inStandard = detector.analyze(frame.normalized, emptyList(), UltrasonicBandPreset.STANDARD_17_5_20_0)
        assertTrue(inStandard is BeaconScanResult.Detected)

        detector.reset()
        val inTrackerBand = detector.analyze(frame.normalized, emptyList(), UltrasonicBandPreset.TRACKER_17_8_20_0)
        assertEquals(BeaconScanResult.Quiet, inTrackerBand)
    }

    @Test
    fun audioInputReportAndSpectrogramSnapshotFormatterProduceClearNonRawOutput() {
        val report48 = AudioInputResponseReport.build(48_000, "UNPROCESSED", UltrasonicBandPreset.TRACKER_17_8_20_0)
        assertTrue(report48.ultrasonicBandReachable)
        assertTrue(report48.summary(isRussian = true).contains("48000"))

        val report16 = AudioInputResponseReport.build(16_000, "MIC", UltrasonicBandPreset.STANDARD_17_5_20_0)
        assertFalse(report16.ultrasonicBandReachable)

        val md = SpectrogramSnapshotFormatter.formatMarkdown(
            SpectrogramSnapshotData(
                generatedAtIso = "2026-12-24T00:00:00Z",
                isRussian = false,
                sampleRateHz = 48_000,
                fftWindow = FftWindowFunction.BLACKMAN,
                ultrasonicBand = UltrasonicBandPreset.TRACKER_17_8_20_0,
                dbfs = -41.2,
                baselineDbfs = -55.0,
                thresholdDbfs = -30,
                peakDbfs = -28.4,
                crossings = 2,
                bandLabels = listOf("80–160", "160–315"),
                spectrumDbfs = listOf(-60.0, -45.0),
                peakHoldDbfs = listOf(-50.0, -35.0),
                waterfallFrameCount = 12,
                sourceName = "UNPROCESSED"
            )
        )
        assertTrue(md.contains("BLACKMAN"))
        assertTrue(md.contains("17.8–20.0 kHz"))
        assertTrue(md.contains("Raw PCM audio samples are never persisted"))
    }
}
