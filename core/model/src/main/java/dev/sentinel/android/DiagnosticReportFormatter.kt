package dev.sentinel.android

data class RedactedDiagnosticReport(
    val generatedAtIso: String,
    val isRussian: Boolean,
    val offlineBuild: Boolean,
    val profileSummary: ProfileSummary? = null,
    val acousticSummary: AcousticSummary? = null,
    val cellularSummary: CellularSummary? = null,
    val declaredPermissions: List<PermissionSummary> = emptyList(),
    val pinEnabled: Boolean = false,
    val pinBoundJournal: Boolean = false,
    val journalEntryCount: Int = 0
) {
    data class ProfileSummary(
        val androidRelease: String,
        val sdkInt: Int,
        val model: String,
        val keystoreAvailable: Boolean,
        val hasTelephony: Boolean,
        val hasMicrophone: Boolean,
        val candidateRatesHz: List<Int>
    )

    data class AcousticSummary(
        val thresholdDbfs: Int,
        val peakDbfs: Double?,
        val thresholdCrossings: Int,
        val sampleRateHz: Int?
    )

    data class CellularSummary(
        val observationCount: Int,
        val servingTechnology: String?,
        val decodedBand: String?,
        val regionName: String?,
        val regionMcc: String?,
        val findingCodes: List<String>
    )

    data class PermissionSummary(
        val label: String,
        val granted: Boolean
    )
}

object DiagnosticReportFormatter {
    fun formatMarkdown(report: RedactedDiagnosticReport): String = buildString {
        val ru = report.isRussian
        fun t(russian: String, english: String) = if (ru) russian else english

        appendLine(t("# Обезличенный диагностический отчёт Sentinel", "# Sentinel Redacted Diagnostic Report"))
        appendLine()
        appendLine("- ${t("Сформировано", "Generated")}: `${report.generatedAtIso}`")
        appendLine("- ${t("Режим сборки", "Build mode")}: ${if (report.offlineBuild) t("offline (без INTERNET)", "offline (no INTERNET permission)") else t("стандартный", "standard")}")
        appendLine("- ${t("Исключено из отчёта", "Redacted from report")}: ${t("сырое аудио, PIN, API-ключи, Cell ID/TAC/LAC, координаты и тексты журнала", "raw audio, PINs, API keys, Cell ID/TAC/LAC, coordinates and journal entry text")}")

        report.profileSummary?.let { p ->
            appendLine()
            appendLine("## ${t("Профиль устройства", "Device profile")}")
            appendLine("- Android ${p.androidRelease} (API ${p.sdkInt}) · ${p.model}")
            appendLine("- Android Keystore: ${yesNo(p.keystoreAvailable, ru)}")
            appendLine("- ${t("Телефония / Микрофон", "Telephony / Microphone")}: ${yesNo(p.hasTelephony, ru)} / ${yesNo(p.hasMicrophone, ru)}")
            val rates = if (p.candidateRatesHz.isEmpty()) DiagnosticsDisplay.unavailable(ru)
            else p.candidateRatesHz.joinToString { DiagnosticsDisplay.rate(it, ru) }
            appendLine("- ${t("Частоты-кандидаты", "Candidate sample rates")}: $rates")
        }

        report.acousticSummary?.let { a ->
            appendLine()
            appendLine("## ${t("Акустическая диагностика", "Acoustic diagnostics")}")
            appendLine("- ${t("Порог уровня", "Level threshold")}: ${a.thresholdDbfs} dBFS")
            val peak = a.peakDbfs?.let { "%.1f dBFS".format(if (ru) java.util.Locale("ru") else java.util.Locale.US, it) }
                ?: DiagnosticsDisplay.unavailable(ru)
            appendLine("- ${t("Пиковый RMS", "Peak RMS")}: $peak")
            appendLine("- ${t("Пересечений порога", "Threshold crossings")}: ${a.thresholdCrossings}")
            val sr = a.sampleRateHz?.let { DiagnosticsDisplay.rate(it, ru) } ?: DiagnosticsDisplay.unavailable(ru)
            appendLine("- ${t("Частота дискретизации", "Sample rate")}: $sr")
        }

        report.cellularSummary?.let { c ->
            appendLine()
            appendLine("## ${t("Сотовая диагностика (локально)", "Cellular diagnostics (local)")}")
            appendLine("- ${t("Наблюдений", "Observations")}: ${c.observationCount}")
            appendLine("- ${t("Технология serving cell", "Serving technology")}: ${DiagnosticsDisplay.optionalValue(c.servingTechnology, ru)}")
            appendLine("- ${t("Диапазон", "Band")}: ${DiagnosticsDisplay.optionalValue(c.decodedBand, ru)}")
            val region = if (c.regionName != null && c.regionMcc != null) "${c.regionName} (MCC ${c.regionMcc})" else DiagnosticsDisplay.unavailable(ru)
            appendLine("- ${t("Регион", "Region")}: $region")
            val findings = if (c.findingCodes.isEmpty()) t("нет", "none") else c.findingCodes.joinToString()
            appendLine("- ${t("Коды индикаторов", "Indicator codes")}: $findings")
        }

        appendLine()
        appendLine("## ${t("Приватность и защита", "Privacy & protection")}")
        for (perm in report.declaredPermissions) {
            appendLine("- ${perm.label}: ${if (perm.granted) t("Разрешено", "Granted") else t("Не разрешено", "Not granted")}")
        }
        appendLine("- ${t("PIN-вход", "App PIN")}: ${yesNo(report.pinEnabled, ru)}")
        appendLine("- ${t("Ключ журнала привязан к PIN", "PIN-bound journal key")}: ${yesNo(report.pinBoundJournal, ru)}")
        appendLine("- ${t("Записей в зашифрованном журнале", "Encrypted journal entries")}: ${report.journalEntryCount}")
    }

    private fun yesNo(value: Boolean, russian: Boolean): String =
        if (value) (if (russian) "да" else "yes") else (if (russian) "нет" else "no")
}
