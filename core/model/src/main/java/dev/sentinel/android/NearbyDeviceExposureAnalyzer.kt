package dev.sentinel.android

import kotlin.math.pow
import kotlin.math.roundToInt

enum class NearbySignalTransport {
    BLE_ADVERTISEMENT,
    WIFI_AP_OR_HOTSPOT,
    BLUETOOTH_AUDIO_OR_BONDED,
    USB_PERIPHERAL
}

enum class NearbyDeviceCategory {
    SMARTPHONE_TABLET,
    SMART_SPEAKER_TV,
    IP_CAMERA_RECORDER,
    BLE_TRACKER,
    AUDIO_HEADSET_MIC,
    IOT_ACCESS_POINT,
    UNKNOWN;

    fun label(isRussian: Boolean): String = when (this) {
        SMARTPHONE_TABLET -> if (isRussian) "Смартфон / Планшет" else "Smartphone / Tablet"
        SMART_SPEAKER_TV -> if (isRussian) "Умная колонка / ТВ" else "Smart speaker / TV"
        IP_CAMERA_RECORDER -> if (isRussian) "IP-камера / Регистратор" else "IP camera / Recorder"
        BLE_TRACKER -> if (isRussian) "BLE-трекер" else "BLE tracker"
        AUDIO_HEADSET_MIC -> if (isRussian) "Гарнитура / Аудио" else "Headset / Audio"
        IOT_ACCESS_POINT -> if (isRussian) "Wi-Fi роутер / Точка доступа" else "Wi-Fi router / Access point"
        UNKNOWN -> if (isRussian) "Неизвестное устройство" else "Unknown device"
    }
}

enum class NearbyExposureLevel { LOW, MODERATE, ELEVATED }

data class NearbySignalObservation(
    val id: String,
    val transport: NearbySignalTransport,
    val displayName: String,
    val vendorHint: String? = null,
    val rssiDbm: Int? = null,
    val manufacturerCompanyId: Int? = null,
    val serviceUuids: Set<String> = emptySet(),
    val wifiCapabilities: String = "",
    val isHiddenSsid: Boolean = false,
    val sightingCount: Int = 1
)

data class NearbyDeviceExposureAssessment(
    val observation: NearbySignalObservation,
    val category: NearbyDeviceCategory,
    val estimatedDistanceMeters: Double?,
    val exposureLevel: NearbyExposureLevel,
    val hasLikelyMicrophone: Boolean,
    val ultrasonicSurface: Boolean,
    val weakWirelessSecurity: Boolean,
    val trackerIndicator: Boolean,
    val riskFactorsRu: List<String>,
    val riskFactorsEn: List<String>,
    val recommendationRu: String,
    val recommendationEn: String
)

data class NearbyEnvironmentReport(
    val assessments: List<NearbyDeviceExposureAssessment>,
    val phoneCount: Int,
    val micBearingCount: Int,
    val trackerCount: Int,
    val weakWirelessCount: Int,
    val liveUltrasonicDetected: Boolean,
    val room2gAnomalyActive: Boolean
) {
    companion object {
        fun honestDisclaimer(isRussian: Boolean): String = if (isRussian) {
            "Честная граница: модуль работает строго пассивно по открытым широковещательным метаданным эфира (без активного сканирования портов и без атак). Он не может определить, включён ли диктофон или шпионское ПО на чужом телефоне, но показывает устройства рядом, их класс и типовую поверхность риска (микрофон, УЗ-трекинг, слабый Wi-Fi, BLE-трекеры)."
        } else {
            "Honest boundary: this module operates strictly passively on public broadcast metadata (no port scans, no probing, no attacks). It cannot tell whether a recorder or spyware is running on someone else's phone, but highlights nearby devices, their class, and observable risk surfaces (microphones, ultrasonic tracking, weak Wi-Fi, BLE trackers)."
        }
    }
}

/**
 * Pure-Kotlin passive exposure & acoustic/RF risk analyzer for nearby smartphones, smart speakers,
 * IP cameras, BLE trackers, audio peripherals, and Wi-Fi access points.
 */
object NearbyDeviceExposureAnalyzer {
    private const val COMPANY_APPLE = 0x004C
    private const val COMPANY_SAMSUNG = 0x0075
    private const val COMPANY_GOOGLE = 0x00E0
    private const val COMPANY_XIAOMI = 0x038F
    private const val COMPANY_HUAWEI = 0x027D

