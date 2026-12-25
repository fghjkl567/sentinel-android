package dev.sentinel.android

import kotlin.math.roundToInt

/**
 * Configuration for the local Auto-Adaptive Environment Profile ("Авто-профиль"),
 * which calibrates acoustic thresholds, adapts all defensive triggers (ultrasonic, peak,
 * dog-bark, cellular/USB), and selects the best matching environment profile purely from
 * on-device signals with zero cloud calls.
 */
enum class AutoProfileApplyMode {
    SUGGEST_ONLY,
    AUTO_APPLY
}

enum class AutoTriggerDefenseLevel {
    SILENT_NOTIFY,
    BALANCED_MASKING,
    MAX_SHIELD;

    fun label(isRussian: Boolean): String = when (this) {
        SILENT_NOTIFY -> if (isRussian) "Тихий (только уведомления)" else "Quiet (notify only)"
        BALANCED_MASKING -> if (isRussian) "Сбалансированный (маскировка + УЗ на улице)" else "Balanced (masking + outdoor HF)"
        MAX_SHIELD -> if (isRussian) "Максимальный щит (полная автозащита)" else "Max Shield (full auto-defense)"
    }

    fun shortLabel(isRussian: Boolean): String = when (this) {
        SILENT_NOTIFY -> if (isRussian) "Тихо" else "Quiet"
        BALANCED_MASKING -> if (isRussian) "Баланс" else "Balanced"
        MAX_SHIELD -> if (isRussian) "Макс" else "Max"
    }

    fun next(): AutoTriggerDefenseLevel = when (this) {
        SILENT_NOTIFY -> BALANCED_MASKING
        BALANCED_MASKING -> MAX_SHIELD
        MAX_SHIELD -> SILENT_NOTIFY
    }
}

enum class OverviewHeaderStyle(val prefValue: String) {
    TACTICAL_BAR("tactical_bar"),
    MINIMAL("minimal"),
    COMPACT_ROW("compact_row");

    fun label(isRussian: Boolean): String = when (this) {
        TACTICAL_BAR -> if (isRussian) "Тактический бар (Авто + Щит + Шум)" else "Tactical bar (Auto + Shield + Noise)"
        MINIMAL -> if (isRussian) "Минимализм (1 ряд: Авто + Калибр.)" else "Minimal (1 row: Auto + Adapt)"
        COMPACT_ROW -> if (isRussian) "Компактный ряд (Авто + Вид + Калибр.)" else "Compact row (Auto + View + Adapt)"
    }

    companion object {
        fun fromPref(value: String?): OverviewHeaderStyle =
            entries.firstOrNull { it.prefValue == value } ?: TACTICAL_BAR
    }
}

data class AutoProfileConfig(
    val enabled: Boolean = false,
    val applyMode: AutoProfileApplyMode = AutoProfileApplyMode.AUTO_APPLY,
    val autoCalibrateNoiseThreshold: Boolean = true,
    /** 0 = manual only; 1..60 minutes = periodic ambient environment floor recalibration. */
    val ambientRecalibrateIntervalMinutes: Int = DEFAULT_AMBIENT_RECALIBRATE_MINUTES,
    val autoAdaptTriggers: Boolean = true,
    val defenseLevel: AutoTriggerDefenseLevel = AutoTriggerDefenseLevel.BALANCED_MASKING,
    val adaptCellularAndTravelRules: Boolean = true,
    val keepDiscreetUntouched: Boolean = true,
    val respectNightQuietHours: Boolean = true,
    val switchCooldownMinutes: Int = DEFAULT_COOLDOWN_MINUTES,
    val lastAutoSwitchEpochMs: Long = 0L,
    val lastDetectedProfileId: String? = null,
    val lastAmbientDbfs: Double? = null,
    val lastCalibratedThresholdDbfs: Double? = null,
    val lastAmbientCalibrationEpochMs: Long = 0L
) {
    val safeCooldownMinutes: Int get() = switchCooldownMinutes.coerceIn(MIN_COOLDOWN_MINUTES, MAX_COOLDOWN_MINUTES)
    val safeCooldownMs: Long get() = safeCooldownMinutes * 60_000L
    val safeAmbientRecalibrateMinutes: Int
        get() = if (ambientRecalibrateIntervalMinutes <= 0) 0 else ambientRecalibrateIntervalMinutes.coerceIn(MIN_AMBIENT_RECALIBRATE_MINUTES, MAX_AMBIENT_RECALIBRATE_MINUTES)
    val safeAmbientRecalibrateIntervalMs: Long get() = safeAmbientRecalibrateMinutes * 60_000L

    companion object {
        const val MIN_COOLDOWN_MINUTES = 2
        const val MAX_COOLDOWN_MINUTES = 60
        const val DEFAULT_COOLDOWN_MINUTES = 10
        const val MIN_AMBIENT_RECALIBRATE_MINUTES = 1
        const val MAX_AMBIENT_RECALIBRATE_MINUTES = 60
        const val DEFAULT_AMBIENT_RECALIBRATE_MINUTES = 5
        const val AMBIENT_DRIFT_RECALIBRATE_DB = 4.0
        val Defaults = AutoProfileConfig()
    }
}

