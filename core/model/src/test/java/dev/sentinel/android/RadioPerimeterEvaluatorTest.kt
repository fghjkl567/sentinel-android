package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioPerimeterEvaluatorTest {

    @Test
    fun allQuietRadiosMarksReadyForPrivateMeeting() {
        val assessment = RadioPerimeterEvaluator.evaluate(
            RadioPerimeterSnapshot(
                airplaneModeOn = true,
                wifiEnabled = false,
                bluetoothEnabled = false,
                nfcEnabled = false,
                locationEnabled = false,
                nfcHardwarePresent = true
            ),
            isRussian = false
        )

        assertEquals(0, assessment.activeRadioCount)
        assertTrue(assessment.readyForPrivateMeeting)
        assertTrue(assessment.items.all { it.status == RadioPerimeterStatus.QUIET })
    }

    @Test
    fun activeRadiosAreCountedAndFlaggedInRussian() {
        val assessment = RadioPerimeterEvaluator.evaluate(
            RadioPerimeterSnapshot(
                airplaneModeOn = false,
                wifiEnabled = true,
                bluetoothEnabled = true,
                nfcEnabled = null,
                locationEnabled = true,
                nfcHardwarePresent = false
            ),
            isRussian = true
        )

        assertEquals(4, assessment.activeRadioCount)
        assertFalse(assessment.readyForPrivateMeeting)
        assertEquals(
            RadioPerimeterStatus.QUIET,
            assessment.items.first { it.code == "NFC" }.status
        )
        assertTrue(assessment.summary.contains("4"))
    }

    @Test
    fun unavailableFieldsPreventFalseReadyClaim() {
        val assessment = RadioPerimeterEvaluator.evaluate(
            RadioPerimeterSnapshot(
                airplaneModeOn = true,
                wifiEnabled = null,
                bluetoothEnabled = false,
                nfcEnabled = false,
                locationEnabled = false,
                nfcHardwarePresent = true
            ),
            isRussian = false
        )

        assertEquals(0, assessment.activeRadioCount)
        assertFalse(assessment.readyForPrivateMeeting)
        assertEquals(
            RadioPerimeterStatus.UNAVAILABLE,
            assessment.items.first { it.code == "WIFI" }.status
        )
    }
}