    private val ROUTER_HEX_SUFFIX_REGEX = Regex(
        "^(xiaomi|redmi|huawei|honor|zte|alcatel|lenovo|asus|tp-link|tplink|keenetic|mercusys|tenda|netgear|d-link|dlink|linksys|mikrotik)[_-][0-9a-f]{3,8}([_-].*)?$"
    )
    private val ROUTER_MODEL_REGEX = Regex(
        "(^|[\\s_-])(ax\\d{3,4}|ac\\d{3,4}|be\\d{3,4}|dir-\\d+|rt-[a-z0-9]+|tl-[a-z0-9]+|archer|deco|keenetic|mikrotik|tp-link|tplink|mercusys|tenda|netgear|linksys|d-link|dlink|zyxel|fritz!?box|unifi|ubiquiti|totolink|netis|upvel|sagemcom|sercomm|eltex|iskratel|mirouter|mi[_-]router|router|repeater|extender|mesh)($|[\\s_-])"
    )
    private val ROUTER_BAND_OR_ISP_REGEX = Regex(
        "([_-](5g|5ghz|2g|2\\.4g|2\\.4ghz|ext|guest|plus|pro_5g)$|\\b(5ghz|2\\.4ghz|rostelecom|beeline|mgts|dom\\.?ru|starlink|er-telecom)\\b)"
    )

    internal fun isLikelyWifiRouter(nameLower: String, capsUpper: String): Boolean {
        if (capsUpper.contains("WPS")) return true
        if (ROUTER_HEX_SUFFIX_REGEX.matches(nameLower)) return true
        if (ROUTER_MODEL_REGEX.containsMatchIn(nameLower)) return true
        if (ROUTER_BAND_OR_ISP_REGEX.containsMatchIn(nameLower)) return true
        if (nameLower.startsWith("huawei-") || nameLower.startsWith("huawei_") ||
            nameLower.startsWith("honor_router") || nameLower.startsWith("honor-router") ||
            nameLower.startsWith("xiaomi_") || nameLower.startsWith("xiaomi-") ||
            nameLower.startsWith("redmi_ax") || nameLower.startsWith("mts_") ||
            nameLower.startsWith("mts-")
        ) return true
        return false
    }

    fun analyze(
        observations: List<NearbySignalObservation>,
        liveUltrasonicDetected: Boolean = false,
        room2gAnomalyActive: Boolean = false
    ): NearbyEnvironmentReport {
        val assessments = observations.map { obs ->
            evaluateSingle(obs, liveUltrasonicDetected, room2gAnomalyActive)
        }.sortedWith(
            compareByDescending<NearbyDeviceExposureAssessment> { it.exposureLevel.ordinal }
                .thenBy { it.estimatedDistanceMeters ?: Double.MAX_VALUE }
        )
        return NearbyEnvironmentReport(
            assessments = assessments,
            phoneCount = assessments.count { it.category == NearbyDeviceCategory.SMARTPHONE_TABLET },
            micBearingCount = assessments.count { it.hasLikelyMicrophone },
            trackerCount = assessments.count { it.trackerIndicator },
            weakWirelessCount = assessments.count { it.weakWirelessSecurity },
            liveUltrasonicDetected = liveUltrasonicDetected,
            room2gAnomalyActive = room2gAnomalyActive
        )
    }

