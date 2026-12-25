package dev.sentinel.android

import kotlin.math.abs
import kotlin.math.roundToInt

data class SensorAvailabilitySnapshot(
    val micPermissionGranted: Boolean = false,
    val micOsMuted: Boolean = false,
    val consecutiveZeroAudioFrames: Int = 0,
    val otherActiveRecordingsCount: Int = 0,
    val callOrVoipModeActive: Boolean = false,
    val externalAudioInputConnected: Boolean = false,
    val cameraOsDisabled: Boolean = false,
    val cameraBusyByOtherApp: Boolean = false,
    val magnetometerAvailable: Boolean = false,
    val magneticFieldMicroTesla: Float? = null,
    val magneticBaselineMicroTesla: Float? = null,
    val emfAnomalyThresholdMicroTesla: Float = DEFAULT_EMF_THRESHOLD_UT
) {
    val isMicEffectivelyBlocked: Boolean
        get() = !micPermissionGranted || micOsMuted || consecutiveZeroAudioFrames >= ZERO_FRAME_MUTE_THRESHOLD

    val isCameraEffectivelyBlocked: Boolean
        get() = cameraOsDisabled

    val magneticDeltaMicroTesla: Float?
        get() {
            val cur = magneticFieldMicroTesla ?: return null
            val base = magneticBaselineMicroTesla ?: EARTH_NOMINAL_FIELD_UT
            return abs(cur - base)
        }

    val emfAnomalyDetected: Boolean
        get() = (magneticDeltaMicroTesla ?: 0f) >= emfAnomalyThresholdMicroTesla.coerceIn(10f, 120f)

    companion object {
        const val ZERO_FRAME_MUTE_THRESHOLD = 3
        const val EARTH_NOMINAL_FIELD_UT = 48f
        const val DEFAULT_EMF_THRESHOLD_UT = 25f
    }
}

data class AlternativeDetectionMethod(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val statusRu: String,
    val statusEn: String,
    val active: Boolean,
    val alert: Boolean = false
)

data class SensorFallbackReport(
    val micBlocked: Boolean,
    val cameraBlocked: Boolean,
    val fallbackRecommended: Boolean,
    val emfAnomalyDetected: Boolean,
    val headlineRu: String,
    val headlineEn: String,
    val methods: List<AlternativeDetectionMethod>
)

/**
 * Pure-Kotlin evaluator for honest alternative detection & protection methods
 * when Android's system privacy toggles or permissions block the microphone or camera.
 * Never attempts to bypass OS sensor privacy toggles.
 */
