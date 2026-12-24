package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceHygieneEvaluatorTest {

    @Test
    fun cleanDeviceReportsZeroWarnings() {
        val assessment = DeviceHygieneEvaluator.evaluate(
            DeviceHygieneSnapshot(
                deviceSecure = true,
                adbEnabled = false,
                developerOptionsEnabled = false,
                securityPatch = "2026-10-05",
                activeRecordingCount = 0,
                externalAudioInputs = emptyList(),
                referenceYear = 2026,
                referenceMonth = 12
            ),
            isRussian = false
        )

        assertEquals(0, assessment.warningCount)
        assertEquals(6, assessment.items.size)
        assertTrue(assessment.items.none { it.severity == HygieneSeverity.WARNING })
        assertEquals("No hygiene warnings flagged", assessment.summary)
    }

    @Test
    fun flagsInsecureLockAdbStalePatchAndActiveRecordings() {
        val assessment = DeviceHygieneEvaluator.evaluate(
            DeviceHygieneSnapshot(
                deviceSecure = false,
                adbEnabled = true,
                developerOptionsEnabled = true,
                securityPatch = "2024-06-01",
                activeRecordingCount = 2,
                externalAudioInputs = listOf(
                    ExternalAudioInput(ExternalAudioInputKind.USB_AUDIO, "USB-C Audio")
                ),
                referenceYear = 2026,
                referenceMonth = 12
            ),
            isRussian = true
        )

        assertEquals(4, assessment.warningCount)
        val warnings = assessment.items.filter { it.severity == HygieneSeverity.WARNING }.map { it.code }.toSet()
        assertEquals(setOf("SCREEN_LOCK", "USB_DEBUGGING", "SECURITY_PATCH", "ACTIVE_RECORDINGS"), warnings)
        val rec = assessment.items.first { it.code == "ACTIVE_RECORDINGS" }
        assertTrue(rec.detail.contains("root"))
        val ext = assessment.items.first { it.code == "EXTERNAL_AUDIO_INPUT" }
        assertTrue(ext.detail.contains("Mic-Lock"))
        assertTrue(ext.detail.contains("USB-C Audio"))
    }

    @Test
    fun handlesUnavailableFieldsGracefullyWithoutFalseWarnings() {
        val assessment = DeviceHygieneEvaluator.evaluate(
            DeviceHygieneSnapshot(
                deviceSecure = null,
                adbEnabled = null,
                developerOptionsEnabled = null,
                securityPatch = null,
                activeRecordingCount = null,
                externalAudioInputs = listOf(
                    ExternalAudioInput(ExternalAudioInputKind.BLUETOOTH, null)
                )
            ),
            isRussian = false
        )

        assertEquals(0, assessment.warningCount)
        assertTrue(assessment.items.all { it.severity == HygieneSeverity.INFO })
        val ext = assessment.items.first { it.code == "EXTERNAL_AUDIO_INPUT" }
        assertTrue(ext.detail.contains("Bluetooth"))
    }

    @Test
    fun patchAgeMonthsHandlesInvalidAndFutureDates() {
        assertEquals(null, DeviceHygieneEvaluator.patchAgeMonths("bad", 2026, 12))
        assertEquals(0, DeviceHygieneEvaluator.patchAgeMonths("2027-03-01", 2026, 12))
        assertEquals(18, DeviceHygieneEvaluator.patchAgeMonths("2025-06-05", 2026, 12))
    }

    @Test
    fun flagsUsbHostAccessibilityTestKeysAndAdvisesRebootOnLongUptime() {
        val assessment = DeviceHygieneEvaluator.evaluate(
            DeviceHygieneSnapshot(
                deviceSecure = true,
                adbEnabled = false,
                developerOptionsEnabled = false,
                securityPatch = "2026-11-05",
                activeRecordingCount = 0,
                referenceYear = 2026,
                referenceMonth = 12,
                usbDataConnected = true,
                enabledAccessibilityServiceCount = 2,
                buildTestKeys = true,
                uptimeDays = 14
            ),
            isRussian = true
        )

        assertEquals(3, assessment.warningCount)
        val warnings = assessment.items.filter { it.severity == HygieneSeverity.WARNING }.map { it.code }.toSet()
        assertEquals(setOf("USB_DATA_CONNECTED", "ACCESSIBILITY_SERVICES", "BUILD_INTEGRITY_TAGS"), warnings)
        val reboot = assessment.items.first { it.code == "REBOOT_HYGIENE" }
        assertEquals(HygieneSeverity.INFO, reboot.severity)
        assertTrue(reboot.detail.contains("перезагрузка"))
    }
}