    fun classify(obs: NearbySignalObservation): NearbyDeviceCategory {
        val name = obs.displayName.lowercase()
        val vendor = obs.vendorHint.orEmpty().lowercase()
        val uuids = obs.serviceUuids.map { it.lowercase() }.toSet()

        if (uuids.any { it.contains("feed") || it.contains("fd44") || it.contains("fd5a") } ||
            name.contains("airtag") || name.contains("smarttag") || name.contains("tile") || name.contains("chipolo")
        ) {
            return NearbyDeviceCategory.BLE_TRACKER
        }
        if (name.contains("cam") || name.contains("ipc") || name.contains("hikvision") ||
            name.contains("dahua") || name.contains("ezviz") || name.contains("wyze") ||
            name.contains("reolink") || name.contains("baby") || name.contains("dvr")
        ) {
            return NearbyDeviceCategory.IP_CAMERA_RECORDER
        }
        if (name.contains("echo") || name.contains("alexa") || name.contains("homepod") ||
            name.contains("yandex") || name.contains("station") || name.contains("nest") ||
            name.contains("smart tv") || name.contains("bravia") || name.contains("webos") ||
            name.contains("tizen tv") || name.contains("chromecast")
        ) {
            return NearbyDeviceCategory.SMART_SPEAKER_TV
        }
        if (obs.transport == NearbySignalTransport.BLUETOOTH_AUDIO_OR_BONDED ||
            obs.transport == NearbySignalTransport.USB_PERIPHERAL ||
            name.contains("airpods") || name.contains("buds") || name.contains("headset") ||
            name.contains("earbuds") || name.contains("jbl") || name.contains("sony wh")
        ) {
            return NearbyDeviceCategory.AUDIO_HEADSET_MIC
        }
        if (obs.transport == NearbySignalTransport.WIFI_AP_OR_HOTSPOT &&
            isLikelyWifiRouter(name, obs.wifiCapabilities.uppercase())
        ) {
            return NearbyDeviceCategory.IOT_ACCESS_POINT
        }
        if (obs.manufacturerCompanyId in setOf(COMPANY_APPLE, COMPANY_SAMSUNG, COMPANY_GOOGLE, COMPANY_XIAOMI, COMPANY_HUAWEI) ||
            uuids.any { it.contains("fe2c") } ||
            name.contains("iphone") || name.contains("ipad") || name.contains("galaxy") ||
            name.contains("pixel") || name.contains("redmi") || name.contains("poco") ||
            name.contains("xiaomi") || name.contains("huawei") || name.contains("honor") ||
            name.contains("oneplus") || name.contains("androidap") ||
            vendor.contains("apple") || vendor.contains("samsung") || vendor.contains("xiaomi")
        ) {
            return NearbyDeviceCategory.SMARTPHONE_TABLET
        }
        if (obs.transport == NearbySignalTransport.WIFI_AP_OR_HOTSPOT) {
            return NearbyDeviceCategory.IOT_ACCESS_POINT
        }
        return NearbyDeviceCategory.UNKNOWN
    }

    fun estimateDistanceMeters(rssiDbm: Int?): Double? {
        if (rssiDbm == null || rssiDbm !in -110..-20) return null
        val txPower = -59.0
        val n = 2.4
        val meters = 10.0.pow((txPower - rssiDbm.toDouble()) / (10.0 * n))
        return (meters * 10.0).roundToInt() / 10.0
    }