/**
 * Robust pure-Kotlin estimator of the ambient room noise floor from recent calm
 * spectrum history frames (40th percentile rejects transient door slams / coughs).
 */
object AmbientNoiseEstimator {
    fun estimateFloorDbfs(recentCalmSamples: List<Double>, fallbackDbfs: Double?): Double? {
        val valid = recentCalmSamples
            .asSequence()
            .filter { it.isFinite() && it in -100.0..0.0 }
            .toList()
            .sorted()
        if (valid.isEmpty()) {
            return fallbackDbfs?.takeIf { it.isFinite() && it in -100.0..0.0 }
        }
        val idx = ((valid.size - 1) * 0.40).roundToInt().coerceIn(0, valid.lastIndex)
        return valid[idx]
    }
}

data class EnvironmentContextSnapshot(
    val onWifi: Boolean = false,
    val openOrUnsecuredWifi: Boolean = false,
    val onCellularData: Boolean = false,
    val ambientDbfs: Double? = null,
    val recentCellChanges: Int = 0,
    val hourOfDay24: Int = 12,
    val liveUltrasonicDetected: Boolean = false,
    val cellAnomalyActive: Boolean = false,
    val nearbyMicDevicesCount: Int = 0
)

/**
 * Full coordinated trigger & sensor hardening plan generated locally by Auto-Profile.
 * Never selects screen-hijacking actions (e.g. OPEN_AIRPLANE_MODE) automatically.
 */
