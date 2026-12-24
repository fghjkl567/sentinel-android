package dev.sentinel.android

enum class RoomStepStatus {
    PASS,
    WARN,
    PENDING
}

data class RoomCheckStep(
    val key: String,
    val status: RoomStepStatus,
    val title: String,
    val detail: String
)

data class RoomCheckInput(
    val noiseBaselineDbfs: Double?,
    val beaconScan: BeaconScanResult?,
    val hygieneWarningCount: Int?,
    val activeRecordingCount: Int?,
    val activeRadioCount: Int?,
    val radioReady: Boolean?
)

data class RoomCheckReport(
    val steps: List<RoomCheckStep>,
    val completedSteps: Int,
    val warningSteps: Int,
    val summary: String
)

object RoomCheckEvaluator {
    fun evaluate(input: RoomCheckInput, isRussian: Boolean): RoomCheckReport {
        fun t(ru: String, en: String) = if (isRussian) ru else en
        val steps = mutableListOf<RoomCheckStep>()

        steps += if (input.noiseBaselineDbfs != null) {
            RoomCheckStep(
                key = "acoustic",
                status = RoomStepStatus.PASS,
                title = t("1. Калибровка шумового фона", "1. Room noise-floor calibration"),
                detail = t(
                    "Базовый фон откалиброван: ${"%.1f".format(java.util.Locale("ru"), input.noiseBaselineDbfs)} dBFS.",
                    "Baseline calibrated: ${"%.1f".format(java.util.Locale.US, input.noiseBaselineDbfs)} dBFS."
                )
            )
        } else {
            RoomCheckStep(
                key = "acoustic",
                status = RoomStepStatus.PENDING,
                title = t("1. Калибровка шумового фона", "1. Room noise-floor calibration"),
                detail = t("Запустите измерение в разделе «Акустика» и откалибруйте фон.", "Start measurement in Acoustic and calibrate room noise floor.")
            )
        }

        steps += when (val scan = input.beaconScan) {
            is BeaconScanResult.Detected -> if (scan.detection.action == BeaconAction.IGNORE) {
                RoomCheckStep(
                    key = "acoustic",
                    status = RoomStepStatus.PASS,
                    title = t("2. Скан ВЧ-полосы (>= 17,5 кГц)", "2. High-frequency scan (>= 17.5 kHz)"),
                    detail = t("Обнаруженный пик находится в списке игнорирования.", "Detected peak matches an ignored rule.")
                )
            } else {
                RoomCheckStep(
                    key = "acoustic",
                    status = RoomStepStatus.WARN,
                    title = t("2. Скан ВЧ-полосы (>= 17,5 кГц)", "2. High-frequency scan (>= 17.5 kHz)"),
                    detail = t(
                        "Замечен узкополосный пик ~${"%.1f".format(java.util.Locale("ru"), scan.detection.frequencyHz / 1000.0)} кГц (SNR ${"%.1f".format(java.util.Locale("ru"), scan.detection.snrDb)} дБ).",
                        "Narrowband peak around ${"%.1f".format(java.util.Locale.US, scan.detection.frequencyHz / 1000.0)} kHz (SNR ${"%.1f".format(java.util.Locale.US, scan.detection.snrDb)} dB)."
                    )
                )
            }
            BeaconScanResult.Quiet -> RoomCheckStep(
                key = "acoustic",
                status = RoomStepStatus.PASS,
                title = t("2. Скан ВЧ-полосы (>= 17,5 кГц)", "2. High-frequency scan (>= 17.5 kHz)"),
                detail = t("Узкополосных пиков >= 17,5 кГц не обнаружено.", "No narrowband peaks >= 17.5 kHz observed.")
            )
            is BeaconScanResult.UnsupportedSampleRate -> RoomCheckStep(
                key = "acoustic",
                status = RoomStepStatus.WARN,
                title = t("2. Скан ВЧ-полосы (>= 17,5 кГц)", "2. High-frequency scan (>= 17.5 kHz)"),
                detail = t("Частота потока ниже 44,1 кГц; ВЧ-полоса недоступна.", "Sample rate is below 44.1 kHz; ultrasonic band unavailable.")
            )
            BeaconScanResult.HardwareUnsupported -> RoomCheckStep(
                key = "acoustic",
                status = RoomStepStatus.WARN,
                title = t("2. Скан ВЧ-полосы (>= 17,5 кГц)", "2. High-frequency scan (>= 17.5 kHz)"),
                detail = t("Микрофон сообщает об отсутствии поддержки near-ultrasound; анализ УЗ отключён.", "Microphone reports no near-ultrasound support; ultrasonic analysis is disabled.")
            )
            null -> RoomCheckStep(
                key = "acoustic",
                status = RoomStepStatus.PENDING,
                title = t("2. Скан ВЧ-полосы (>= 17,5 кГц)", "2. High-frequency scan (>= 17.5 kHz)"),
                detail = t("Ожидание данных акустического измерения.", "Waiting for acoustic scan data.")
            )
        }

        steps += when {
            input.hygieneWarningCount == null -> RoomCheckStep(
                key = "hygiene",
                status = RoomStepStatus.PENDING,
                title = t("3. Гигиена устройства и аудиомаршрут", "3. Device hygiene & audio route"),
                detail = t("Обновите карточку «Гигиена устройства».", "Refresh the Device hygiene card.")
            )
            input.hygieneWarningCount > 0 || (input.activeRecordingCount ?: 0) > 0 -> RoomCheckStep(
                key = "hygiene",
                status = RoomStepStatus.WARN,
                title = t("3. Гигиена устройства и аудиомаршрут", "3. Device hygiene & audio route"),
                detail = t(
                    "Замечаний гигиены: ${input.hygieneWarningCount}, активных аудиозаписей: ${input.activeRecordingCount ?: 0}.",
                    "Hygiene warnings: ${input.hygieneWarningCount}, active recordings: ${input.activeRecordingCount ?: 0}."
                )
            )
            else -> RoomCheckStep(
                key = "hygiene",
                status = RoomStepStatus.PASS,
                title = t("3. Гигиена устройства и аудиомаршрут", "3. Device hygiene & audio route"),
                detail = t("Критичных замечаний и активных аудиозаписей не выявлено.", "No hygiene warnings or active audio recordings reported.")
            )
        }

        steps += when {
            input.activeRadioCount == null -> RoomCheckStep(
                key = "radio",
                status = RoomStepStatus.PENDING,
                title = t("4. Радио-периметр", "4. Radio perimeter"),
                detail = t("Обновите карточку «Приватная встреча и радио-периметр».", "Refresh the Private meeting & radio perimeter card.")
            )
            input.radioReady == true -> RoomCheckStep(
                key = "radio",
                status = RoomStepStatus.PASS,
                title = t("4. Радио-периметр", "4. Radio perimeter"),
                detail = t("Все наблюдаемые радиоинтерфейсы выключены.", "All observed radio interfaces are off.")
            )
            else -> RoomCheckStep(
                key = "radio",
                status = RoomStepStatus.WARN,
                title = t("4. Радио-периметр", "4. Radio perimeter"),
                detail = t("Активных радиоинтерфейсов: ${input.activeRadioCount}.", "Active radio interfaces: ${input.activeRadioCount}.")
            )
        }

        val completed = steps.count { it.status != RoomStepStatus.PENDING }
        val warnings = steps.count { it.status == RoomStepStatus.WARN }
        val summary = when {
            completed < steps.size -> t(
                "Проверка комнаты: выполнено $completed из ${steps.size} (замечаний: $warnings)",
                "Room check: $completed of ${steps.size} steps completed ($warnings warnings)"
            )
            warnings == 0 -> t("Проверка комнаты: все ${steps.size} шага пройдены без замечаний", "Room check: all ${steps.size} steps clear")
            else -> t("Проверка комнаты завершена: требуют внимания $warnings из ${steps.size}", "Room check complete: $warnings of ${steps.size} steps need attention")
        }
        return RoomCheckReport(steps = steps, completedSteps = completed, warningSteps = warnings, summary = summary)
    }
}
