package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneResponseAndProfileTest {

    @Test
    fun inputReportGatesUltrasonicOnHardwareSupportAndDescribesLowFrequencyHpf() {
        val unsupported = AudioInputResponseReport.build(
            sampleRateHz = 48_000,
            sourceLabel = "UNPROCESSED",
            band = UltrasonicBandPreset.STANDARD_17_5_20_0,
            hardwareNearUltrasoundSupported = false
        )
        assertTrue(unsupported.ultrasonicBandReachable)
        assertFalse(unsupported.ultrasonicAnalysisPermitted)
        assertTrue(unsupported.summary(true).contains("отключён"))
        assertTrue(unsupported.lowFrequencySummary(true).contains("ФВЧ"))
        assertTrue(unsupported.lowFrequencySummary(false).contains("high-pass"))

        val evalUnsupported = MicrophoneResponseEvaluator.evaluate(
            sampleRateHz = 48_000,
            bandLabels = listOf("80–250", "1k–2k", "8k–12k", "17.5k–20k"),
            spectrumDbfs = listOf(-62.0, -40.0, -48.0, -70.0),
            hardwareNearUltrasoundSupported = false
        )
        assertFalse(evalUnsupported.ultrasonicVerifiable)
        assertNull(evalUnsupported.ultrasonicBandDbfs)
        assertEquals(-22.0, evalUnsupported.highPassRollOffDb!!, 0.01)
        assertEquals(-8.0, evalUnsupported.highFreqRollOffDb!!, 0.01)

        val evalSupported = MicrophoneResponseEvaluator.evaluate(
            sampleRateHz = 48_000,
            bandLabels = listOf("80–250", "1k–2k", "8k–12k", "17.5k–20k"),
            spectrumDbfs = listOf(-55.0, -40.0, -45.0, -60.0),
            hardwareNearUltrasoundSupported = true
        )
        assertTrue(evalSupported.ultrasonicVerifiable)
        assertNotNull(evalSupported.ultrasonicBandDbfs)
        assertTrue(evalSupported.summary(true).contains("ФВЧ"))
        assertTrue(evalSupported.summary(false).contains("HPF"))
    }

    @Test
    fun privacyProfilesDistinguishObservedFlagsFromUnavailableAppActions() {
        val travelSnapshot = RadioPerimeterSnapshot(
            airplaneModeOn = false,
            wifiEnabled = false,
            bluetoothEnabled = false,
            nfcEnabled = false,
            locationEnabled = true
        )
        val meeting = RadioPerimeterEvaluator.evaluate(travelSnapshot, isRussian = true, profile = PrivacyProfile.PRIVATE_MEETING)
        assertFalse(meeting.profileSatisfied)
        assertTrue(meeting.unavailableActionNotes.isNotEmpty())
        assertTrue(meeting.items.all { it.controlBoundary == RadioControlBoundary.OBSERVED_MANUAL_OS_ACTION })

        val travel = RadioPerimeterEvaluator.evaluate(travelSnapshot, isRussian = false, profile = PrivacyProfile.TRAVEL_ROAMING)
        assertTrue(travel.profileSatisfied)
        assertEquals(PrivacyProfile.TRAVEL_ROAMING, travel.profile)
        assertTrue(travel.summary.contains("Travel"))
        assertTrue(travel.unavailableActionNotes.any { it.contains("Unavailable to apps") })
    }
}
