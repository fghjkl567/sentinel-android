package dev.sentinel.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportFormatterTest {

    @Test
    fun formatsCompleteBilingualRedactedReportWithoutSensitiveFields() {
        val sample = RedactedDiagnosticReport(
            generatedAtIso = "2026-12-24T00:15:00Z",
            isRussian = true,
            offlineBuild = true,
            profileSummary = RedactedDiagnosticReport.ProfileSummary(
                androidRelease = "14",
                sdkInt = 34,
                model = "Pixel",
                keystoreAvailable = true,
                hasTelephony = true,
                hasMicrophone = true,
                candidateRatesHz = listOf(48_000, 44_100)
            ),
            acousticSummary = RedactedDiagnosticReport.AcousticSummary(
                thresholdDbfs = -30,
                peakDbfs = -24.5,
                thresholdCrossings = 2,
                sampleRateHz = 48_000
            ),
            cellularSummary = RedactedDiagnosticReport.CellularSummary(
                observationCount = 3,
                servingTechnology = "LTE",
                decodedBand = "B3 · 1815,0 МГц (ch 1300)",
                regionName = "Россия",
                regionMcc = "250",
                findingCodes = listOf("NO_SIMPLE_ANOMALY")
            ),
            declaredPermissions = listOf(
                RedactedDiagnosticReport.PermissionSummary("Микрофон", true)
            ),
            pinEnabled = true,
            pinBoundJournal = false,
            journalEntryCount = 7
        )

        val ru = DiagnosticReportFormatter.formatMarkdown(sample)
        assertTrue(ru.contains("# Обезличенный диагностический отчёт Sentinel"))
        assertTrue(ru.contains("offline (без INTERNET)"))
        assertTrue(ru.contains("48 кГц, 44,1 кГц"))
        assertTrue(ru.contains("-24,5 dBFS"))
        assertTrue(ru.contains("Россия (MCC 250)"))
        assertTrue(ru.contains("NO_SIMPLE_ANOMALY"))
        assertTrue(ru.contains("Записей в зашифрованном журнале: 7"))

        val en = DiagnosticReportFormatter.formatMarkdown(sample.copy(isRussian = false, offlineBuild = false))
        assertTrue(en.contains("# Sentinel Redacted Diagnostic Report"))
        assertTrue(en.contains("standard"))
        assertTrue(en.contains("48 kHz, 44.1 kHz"))
        assertTrue(en.contains("-24.5 dBFS"))
        assertFalse(en.contains("Обезличенный"))
    }
}