object SensorFallbackEvaluator {
    fun evaluate(snapshot: SensorAvailabilitySnapshot): SensorFallbackReport {
        val micBlocked = snapshot.isMicEffectivelyBlocked
        val camBlocked = snapshot.isCameraEffectivelyBlocked
        val emfAlert = snapshot.magnetometerAvailable && snapshot.emfAnomalyDetected

        val methods = buildList {
            add(
                AlternativeDetectionMethod(
                    id = "audio_sessions",
                    titleRu = "Телеметрия аудиосессий ОС (activeRecordingConfigurations)",
                    titleEn = "OS audio session telemetry (activeRecordingConfigurations)",
                    statusRu = when {
                        snapshot.otherActiveRecordingsCount > 0 -> "Обнаружено сторонних сессий записи: ${snapshot.otherActiveRecordingsCount}"
                        snapshot.callOrVoipModeActive -> "Активен режим вызова / VoIP"
                        snapshot.externalAudioInputConnected -> "Подключён внешний аудиовход (USB/BT/гарнитура)"
                        else -> "Сторонние сессии записи не обнаружены (работает и при выкл. микрофоне)"
                    },
                    statusEn = when {
                        snapshot.otherActiveRecordingsCount > 0 -> "Active external recording sessions: ${snapshot.otherActiveRecordingsCount}"
                        snapshot.callOrVoipModeActive -> "Call / VoIP audio mode active"
                        snapshot.externalAudioInputConnected -> "External audio input connected (USB/BT/headset)"
                        else -> "No external recording sessions reported (works with mic muted)"
                    },
                    active = true,
                    alert = snapshot.otherActiveRecordingsCount > 0 || snapshot.callOrVoipModeActive
                )
            )
            add(
                AlternativeDetectionMethod(
                    id = "magnetometer_emf",
                    titleRu = "Магнитометр (поиск электроники/динамиков рядом, мкТл)",
                    titleEn = "Magnetometer EMF sweep (nearby electronics/speakers, µT)",
                    statusRu = when {
                        !snapshot.magnetometerAvailable -> "Датчик магнитного поля недоступен на устройстве"
                        snapshot.magneticFieldMicroTesla == null -> "Готов к замеру (0 опасных прав)"
                        emfAlert -> "Аномалия поля: ${snapshot.magneticFieldMicroTesla.roundToInt()} мкТл (Δ${snapshot.magneticDeltaMicroTesla?.roundToInt() ?: 0} мкТл) — проверьте предметы рядом"
                        else -> "Норма: ${snapshot.magneticFieldMicroTesla.roundToInt()} мкТл (Δ${snapshot.magneticDeltaMicroTesla?.roundToInt() ?: 0} мкТл)"
                    },
                    statusEn = when {
                        !snapshot.magnetometerAvailable -> "Magnetometer sensor unavailable on this device"
                        snapshot.magneticFieldMicroTesla == null -> "Ready to sweep (0 dangerous permissions)"
                        emfAlert -> "Field spike: ${snapshot.magneticFieldMicroTesla.roundToInt()} µT (Δ${snapshot.magneticDeltaMicroTesla?.roundToInt() ?: 0} µT) — inspect nearby objects"
                        else -> "Normal: ${snapshot.magneticFieldMicroTesla.roundToInt()} µT (Δ${snapshot.magneticDeltaMicroTesla?.roundToInt() ?: 0} µT)"
                    },
                    active = snapshot.magnetometerAvailable,
                    alert = emfAlert
                )
            )
            add(
                AlternativeDetectionMethod(
                    id = "camera_callback",
                    titleRu = "Монитор доступности камеры ОС (AvailabilityCallback)",
                    titleEn = "OS camera availability monitor (AvailabilityCallback)",
                    statusRu = if (snapshot.cameraBusyByOtherApp) {
                        "Камера занята сторонним процессом!"
                    } else {
                        "Отслеживает попытки запуска камеры (даже без разрешения CAMERA)"
                    },
                    statusEn = if (snapshot.cameraBusyByOtherApp) {
                        "Camera currently occupied by another process!"
                    } else {
                        "Watches camera open attempts (works without CAMERA permission)"
                    },
                    active = true,
                    alert = snapshot.cameraBusyByOtherApp
                )
            )
            add(
                AlternativeDetectionMethod(
                    id = "speaker_masking",
                    titleRu = "Акустическая маскировка через динамик",
                    titleEn = "Speaker-only acoustic masking",
                    statusRu = "Работает полностью независимо от микрофона — защищает разговор от внешних диктофонов",
                    statusEn = "Works independently of the microphone — masks speech against external recorders",
                    active = true
                )
            )
            add(
                AlternativeDetectionMethod(
                    id = "radio_cellular_dns",
                    titleRu = "Сотовая сеть, ЧС БС, BLE/Wi-Fi и DNS-инспектор",
                    titleEn = "Cellular BS Blacklist, BLE/Wi-Fi audit & DNS inspector",
                    statusRu = "Активны без микрофона и камеры — выявляют скрытые радиомаяки, сомнительные БС и сетевую активность",
                    statusEn = "Active without mic/camera — detect radio trackers, suspicious cell towers & DNS activity",
                    active = true
                )
            )
        }

        val headlineRu = when {
            micBlocked && camBlocked -> "Микрофон и камера отключены ОС — активны альтернативные методы диагностики"
            micBlocked -> "Микрофон заглушён ОС (или нет прав) — используйте альтернативные методы (аудиосессии, магнитометр, маскировка динамиком, радио/БС)"
            camBlocked -> "Камера отключена средствами Android — активны callback доступности, магнитометр и радиоаудит"
            else -> "Датчики доступны · альтернативные методы (магнитометр, аудиосессии, радио/БС) также активны"
        }
        val headlineEn = when {
            micBlocked && camBlocked -> "Mic & camera disabled by OS — alternative diagnostic methods are active"
            micBlocked -> "Microphone muted by OS (or denied) — using alternative methods (audio sessions, magnetometer, speaker masking, radio/BS)"
            camBlocked -> "Camera disabled by Android — availability callbacks, magnetometer & radio audit remain active"
            else -> "Sensors available · alternative methods (magnetometer, audio sessions, radio/BS) are also ready"
        }

        return SensorFallbackReport(
            micBlocked = micBlocked,
            cameraBlocked = camBlocked,
            fallbackRecommended = micBlocked || camBlocked,
            emfAnomalyDetected = emfAlert,
            headlineRu = headlineRu,
            headlineEn = headlineEn,
            methods = methods
        )
    }

    fun isDigitalZeroFrame(samples: ShortArray, count: Int): Boolean {
        if (count <= 0) return false
        val limit = count.coerceAtMost(samples.size)
        for (i in 0 until limit) {
            if (samples[i].toInt() != 0) return false
        }
        return true
    }
}