data class AutoTriggerPlan(
    val ultrasonicEnabled: Boolean,
    val ultrasonicCooldownSec: Int,
    val ultrasonicAction: SurveillanceReactionAction,
    val ultrasonicDurationSec: Int,
    val ultrasonicVolumePercent: Int,
    val peakEnabled: Boolean,
    val peakThresholdDbfs: Double,
    val peakCooldownSec: Int,
    val peakAction: SurveillanceReactionAction,
    val peakDurationSec: Int,
    val peakVolumePercent: Int,
    val barkEnabled: Boolean,
    val barkThresholdDbfs: Double,
    val barkMinBursts: Int,
    val barkCooldownSec: Int,
    val barkResponseMode: TriggerResponseMode,
    val barkHighFreqHz: Int,
    val barkDurationMs: Int,
    val barkVolumePercent: Int,
    val cameraAlertsNotify: Boolean,
    val cellAlertsNotify: Boolean,
    val usbMonitorEnabled: Boolean,
    val usbAlertOnDataChannel: Boolean,
    val summaryRu: String,
    val summaryEn: String
) {
    fun applyToMonitor(current: BackgroundMonitorConfig): BackgroundMonitorConfig {
        val nextUsReaction = current.ultrasonicTrigger.reaction.copy(
            action = ultrasonicAction,
            maxVolumePercent = ultrasonicVolumePercent
        ).withDurationTiming(FlexibleTimingSpec.fromSeconds(ultrasonicDurationSec))

        val nextUs = current.ultrasonicTrigger.copy(
            enabled = ultrasonicEnabled,
            notifyOnTrigger = true,
            reaction = nextUsReaction
        ).withCooldownTiming(FlexibleTimingSpec.fromSeconds(ultrasonicCooldownSec))

        val nextPeakReaction = current.spectrumPeakTrigger.reaction.copy(
            action = peakAction,
            maxVolumePercent = peakVolumePercent
        ).withDurationTiming(FlexibleTimingSpec.fromSeconds(peakDurationSec))

        val nextPeak = current.spectrumPeakTrigger.copy(
            enabled = peakEnabled,
            notifyOnTrigger = true,
            thresholdDbfs = peakThresholdDbfs,
            reaction = nextPeakReaction
        ).withCooldownTiming(FlexibleTimingSpec.fromSeconds(peakCooldownSec))

        return current.copy(
            backgroundMonitoringEnabled = true,
            notificationsEnabled = true,
            cameraAlertsNotify = cameraAlertsNotify,
            cellAlertsNotify = cellAlertsNotify,
            monitorBarkTrigger = barkEnabled,
            ultrasonicTrigger = nextUs,
            spectrumPeakTrigger = nextPeak
        )
    }

    fun applyToTrigger(current: AcousticTriggerConfig): AcousticTriggerConfig = current.copy(
        thresholdDbfs = barkThresholdDbfs,
        minBurstsInWindow = barkMinBursts,
        notifyOnTrigger = true,
        responseMode = barkResponseMode,
        highFreqHz = barkHighFreqHz,
        responseDurationMs = barkDurationMs,
        maxVolumePercent = barkVolumePercent
    ).withCooldownTiming(FlexibleTimingSpec.fromSeconds(barkCooldownSec))
        .withDurationTiming(FlexibleTimingSpec.fromSeconds((barkDurationMs / 1_000).coerceAtLeast(1)))

    fun applyToUsb(current: UsbSecurityConfig): UsbSecurityConfig = current.copy(
        monitorEnabled = usbMonitorEnabled,
        alertOnDataChannel = usbAlertOnDataChannel
    )
}

data class AutoProfileRecommendation(
    val baseProfile: AppEnvironmentProfile,
    val calibratedProfile: AppEnvironmentProfile,
    val calibratedThresholdDbfs: Double,
    val observedAmbientDbfs: Double?,
    val triggerPlan: AutoTriggerPlan,
    val reasonRu: String,
    val reasonEn: String,
    val cooldownActive: Boolean = false
)

