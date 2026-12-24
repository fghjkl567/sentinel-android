package dev.sentinel.android

enum class PrivacyTrafficLevel {
    CALM,
    ATTENTION,
    RISK
}

data class PrivacyTrafficLightInput(
    val ultrasonicAlertActive: Boolean = false,
    val cameraInUseByOtherApp: Boolean = false,
    val cellularModerateAlerts: Int = 0,
    val cellularLowAlerts: Int = 0,
    val highRiskAppCount: Int = 0,
    val hygieneWarningCount: Int = 0,
    val monitorRunning: Boolean = false,
    val micGranted: Boolean = false
)

data class PrivacyTrafficLightStatus(
    val level: PrivacyTrafficLevel,
    val title: String,
    val summary: String,
    val reasons: List<String>
)

/**
 * Pure-Kotlin aggregator that computes a clear 3-state privacy traffic light
 * (Calm / Attention / Risk) from live local sensor, cellular, camera and hygiene signals.
 */
object PrivacyTrafficLightEvaluator {
    fun evaluate(input: PrivacyTrafficLightInput, isRussian: Boolean): PrivacyTrafficLightStatus {
        val riskReasons = mutableListOf<String>()
        val attentionReasons = mutableListOf<String>()

        if (input.ultrasonicAlertActive) {
            riskReasons += if (isRussian) {
                "Зафиксирован ВЧ/УЗ-сигнал (>= 17,5 кГц)"
            } else {
                "HF/Ultrasonic signal detected (>= 17.5 kHz)"
            }
        }
        if (input.cameraInUseByOtherApp) {
            riskReasons += if (isRussian) {
                "Камера сейчас занята сторонним приложением"
            } else {
                "Camera is currently in use by another app"
            }
        }
        if (input.cellularModerateAlerts > 0) {
            riskReasons += if (isRussian) {
                "Аномалия БС (2G / пустые соседи / скачок сигнала)"
            } else {
                "Cell tower anomaly (2G / empty neighbors / signal spike)"
            }
        }

        if (input.highRiskAppCount > 0) {
            attentionReasons += if (isRussian) {
                "Приложений с опасной связкой прав: ${input.highRiskAppCount}"
            } else {
                "Apps with high-risk granted permissions: ${input.highRiskAppCount}"
            }
        }
        if (input.cellularLowAlerts > 0) {
            attentionReasons += if (isRussian) {
                "Сотовые предупреждения: ${input.cellularLowAlerts}"
            } else {
                "Cellular advisories: ${input.cellularLowAlerts}"
            }
        }
        if (input.hygieneWarningCount > 0) {
            attentionReasons += if (isRussian) {
                "Замечаний гигиены устройства: ${input.hygieneWarningCount}"
            } else {
                "Device hygiene warnings: ${input.hygieneWarningCount}"
            }
        }
        if (!input.micGranted) {
            attentionReasons += if (isRussian) {
                "Микрофон не разрешён — акустический контроль отключён"
            } else {
                "Microphone not granted — acoustic monitoring paused"
            }
        }

        return when {
            riskReasons.isNotEmpty() -> PrivacyTrafficLightStatus(
                level = PrivacyTrafficLevel.RISK,
                title = if (isRussian) "Повышенный риск" else "Elevated risk",
                summary = if (isRussian) {
                    "Обнаружены локальные аномалии — проверьте детали ниже."
                } else {
                    "Local anomalies detected — inspect details below."
                },
                reasons = (riskReasons + attentionReasons).take(4)
            )
            attentionReasons.isNotEmpty() -> PrivacyTrafficLightStatus(
                level = PrivacyTrafficLevel.ATTENTION,
                title = if (isRussian) "Требует внимания" else "Attention",
                summary = if (isRussian) {
                    "Критических угроз нет, но есть замечания по правам или среде."
                } else {
                    "No critical alerts, but there are permission or environment advisories."
                },
                reasons = attentionReasons.take(4)
            )
            else -> PrivacyTrafficLightStatus(
                level = PrivacyTrafficLevel.CALM,
                title = if (isRussian) "Спокойно" else "Calm",
                summary = if (input.monitorRunning) {
                    if (isRussian) "Фоновый контроль активен · локальных аномалий не выявлено."
                    else "Background guard active · no local anomalies detected."
                } else {
                    if (isRussian) "Локальных аномалий не выявлено."
                    else "No local anomalies detected."
                },
                reasons = emptyList()
            )
        }
    }
}