    private fun evaluateSingle(
        obs: NearbySignalObservation,
        liveUltrasonicDetected: Boolean,
        room2gAnomalyActive: Boolean
    ): NearbyDeviceExposureAssessment {
        val category = classify(obs)
        val dist = estimateDistanceMeters(obs.rssiDbm)
        val caps = obs.wifiCapabilities.uppercase()

        val hasMic = category in setOf(
            NearbyDeviceCategory.SMARTPHONE_TABLET,
            NearbyDeviceCategory.SMART_SPEAKER_TV,
            NearbyDeviceCategory.IP_CAMERA_RECORDER,
            NearbyDeviceCategory.AUDIO_HEADSET_MIC
        )
        val ultrasonicSurface = category in setOf(
            NearbyDeviceCategory.SMARTPHONE_TABLET,
            NearbyDeviceCategory.SMART_SPEAKER_TV
        )
        val trackerIndicator = category == NearbyDeviceCategory.BLE_TRACKER ||
            (obs.transport == NearbySignalTransport.BLE_ADVERTISEMENT && obs.sightingCount >= 4 && obs.displayName.isBlank())
        val weakWifi = obs.transport == NearbySignalTransport.WIFI_AP_OR_HOTSPOT && (
            caps.contains("WEP") ||
                caps.contains("TKIP") ||
                caps.contains("WPS") ||
                (caps.isNotBlank() && !caps.contains("WPA") && !caps.contains("SAE") && !caps.contains("RSN"))
            )

        val ru = mutableListOf<String>()
        val en = mutableListOf<String>()

        if (category == NearbyDeviceCategory.SMARTPHONE_TABLET) {
            ru += "Смартфон/планшет рядом: встроенные микрофоны (потенциальный захват речи поблизости)"
            en += "Nearby smartphone/tablet: built-in microphones (potential close-range speech capture)"
            if (obs.transport == NearbySignalTransport.BLE_ADVERTISEMENT) {
                ru += "Открытая BLE-реклама (Continuity/Fast Pair): выдаёт присутствие и экосистему ОС в эфире"
                en += "Open BLE advertisement (Continuity/Fast Pair): broadcasts presence and OS ecosystem"
            }
            if (room2gAnomalyActive) {
                ru += "Контекст зоны: зафиксирована 2G/БС-аномалия — уязвимость радиоканала для телефонов в этом месте"
                en += "Area context: 2G/tower anomaly observed — shared radio-link risk for phones in this zone"
            }
        }
        if (category == NearbyDeviceCategory.IP_CAMERA_RECORDER) {
            ru += "Класс IP-камеры/регистратора: вероятны камера и микрофон в помещении"
            en += "IP camera/recorder class: likely camera and microphone in the room"
        }
        if (category == NearbyDeviceCategory.SMART_SPEAKER_TV) {
            ru += "Умная колонка / Smart TV: постоянно активный голосовой микрофон и/или УЗ-динамик"
            en += "Smart speaker / TV: always-listening voice mic and/or ultrasonic emitter surface"
        }
        if (ultrasonicSurface) {
            if (liveUltrasonicDetected) {
                ru += "УЗ-контекст: сейчас в комнате активен ВЧ/УЗ-пик — проверьте этот аппарат как возможный источник/приёмник маяка (18–22 кГц)"
                en += "Ultrasonic context: live HF/US peak active now — inspect this device as a potential 18–22 kHz beacon source/receiver"
            } else {
                ru += "Подвержено УЗ-трекингу (18–22 кГц) через рекламные SDK и кросс-девайс маяки"
                en += "Exposed to 18–22 kHz ultrasonic cross-device tracking via ad SDKs"
            }
        }
        if (trackerIndicator) {
            ru += "Признаки BLE-трекера (AirTag / Find My / Tile / SmartTag или повторяющийся безымянный маяк)"
            en += "BLE tracker indicator (AirTag / Find My / Tile / SmartTag or persistent unnamed beacon)"
        }
        if (weakWifi) {
            ru += "Слабая защита Wi-Fi ($caps): риск перехвата/подмены трафика в открытой или устаревшей сети"
            en += "Weak Wi-Fi security ($caps): eavesdropping/spoofing exposure on open or legacy wireless"
        }
        if (obs.isHiddenSsid) {
            ru += "Скрытый SSID Wi-Fi (возможна служебная камера/точка IoT)"
            en += "Hidden Wi-Fi SSID (possible IoT camera or unlisted access point)"
        }
        if (ru.isEmpty()) {
            ru += "Базовое пассивное наблюдение без критических признаков"
            en += "Basic passive sighting with no elevated indicators"
        }

        val score = (if (trackerIndicator) 3 else 0) +
            (if (category == NearbyDeviceCategory.IP_CAMERA_RECORDER) 2 else 0) +
            (if (weakWifi) 2 else 0) +
            (if (ultrasonicSurface && liveUltrasonicDetected) 2 else 0) +
            (if (category == NearbyDeviceCategory.SMARTPHONE_TABLET && room2gAnomalyActive) 2 else 0) +
            (if (hasMic) 1 else 0) +
            (if (dist != null && dist <= 3.0) 1 else 0)

        val level = when {
            score >= 4 -> NearbyExposureLevel.ELEVATED
            score >= 2 -> NearbyExposureLevel.MODERATE
            else -> NearbyExposureLevel.LOW
        }

        val recRu = when {
            trackerIndicator -> "Проверьте вещи рядом и используйте системный поиск неизвестных трекеров."
            hasMic && dist != null && dist <= 4.0 -> "Близкое устройство с микрофоном: для приватного разговора используйте акустическую маскировку или отойдите."
            weakWifi -> "Не подключайтесь к этой точке без VPN/Private DNS."
            else -> "Сохраняйте базовую гигиену: выключайте лишние беспроводные интерфейсы на встречах."
        }
        val recEn = when {
            trackerIndicator -> "Check nearby belongings and run Android's unknown tracker alert scan."
            hasMic && dist != null && dist <= 4.0 -> "Close mic-bearing device: use local acoustic masking or move away for private talks."
            weakWifi -> "Avoid joining this network without VPN and Private DNS."
            else -> "Keep basic radio hygiene: disable unused radios during sensitive meetings."
        }

        return NearbyDeviceExposureAssessment(
            observation = obs,
            category = category,
            estimatedDistanceMeters = dist,
            exposureLevel = level,
            hasLikelyMicrophone = hasMic,
            ultrasonicSurface = ultrasonicSurface,
            weakWirelessSecurity = weakWifi,
            trackerIndicator = trackerIndicator,
            riskFactorsRu = ru,
            riskFactorsEn = en,
            recommendationRu = recRu,
            recommendationEn = recEn
        )
    }
}