object AutoAdaptiveProfileEngine {
    fun evaluate(
        context: EnvironmentContextSnapshot,
        config: AutoProfileConfig,
        currentDiscreet: DiscreetModeConfig = DiscreetModeConfig.Defaults,
        nowEpochMs: Long = 0L
    ): AutoProfileRecommendation {
        val isNight = config.respectNightQuietHours && (context.hourOfDay24 >= 23 || context.hourOfDay24 < 7)
        val ambient = context.ambientDbfs?.takeIf { it.isFinite() && it in -100.0..0.0 }
        val highThreat = context.liveUltrasonicDetected || context.cellAnomalyActive || context.openOrUnsecuredWifi

        val chosen = when {
            // Public/unsecured Wi-Fi, frequent cell handovers, or active cellular anomaly -> Travel / high vigilance
            context.openOrUnsecuredWifi || context.recentCellChanges >= 3 || context.cellAnomalyActive ->
                AppEnvironmentProfileCatalog.TRAVEL
            // No Wi-Fi (outdoors / mobile) -> Outdoors
            !context.onWifi ->
                AppEnvironmentProfileCatalog.OUTDOOR
            // On secured Wi-Fi + nearby mic devices or moderate speech ambient during daytime -> Office / Meeting
            context.onWifi && !isNight && (context.nearbyMicDevicesCount >= 2 || (ambient != null && ambient in -46.0..-28.0)) ->
                AppEnvironmentProfileCatalog.OFFICE
            // Secured Wi-Fi + quiet night (unless live ultrasonic attack active) -> Stealth
            context.onWifi && isNight && !context.liveUltrasonicDetected ->
                AppEnvironmentProfileCatalog.STEALTH
            else ->
                AppEnvironmentProfileCatalog.INDOOR
        }

        val noiseMarginDb = when (config.defenseLevel) {
            AutoTriggerDefenseLevel.MAX_SHIELD -> 10.0
            AutoTriggerDefenseLevel.BALANCED_MASKING -> 12.0
            AutoTriggerDefenseLevel.SILENT_NOTIFY -> 14.0
        }

        val calibratedThreshold = if (config.autoCalibrateNoiseThreshold && ambient != null) {
            (ambient + noiseMarginDb).coerceIn(-45.0, -12.0).roundToInt().toDouble()
        } else {
            chosen.peakTriggerThresholdDbfs
        }

        val strictBlacklist = config.defenseLevel == AutoTriggerDefenseLevel.MAX_SHIELD ||
            highThreat ||
            chosen.id in setOf(
                AppEnvironmentProfileCatalog.TRAVEL.id,
                AppEnvironmentProfileCatalog.OFFICE.id,
                AppEnvironmentProfileCatalog.STEALTH.id
            )

        val triggerPlan = buildTriggerPlan(
            chosen = chosen,
            context = context,
            config = config,
            ambient = ambient,
            calibratedThreshold = calibratedThreshold,
            highThreat = highThreat
        )

        val effectiveProfile = chosen.copy(
            backgroundMonitoringEnabled = true,
            ultrasonicTriggerEnabled = triggerPlan.ultrasonicEnabled,
            peakTriggerThresholdDbfs = calibratedThreshold,
            barkTriggerEnabled = triggerPlan.barkEnabled,
            discreetModeEnabled = if (config.keepDiscreetUntouched) currentDiscreet.enabled else chosen.discreetModeEnabled,
            discreetPreset = if (config.keepDiscreetUntouched) currentDiscreet.notificationPreset else chosen.discreetPreset,
            autoVerifyEachCell = if (config.adaptCellularAndTravelRules) true else chosen.autoVerifyEachCell,
            verifyNeighborCells = if (config.adaptCellularAndTravelRules) true else chosen.verifyNeighborCells,
            autoBlacklistEnabled = true,
            blacklistMinMisses = if (strictBlacklist) 1 else chosen.blacklistMinMisses
        )

        val reasonsRu = ArrayList<String>(6)
        val reasonsEn = ArrayList<String>(6)
        when {
            context.openOrUnsecuredWifi -> {
                reasonsRu += "открытый Wi-Fi"
                reasonsEn += "open Wi-Fi"
            }
            context.onWifi -> {
                reasonsRu += "защищённый Wi-Fi"
                reasonsEn += "secured Wi-Fi"
            }
            else -> {
                reasonsRu += "вне Wi-Fi (улица/мобильная)"
                reasonsEn += "off Wi-Fi (outdoors/mobile)"
            }
        }
        if (context.cellAnomalyActive) {
            reasonsRu += "аномалия БС"
            reasonsEn += "cell anomaly"
        }
        if (context.liveUltrasonicDetected) {
            reasonsRu += "активен ВЧ/УЗ-пик"
            reasonsEn += "live HF/US peak"
        }
        if (context.recentCellChanges >= 3) {
            reasonsRu += "частая смена БС (${context.recentCellChanges})"
            reasonsEn += "frequent cell handovers (${context.recentCellChanges})"
        }
        if (ambient != null) {
            reasonsRu += "фон ${ambient.roundToInt()} dBFS → порог ${calibratedThreshold.roundToInt()} dBFS"
            reasonsEn += "floor ${ambient.roundToInt()} dBFS → threshold ${calibratedThreshold.roundToInt()} dBFS"
        }
        if (isNight) {
            reasonsRu += "ночное время"
            reasonsEn += "night quiet hours"
        }
        if (config.autoAdaptTriggers) {
            reasonsRu += triggerPlan.summaryRu
            reasonsEn += triggerPlan.summaryEn
        }

        val ambientDriftExceeded = config.autoCalibrateNoiseThreshold &&
            ambient != null &&
            config.lastAmbientDbfs != null &&
            kotlin.math.abs(ambient - config.lastAmbientDbfs) >= AutoProfileConfig.AMBIENT_DRIFT_RECALIBRATE_DB
        val periodicAmbientDue = config.autoCalibrateNoiseThreshold &&
            ambient != null &&
            nowEpochMs > 0L &&
            config.safeAmbientRecalibrateIntervalMs > 0L &&
            config.lastAmbientCalibrationEpochMs > 0L &&
            (nowEpochMs - config.lastAmbientCalibrationEpochMs) >= config.safeAmbientRecalibrateIntervalMs

        val inCooldown = nowEpochMs > 0L &&
            config.lastAutoSwitchEpochMs > 0L &&
            config.lastDetectedProfileId == chosen.id &&
            !highThreat &&
            !(ambientDriftExceeded && periodicAmbientDue) &&
            (nowEpochMs - config.lastAutoSwitchEpochMs) < config.safeCooldownMs

        return AutoProfileRecommendation(
            baseProfile = chosen,
            calibratedProfile = effectiveProfile,
            calibratedThresholdDbfs = calibratedThreshold,
            observedAmbientDbfs = ambient,
            triggerPlan = triggerPlan,
            reasonRu = "${chosen.nameRu}: ${reasonsRu.joinToString(" · ")}",
            reasonEn = "${chosen.nameEn}: ${reasonsEn.joinToString(" · ")}",
            cooldownActive = inCooldown
        )
    }

