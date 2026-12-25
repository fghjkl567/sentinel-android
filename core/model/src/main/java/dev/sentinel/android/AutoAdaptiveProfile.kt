package dev.sentinel.android

import kotlin.math.roundToInt

/**
 * Configuration for the local Auto-Adaptive Environment Profile ("Авто-профиль"),
 * which calibrates acoustic thresholds and selects the best matching environment profile
 * purely from on-device signals (Wi-Fi transport/security, ambient noise dBFS, cell stability,
 * and optional night quiet hours) with zero cloud calls.
 */
enum class AutoProfileApplyMode {
    SUGGEST_ONLY,
    AUTO_APPLY
}

data class AutoProfileConfig(
    val enabled: Boolean = false,
    val applyMode: AutoProfileApplyMode = AutoProfileApplyMode.AUTO_APPLY,
    val autoCalibrateNoiseThreshold: Boolean = true,
    val adaptCellularAndTravelRules: Boolean = true,
    val keepDiscreetUntouched: Boolean = true,
    val respectNightQuietHours: Boolean = true,
    val switchCooldownMinutes: Int = DEFAULT_COOLDOWN_MINUTES,
    val lastAutoSwitchEpochMs: Long = 0L,
    val lastDetectedProfileId: String? = null
) {
    val safeCooldownMinutes: Int get() = switchCooldownMinutes.coerceIn(MIN_COOLDOWN_MINUTES, MAX_COOLDOWN_MINUTES)
    val safeCooldownMs: Long get() = safeCooldownMinutes * 60_000L

    companion object {
        const val MIN_COOLDOWN_MINUTES = 2
        const val MAX_COOLDOWN_MINUTES = 60
        const val DEFAULT_COOLDOWN_MINUTES = 10
        val Defaults = AutoProfileConfig()
    }
}

data class EnvironmentContextSnapshot(
    val onWifi: Boolean = false,
    val openOrUnsecuredWifi: Boolean = false,
    val onCellularData: Boolean = false,
    val ambientDbfs: Double? = null,
    val recentCellChanges: Int = 0,
    val hourOfDay24: Int = 12
)

data class AutoProfileRecommendation(
    val baseProfile: AppEnvironmentProfile,
    val calibratedProfile: AppEnvironmentProfile,
    val calibratedThresholdDbfs: Double,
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

        val chosen = when {
            // Public/unsecured Wi-Fi or frequent cell handovers -> Travel / high vigilance
            context.openOrUnsecuredWifi || context.recentCellChanges >= 3 ->
                AppEnvironmentProfileCatalog.TRAVEL
            // No Wi-Fi (outdoors / mobile) -> Outdoors (or Travel if moving)
            !context.onWifi ->
                AppEnvironmentProfileCatalog.OUTDOOR
            // On secured Wi-Fi + loud/moderate speech ambient during daytime -> Office / Meeting
            context.onWifi && !isNight && ambient != null && ambient in -46.0..-28.0 ->
                AppEnvironmentProfileCatalog.OFFICE
            // Secured Wi-Fi + quiet night or quiet room -> Indoors / Home (or Stealth at night)
            context.onWifi && isNight ->
                AppEnvironmentProfileCatalog.STEALTH
            else ->
                AppEnvironmentProfileCatalog.INDOOR
        }

        val calibratedThreshold = if (config.autoCalibrateNoiseThreshold && ambient != null) {
            // Adaptive noise floor + 12 dB margin, clamped safely into [-45..-12] dBFS
            (ambient + 12.0).coerceIn(-45.0, -12.0).roundToInt().toDouble()
        } else {
            chosen.peakTriggerThresholdDbfs
        }

        val effectiveProfile = chosen.copy(
            peakTriggerThresholdDbfs = calibratedThreshold,
            discreetModeEnabled = if (config.keepDiscreetUntouched) currentDiscreet.enabled else chosen.discreetModeEnabled,
            discreetPreset = if (config.keepDiscreetUntouched) currentDiscreet.notificationPreset else chosen.discreetPreset,
            autoVerifyEachCell = if (config.adaptCellularAndTravelRules) chosen.autoVerifyEachCell else true,
            verifyNeighborCells = if (config.adaptCellularAndTravelRules) chosen.verifyNeighborCells else true
        )

        val reasonsRu = ArrayList<String>(4)
        val reasonsEn = ArrayList<String>(4)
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

        val inCooldown = nowEpochMs > 0L &&
            config.lastAutoSwitchEpochMs > 0L &&
            config.lastDetectedProfileId == chosen.id &&
            (nowEpochMs - config.lastAutoSwitchEpochMs) < config.safeCooldownMs

        return AutoProfileRecommendation(
            baseProfile = chosen,
            calibratedProfile = effectiveProfile,
            calibratedThresholdDbfs = calibratedThreshold,
            reasonRu = "${chosen.nameRu}: ${reasonsRu.joinToString(" · ")}",
            reasonEn = "${chosen.nameEn}: ${reasonsEn.joinToString(" · ")}",
            cooldownActive = inCooldown
        )
    }
}
