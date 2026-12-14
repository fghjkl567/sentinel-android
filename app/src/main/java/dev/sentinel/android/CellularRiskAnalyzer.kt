package dev.sentinel.android

/**
 * Conservative, explainable indicators. These findings are not proof of interception.
 */
object CellularRiskAnalyzer {
    data class CellSample(
        val technology: String,
        val registered: Boolean,
        val identity: String,
        val signalDbm: Int
    )

    enum class Severity { INFO, LOW, MODERATE }

    data class Finding(
        val code: String,
        val title: String,
        val explanation: String,
        val severity: Severity
    )

    fun evaluate(
        current: List<CellSample>,
        previous: List<CellSample> = emptyList(),
        isRussian: Boolean = true
    ): List<Finding> {
        val findings = mutableListOf<Finding>()
        val serving = current.firstOrNull { it.registered }
        val previousServing = previous.firstOrNull { it.registered }

        if (serving == null) {
            findings += Finding(
                code = "NO_SERVING_CELL_DATA",
                title = UiText.get(isRussian, "Нет данных о serving cell", "No serving-cell data"),
                explanation = UiText.get(isRussian, "Android не предоставил зарегистрированную соту. Это ограничение наблюдения, а не признак атаки.", "Android did not provide a registered cell. This is an observation limitation, not an attack indicator."),
                severity = Severity.INFO
            )
            return findings
        }

        if (serving.technology.equals("GSM", ignoreCase = true)) {
            findings += Finding(
                code = "LEGACY_2G",
                title = UiText.get(isRussian, "Устройство зарегистрировано в 2G", "Device is registered on 2G"),
                explanation = UiText.get(isRussian, "Сети 2G имеют более слабые механизмы защиты. Причиной может быть покрытие, настройки оператора или устройства; само по себе это не доказывает IMSI-catcher.", "2G networks have weaker security mechanisms. Coverage or carrier/device settings may explain this; by itself, this does not prove an IMSI catcher."),
                severity = Severity.LOW
            )
        }

        if (previousServing != null &&
            (previousServing.technology != serving.technology ||
                previousServing.identity != serving.identity)
        ) {
            findings += Finding(
                code = "SERVING_CELL_CHANGED",
                title = UiText.get(isRussian, "Изменилась обслуживающая сота", "Serving cell changed"),
                explanation = UiText.get(isRussian, "Смена соты или технологии обычна при перемещении и handover. Сопоставьте время, место и последующие наблюдения; единичная смена не доказывает перехват.", "Cell or technology changes are normal during movement and handover. Compare timing, location and later observations; a single change does not prove interception."),
                severity = Severity.INFO
            )
        }

        if (previousServing != null &&
            previousServing.signalDbm != Int.MAX_VALUE &&
            serving.signalDbm != Int.MAX_VALUE &&
            kotlin.math.abs(previousServing.signalDbm - serving.signalDbm) >= 20
        ) {
            findings += Finding(
                code = "SIGNAL_STEP",
                title = UiText.get(isRussian, "Резко изменился уровень сигнала", "Signal level changed sharply"),
                explanation = UiText.get(isRussian, "Изменение уровня на 20 dB и более может быть связано с движением, препятствиями, handover или радиосредой. Это слабый контекстный индикатор, не доказательство подмены базовой станции.", "A change of 20 dB or more may result from movement, obstacles, handover or radio conditions. This is a weak contextual indicator, not proof of a rogue base station."),
                severity = Severity.LOW
            )
        }

        if (findings.isEmpty()) {
            findings += Finding(
                code = "NO_SIMPLE_ANOMALY",
                title = UiText.get(isRussian, "Простые индикаторы не сработали", "No basic indicators triggered"),
                explanation = UiText.get(isRussian, "Это не подтверждает безопасность сети: обычное приложение не имеет полного доступа к диагностике модема и не может гарантированно обнаруживать IMSI-catcher.", "This does not establish that the network is safe: an ordinary app lacks full modem diagnostics and cannot guarantee IMSI-catcher detection."),
                severity = Severity.INFO
            )
        }
        return findings
    }
}