    private fun buildTriggerPlan(
        chosen: AppEnvironmentProfile,
        context: EnvironmentContextSnapshot,
        config: AutoProfileConfig,
        ambient: Double?,
        calibratedThreshold: Double,
        highThreat: Boolean
    ): AutoTriggerPlan {
        val level = config.defenseLevel
        val isOutdoor = chosen.id == AppEnvironmentProfileCatalog.OUTDOOR.id
        val isOffice = chosen.id == AppEnvironmentProfileCatalog.OFFICE.id
        val isTravel = chosen.id == AppEnvironmentProfileCatalog.TRAVEL.id
        val isStealth = chosen.id == AppEnvironmentProfileCatalog.STEALTH.id

        // 1. Ultrasonic / HF Surveillance trigger (never hijacks screen into Airplane Settings)
        val usCooldown = when {
            highThreat || level == AutoTriggerDefenseLevel.MAX_SHIELD -> 5
            isOffice || isStealth -> 15
            else -> 10
        }
        val (usAction, usDurationSec, usVolume) = when (level) {
            AutoTriggerDefenseLevel.SILENT_NOTIFY ->
                Triple(SurveillanceReactionAction.NOTIFY_ONLY, 30, 50)
            AutoTriggerDefenseLevel.BALANCED_MASKING -> when {
                isStealth && !context.liveUltrasonicDetected ->
                    Triple(SurveillanceReactionAction.NOTIFY_ONLY, 20, 35)
                isStealth ->
                    Triple(SurveillanceReactionAction.MASKING_PINK_NOISE, 20, 35)
                isOffice || chosen.id == AppEnvironmentProfileCatalog.INDOOR.id ->
                    Triple(SurveillanceReactionAction.MASKING_SPEECH_NOISE, 30, 55)
                else ->
                    Triple(SurveillanceReactionAction.MASKING_PINK_NOISE, 30, 65)
            }
            AutoTriggerDefenseLevel.MAX_SHIELD -> when {
                isStealth ->
                    Triple(SurveillanceReactionAction.MASKING_PINK_NOISE, 30, 35)
                isOffice || chosen.id == AppEnvironmentProfileCatalog.INDOOR.id ->
                    Triple(SurveillanceReactionAction.MASKING_SPEECH_NOISE, 60, 65)
                else ->
                    Triple(SurveillanceReactionAction.MASKING_PINK_NOISE, 60, 75)
            }
        }

        // 2. Broadband Spectrum Peak trigger
        val peakCooldown = if (highThreat || level == AutoTriggerDefenseLevel.MAX_SHIELD) 8 else 15
        val peakAction = if (level == AutoTriggerDefenseLevel.MAX_SHIELD && (isOffice || isTravel || highThreat)) {
            SurveillanceReactionAction.MASKING_SPEECH_NOISE
        } else {
            SurveillanceReactionAction.NOTIFY_ONLY
        }
        val peakDurationSec = if (peakAction == SurveillanceReactionAction.NOTIFY_ONLY) 20 else 30
        val peakVolume = if (isStealth) 35 else 60

        // 3. Dog-bark / impulsive burst trigger (auto-ON outdoors, auto-OFF indoors/night)
        val barkEnabled = isOutdoor || (isTravel && !context.onWifi)
        val barkThreshold = if (ambient != null) {
            (ambient + 14.0).coerceIn(-32.0, -10.0).roundToInt().toDouble()
        } else {
            -16.0
        }
        val barkMinBursts = if (level == AutoTriggerDefenseLevel.MAX_SHIELD) 2 else 3
        val barkCooldown = if (level == AutoTriggerDefenseLevel.MAX_SHIELD) 8 else 12
        val (barkMode, barkFreqHz, barkDurationMs, barkVol) = when {
            !barkEnabled || level == AutoTriggerDefenseLevel.SILENT_NOTIFY ->
                Quad(TriggerResponseMode.NOTIFY_ONLY, 18_000, 3_000, 55)
            level == AutoTriggerDefenseLevel.BALANCED_MASKING ->
                Quad(TriggerResponseMode.HIGH_FREQ_TONE, 18_000, 3_000, 60)
            else ->
                Quad(TriggerResponseMode.HIGH_FREQ_TONE, 18_500, 5_000, 75)
        }

        val usShortRu = when (usAction) {
            SurveillanceReactionAction.NOTIFY_ONLY -> "уведомл."
            SurveillanceReactionAction.MASKING_SPEECH_NOISE -> "реч. шум ${usDurationSec}с"
            SurveillanceReactionAction.MASKING_PINK_NOISE -> "роз. шум ${usDurationSec}с"
            else -> usAction.label(true)
        }
        val usShortEn = when (usAction) {
            SurveillanceReactionAction.NOTIFY_ONLY -> "notify"
            SurveillanceReactionAction.MASKING_SPEECH_NOISE -> "speech mask ${usDurationSec}s"
            SurveillanceReactionAction.MASKING_PINK_NOISE -> "pink mask ${usDurationSec}s"
            else -> usAction.label(false)
        }
        val barkShortRu = if (barkEnabled) {
            if (barkMode == TriggerResponseMode.HIGH_FREQ_TONE) "Лай: ВЧ ${barkFreqHz / 1000.0} кГц" else "Лай: ВКЛ"
        } else {
            "Лай: ВЫКЛ"
        }
        val barkShortEn = if (barkEnabled) {
            if (barkMode == TriggerResponseMode.HIGH_FREQ_TONE) "Bark: HF ${barkFreqHz / 1000.0} kHz" else "Bark: ON"
        } else {
            "Bark: OFF"
        }

        return AutoTriggerPlan(
            ultrasonicEnabled = true,
            ultrasonicCooldownSec = usCooldown,
            ultrasonicAction = usAction,
            ultrasonicDurationSec = usDurationSec,
            ultrasonicVolumePercent = usVolume,
            peakEnabled = true,
            peakThresholdDbfs = calibratedThreshold,
            peakCooldownSec = peakCooldown,
            peakAction = peakAction,
            peakDurationSec = peakDurationSec,
            peakVolumePercent = peakVolume,
            barkEnabled = barkEnabled,
            barkThresholdDbfs = barkThreshold,
            barkMinBursts = barkMinBursts,
            barkCooldownSec = barkCooldown,
            barkResponseMode = barkMode,
            barkHighFreqHz = barkFreqHz,
            barkDurationMs = barkDurationMs,
            barkVolumePercent = barkVol,
            cameraAlertsNotify = true,
            cellAlertsNotify = true,
            usbMonitorEnabled = true,
            usbAlertOnDataChannel = true,
            summaryRu = "Триггеры → УЗ: $usShortRu · $barkShortRu · USB/БС ВКЛ",
            summaryEn = "Triggers → US: $usShortEn · $barkShortEn · USB/BS ON"
        )
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
