package dev.sentinel.android

import kotlin.math.abs
import kotlin.math.sqrt

// ===================== 2.1 USB / JUICE-JACKING & ANTI-FORENSIC DETECTOR =====================

enum class UsbRiskLevel {
    SAFE,
    WARN,
    ALERT
}

data class UsbConnectionSnapshot(
    val connected: Boolean = false,
    val charging: Boolean = false,
    val dataFunctions: Set<String> = emptySet(),
    val adbActive: Boolean = false,
    val usbHostDevicesCount: Int = 0
)

data class UsbSecurityConfig(
    val monitorEnabled: Boolean = true,
    val alertOnDataChannel: Boolean = true,
    val autoLockOnDataChannel: Boolean = false
) {
    companion object {
        val Defaults = UsbSecurityConfig()
    }
}

data class UsbSecurityAssessment(
    val level: UsbRiskLevel,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String,
    val suspiciousFunctions: List<String> = emptyList()
)

object UsbSecurityAnalyzer {
    private val HIGH_RISK_FUNCTIONS = setOf("adb", "accessory", "rndis", "ncm", "hid", "midi")
    private val DATA_FUNCTIONS = setOf("mtp", "ptp", "mass_storage", "adb", "accessory", "rndis", "ncm", "hid", "midi")

    fun assess(snapshot: UsbConnectionSnapshot): UsbSecurityAssessment {
        val normalized = snapshot.dataFunctions.map { it.lowercase() }.toSet()
        val suspicious = normalized.filter { it in DATA_FUNCTIONS }.sorted()
        val hasHighRisk = snapshot.adbActive || normalized.any { it in HIGH_RISK_FUNCTIONS } || snapshot.usbHostDevicesCount > 0

        return when {
            !snapshot.connected && !snapshot.charging && snapshot.usbHostDevicesCount == 0 -> UsbSecurityAssessment(
                level = UsbRiskLevel.SAFE,
                titleRu = "USB не подключён",
                titleEn = "USB disconnected",
                detailRu = "Кабель не подключён — вектор Juice-Jacking и проводного извлечения неактивен.",
                detailEn = "No USB cable connected — Juice-Jacking and wired extraction vectors are inactive."
            )
            hasHighRisk -> {
                val tags = buildList {
                    if (snapshot.adbActive) add("ADB")
                    addAll(suspicious.map { it.uppercase() })
                    if (snapshot.usbHostDevicesCount > 0) add("USB-HOST(${snapshot.usbHostDevicesCount})")
                }.distinct()
                UsbSecurityAssessment(
                    level = UsbRiskLevel.ALERT,
                    titleRu = "Опасный USB data-канал активен",
                    titleEn = "High-risk USB data channel active",
                    detailRu = "Обнаружены активные интерфейсы: ${tags.joinToString(", ")}. В чужой розетке или на незнакомом ПК немедленно отключите кабель или переключите USB в режим «Только зарядка».",
                    detailEn = "Active interfaces detected: ${tags.joinToString(", ")}. On public chargers or untrusted hosts, unplug immediately or switch USB mode to Charge-Only.",
                    suspiciousFunctions = tags
                )
            }
            suspicious.isNotEmpty() -> UsbSecurityAssessment(
                level = UsbRiskLevel.WARN,
                titleRu = "Включена передача данных по USB",
                titleEn = "USB data transfer enabled",
                detailRu = "Активны профили: ${suspicious.joinToString(", ") { it.uppercase() }}. Для безопасной зарядки переключите USB в режим «Только зарядка».",
                detailEn = "Active profiles: ${suspicious.joinToString(", ") { it.uppercase() }}. Switch to Charge-Only for untrusted power ports.",
                suspiciousFunctions = suspicious.map { it.uppercase() }
            )
            else -> UsbSecurityAssessment(
                level = UsbRiskLevel.SAFE,
                titleRu = "Только зарядка (data-канал закрыт)",
                titleEn = "Charge-only mode (data lines inactive)",
                detailRu = "Питание поступает без активных протоколов передачи данных (MTP/PTP/ADB/HID не обнаружены).",
                detailEn = "Power connected without active data profiles (no MTP/PTP/ADB/HID detected)."
            )
        }
    }
}

// ===================== 2.2 ANTI-TAMPER («ОСТАВИЛ ТЕЛЕФОН НА СТОЛЕ» / EVIL MAID) =====================

enum class TamperTriggerReason {
    MOVED_OR_PICKED_UP,
    ROTATED,
    POWER_DISCONNECTED
}

data class AntiTamperConfig(
    val armDelaySec: Int = DEFAULT_ARM_DELAY_SEC,
    val motionThresholdG: Double = DEFAULT_MOTION_THRESHOLD_G,
    val rotationThresholdRadSec: Double = DEFAULT_ROTATION_THRESHOLD_RAD,
    val alertOnPowerUnplug: Boolean = true,
    val autoLockOnTamper: Boolean = false
) {
    val safeArmDelaySec: Int get() = armDelaySec.coerceIn(MIN_ARM_DELAY_SEC, MAX_ARM_DELAY_SEC)
    val safeMotionThresholdG: Double get() = motionThresholdG.coerceIn(0.08, 1.50)
    val safeRotationThresholdRadSec: Double get() = rotationThresholdRadSec.coerceIn(0.15, 3.0)

    companion object {
        const val MIN_ARM_DELAY_SEC = 5
        const val MAX_ARM_DELAY_SEC = 60
        const val DEFAULT_ARM_DELAY_SEC = 10
        const val DEFAULT_MOTION_THRESHOLD_G = 0.22
        const val DEFAULT_ROTATION_THRESHOLD_RAD = 0.45
        val Defaults = AntiTamperConfig()
    }
}

