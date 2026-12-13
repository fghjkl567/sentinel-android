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
        previous: List<CellSample> = emptyList()
    ): List<Finding> {
        val findings = mutableListOf<Finding>()
        val serving = current.firstOrNull { it.registered }
        val previousServing = previous.firstOrNull { it.registered }

        if (serving == null) {
            findings += Finding(
                code = "NO_SERVING_CELL_DATA",
                title = "Нет данных о serving cell",
                explanation = "Android не предоставил зарегистрированную соту. Это ограничение наблюдения, а не признак атаки.",
                severity = Severity.INFO
            )
            return findings
        }

        if (serving.technology.equals("GSM", ignoreCase = true)) {
            findings += Finding(
                code = "LEGACY_2G",
                title = "Устройство зарегистрировано в 2G",
                explanation = "Сети 2G имеют более слабые механизмы защиты. Причиной может быть покрытие, настройки оператора или устройства; само по себе это не доказывает IMSI-catcher.",
                severity = Severity.MODERATE
            )
        }

        if (previousServing != null &&
            (previousServing.technology != serving.technology ||
                previousServing.identity != serving.identity)
        ) {
            findings += Finding(
                code = "SERVING_CELL_CHANGED",
                title = "Изменилась обслуживающая сота",
                explanation = "Смена соты или технологии обычна при перемещении и handover. Сопоставьте время, место и последующие наблюдения; единичная смена не доказывает перехват.",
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
                title = "Резко изменился уровень сигнала",
                explanation = "Изменение уровня на 20 dB и более может быть связано с движением, препятствиями, handover или радиосредой. Это слабый контекстный индикатор, не доказательство подмены базовой станции.",
                severity = Severity.LOW
            )
        }

        if (findings.isEmpty()) {
            findings += Finding(
                code = "NO_SIMPLE_ANOMALY",
                title = "Простые индикаторы не сработали",
                explanation = "Это не подтверждает безопасность сети: обычное приложение не имеет полного доступа к диагностике модема и не может гарантированно обнаруживать IMSI-catcher.",
                severity = Severity.INFO
            )
        }
        return findings
    }
}