data class AntiTamperSampleResult(
    val deltaG: Double,
    val rotationRadSec: Double,
    val triggeredReason: TamperTriggerReason?
)

object AntiTamperEvaluator {
    private const val STANDARD_GRAVITY = 9.80665

    fun evaluateSample(
        baselineAx: Double,
        baselineAy: Double,
        baselineAz: Double,
        ax: Double,
        ay: Double,
        az: Double,
        gx: Double,
        gy: Double,
        gz: Double,
        wasChargingWhenArmed: Boolean,
        isChargingNow: Boolean,
        config: AntiTamperConfig
    ): AntiTamperSampleResult {
        val dx = ax - baselineAx
        val dy = ay - baselineAy
        val dz = az - baselineAz
        val deltaG = sqrt(dx * dx + dy * dy + dz * dz) / STANDARD_GRAVITY
        val rot = sqrt(gx * gx + gy * gy + gz * gz)

        val reason = when {
            config.alertOnPowerUnplug && wasChargingWhenArmed && !isChargingNow ->
                TamperTriggerReason.POWER_DISCONNECTED
            deltaG >= config.safeMotionThresholdG ->
                TamperTriggerReason.MOVED_OR_PICKED_UP
            rot >= config.safeRotationThresholdRadSec ->
                TamperTriggerReason.ROTATED
            else -> null
        }
        return AntiTamperSampleResult(
            deltaG = deltaG,
            rotationRadSec = rot,
            triggeredReason = reason
        )
    }

    fun reasonText(reason: TamperTriggerReason, isRussian: Boolean): String = when (reason) {
        TamperTriggerReason.MOVED_OR_PICKED_UP ->
            if (isRussian) "Телефон сдвинули или взяли со стола" else "Device was moved or picked up"
        TamperTriggerReason.ROTATED ->
            if (isRussian) "Зафиксирован поворот/наклон устройства" else "Device rotation or tilt detected"
        TamperTriggerReason.POWER_DISCONNECTED ->
            if (isRussian) "Отключён кабель зарядки во время охраны" else "Charging cable disconnected while armed"
    }
}

// ===================== 2.3 INTERACTIVE µT MAGNETIC RADAR (ROOM CHECK) =====================

enum class MagneticRadarZone {
    COLD,
    WARM,
    HOT,
    SOURCE_NEAR;

    fun label(isRussian: Boolean): String = when (this) {
        COLD -> if (isRussian) "Фон в норме (холодно)" else "Ambient normal (cold)"
        WARM -> if (isRussian) "Слабое отклонение (тепло)" else "Mild anomaly (warm)"
        HOT -> if (isRussian) "Сильное поле (горячо)" else "Strong field (hot)"
        SOURCE_NEAR -> if (isRussian) "Источник рядом!" else "Source very close!"
    }
}

data class MagneticRadarReading(
    val currentMicroTesla: Double,
    val baselineMicroTesla: Double,
    val deltaMicroTesla: Double,
    val normalizedHeat: Float,
    val zone: MagneticRadarZone,
    val suggestedPulseIntervalMs: Long?
)

object MagneticRadarAnalyzer {
    const val DEFAULT_AMBIENT_UT = 48.0
    private const val WARM_DELTA_UT = 12.0
    private const val HOT_DELTA_UT = 28.0
    private const val SOURCE_NEAR_DELTA_UT = 58.0
    private const val FULL_SCALE_DELTA_UT = 90.0

    fun evaluate(currentMicroTesla: Double, baselineMicroTesla: Double = DEFAULT_AMBIENT_UT): MagneticRadarReading {
        val safeCur = currentMicroTesla.coerceAtLeast(0.0)
        val safeBase = baselineMicroTesla.coerceAtLeast(1.0)
        val delta = abs(safeCur - safeBase)
        val heat = (delta / FULL_SCALE_DELTA_UT).toFloat().coerceIn(0f, 1f)
        val zone = when {
            delta >= SOURCE_NEAR_DELTA_UT -> MagneticRadarZone.SOURCE_NEAR
            delta >= HOT_DELTA_UT -> MagneticRadarZone.HOT
            delta >= WARM_DELTA_UT -> MagneticRadarZone.WARM
            else -> MagneticRadarZone.COLD
        }
        val pulseMs = when (zone) {
            MagneticRadarZone.COLD -> null
            MagneticRadarZone.WARM -> 900L
            MagneticRadarZone.HOT -> 420L
            MagneticRadarZone.SOURCE_NEAR -> 180L
        }
        return MagneticRadarReading(
            currentMicroTesla = safeCur,
            baselineMicroTesla = safeBase,
            deltaMicroTesla = delta,
            normalizedHeat = heat,
            zone = zone,
            suggestedPulseIntervalMs = pulseMs
        )
    }
}
