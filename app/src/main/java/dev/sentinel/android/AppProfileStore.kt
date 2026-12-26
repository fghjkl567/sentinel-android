package dev.sentinel.android

import android.content.Context

internal class AppProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun loadActiveProfileId(): String? = prefs.getString(KEY_ACTIVE_ID, null)?.takeIf { it.isNotBlank() }

    fun saveActiveProfileId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_ID, id.orEmpty()).apply()
    }

    fun isQuietShieldOverrideActive(): Boolean = prefs.getBoolean(KEY_QUIET_SHIELD_ACTIVE, false)

    fun saveQuietShieldSnapshot(
        active: Boolean,
        previousUsAction: SurveillanceReactionAction? = null,
        previousPeakAction: SurveillanceReactionAction? = null,
        previousBarkEnabled: Boolean? = null,
        previousDefenseLevel: AutoTriggerDefenseLevel? = null
    ) {
        prefs.edit().apply {
            putBoolean(KEY_QUIET_SHIELD_ACTIVE, active)
            if (previousUsAction != null) putString(KEY_QUIET_PREV_US_ACTION, previousUsAction.name)
            if (previousPeakAction != null) putString(KEY_QUIET_PREV_PEAK_ACTION, previousPeakAction.name)
            if (previousBarkEnabled != null) putBoolean(KEY_QUIET_PREV_BARK_ENABLED, previousBarkEnabled)
            if (previousDefenseLevel != null) putString(KEY_QUIET_PREV_DEFENSE_LEVEL, previousDefenseLevel.name)
        }.apply()
    }

    fun loadQuietShieldPrevUsAction(): SurveillanceReactionAction =
        SurveillanceReactionAction.entries.firstOrNull {
            it.name == prefs.getString(KEY_QUIET_PREV_US_ACTION, null)
        } ?: SurveillanceReactionAction.MASKING_WHITE_NOISE

    fun loadQuietShieldPrevPeakAction(): SurveillanceReactionAction =
        SurveillanceReactionAction.entries.firstOrNull {
            it.name == prefs.getString(KEY_QUIET_PREV_PEAK_ACTION, null)
        } ?: SurveillanceReactionAction.NOTIFY_ONLY

    fun loadQuietShieldPrevBarkEnabled(): Boolean =
        prefs.getBoolean(KEY_QUIET_PREV_BARK_ENABLED, false)

    fun loadQuietShieldPrevDefenseLevel(): AutoTriggerDefenseLevel =
        AutoTriggerDefenseLevel.entries.firstOrNull {
            it.name == prefs.getString(KEY_QUIET_PREV_DEFENSE_LEVEL, null)
        } ?: AutoTriggerDefenseLevel.BALANCED_MASKING

    fun loadAutoConfig(): AutoProfileConfig = AutoProfileConfig(
        enabled = prefs.getBoolean(KEY_AUTO_ENABLED, false),
        applyMode = AutoProfileApplyMode.entries.firstOrNull {
            it.name == prefs.getString(KEY_AUTO_MODE, AutoProfileApplyMode.AUTO_APPLY.name)
        } ?: AutoProfileApplyMode.AUTO_APPLY,
        autoCalibrateNoiseThreshold = prefs.getBoolean(KEY_AUTO_CALIB_NOISE, true),
        ambientRecalibrateIntervalMinutes = prefs.getInt(
            KEY_AUTO_AMBIENT_INTERVAL_MIN,
            AutoProfileConfig.DEFAULT_AMBIENT_RECALIBRATE_MINUTES
        ).coerceIn(0, AutoProfileConfig.MAX_AMBIENT_RECALIBRATE_MINUTES),
        autoAdaptTriggers = prefs.getBoolean(KEY_AUTO_ADAPT_TRIGGERS, true),
        defenseLevel = AutoTriggerDefenseLevel.entries.firstOrNull {
            it.name == prefs.getString(KEY_AUTO_DEFENSE_LEVEL, AutoTriggerDefenseLevel.BALANCED_MASKING.name)
        } ?: AutoTriggerDefenseLevel.BALANCED_MASKING,
        preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.fromPref(
            prefs.getString(KEY_AUTO_US_NOISE, AutoUltrasonicMaskingNoise.WHITE_NOISE.name)
        ),
        barkPolicy = AutoBarkPolicy.fromPref(
            prefs.getString(KEY_AUTO_BARK_POLICY, AutoBarkPolicy.OUTDOOR_ONLY.name)
        ),
        preserveManualReactionTuning = prefs.getBoolean(KEY_AUTO_PRESERVE_MANUAL, false),
        adaptUltrasonicQualification = prefs.getBoolean(KEY_AUTO_ADAPT_US_QUAL, true),
        autoAntiSpamLiftEnabled = prefs.getBoolean(KEY_AUTO_ANTI_SPAM, true),
        zeroTrustWifi = prefs.getBoolean(KEY_AUTO_ZERO_TRUST_WIFI, true),
        adaptCellularAndTravelRules = prefs.getBoolean(KEY_AUTO_ADAPT_CELL, true),
        keepDiscreetUntouched = prefs.getBoolean(KEY_AUTO_KEEP_DISCREET, true),
        respectNightQuietHours = prefs.getBoolean(KEY_AUTO_NIGHT, true),
        nightStartHour = prefs.getInt(KEY_AUTO_NIGHT_START, AutoProfileConfig.DEFAULT_NIGHT_START_HOUR).coerceIn(0, 23),
        nightEndHour = prefs.getInt(KEY_AUTO_NIGHT_END, AutoProfileConfig.DEFAULT_NIGHT_END_HOUR).coerceIn(0, 23),
        nightReactionMode = AutoNightReactionMode.fromPref(
            prefs.getString(KEY_AUTO_NIGHT_MODE, AutoNightReactionMode.NOTIFY_ONLY.name)
        ),
        switchCooldownMinutes = prefs.getInt(KEY_AUTO_COOLDOWN_MIN, AutoProfileConfig.DEFAULT_COOLDOWN_MINUTES)
            .coerceIn(AutoProfileConfig.MIN_COOLDOWN_MINUTES, AutoProfileConfig.MAX_COOLDOWN_MINUTES),
        pausedUntilEpochMs = prefs.getLong(KEY_AUTO_PAUSED_UNTIL, 0L),
        trustedWifiZones = TrustedWifiEntry.deserialize(prefs.getString(KEY_AUTO_TRUSTED_WIFI, null)),
        lastAutoSwitchEpochMs = prefs.getLong(KEY_AUTO_LAST_TS, 0L),
        lastDetectedProfileId = prefs.getString(KEY_AUTO_LAST_ID, null)?.takeIf { it.isNotBlank() },
        lastAmbientDbfs = if (prefs.contains(KEY_AUTO_LAST_AMBIENT)) {
            prefs.getFloat(KEY_AUTO_LAST_AMBIENT, -50f).toDouble()
        } else null,
        lastCalibratedThresholdDbfs = if (prefs.contains(KEY_AUTO_LAST_THRESHOLD)) {
            prefs.getFloat(KEY_AUTO_LAST_THRESHOLD, -25f).toDouble()
        } else null,
        lastBarkFloorDbfs = if (prefs.contains(KEY_AUTO_LAST_BARK_FLOOR)) {
            prefs.getFloat(KEY_AUTO_LAST_BARK_FLOOR, -48f).toDouble()
        } else null,
        lastCalibratedBarkThresholdDbfs = if (prefs.contains(KEY_AUTO_LAST_BARK_THR)) {
            prefs.getFloat(KEY_AUTO_LAST_BARK_THR, -16f).toDouble()
        } else null,
        lastHfFloorDbfs = if (prefs.contains(KEY_AUTO_LAST_HF_FLOOR)) {
            prefs.getFloat(KEY_AUTO_LAST_HF_FLOOR, -88f).toDouble()
        } else null,
        lastCalibratedUsMinPeakDbfs = if (prefs.contains(KEY_AUTO_LAST_US_PEAK)) {
            prefs.getFloat(KEY_AUTO_LAST_US_PEAK, -76f).toDouble()
        } else null,
        lastCalibratedUsMinSnrDb = if (prefs.contains(KEY_AUTO_LAST_US_SNR)) {
            prefs.getFloat(KEY_AUTO_LAST_US_SNR, 14f).toDouble()
        } else null,
        antiSpamPeakLiftDb = prefs.getFloat(KEY_AUTO_ANTI_SPAM_PEAK_LIFT, 0f).toDouble(),
        antiSpamBarkLiftDb = prefs.getFloat(KEY_AUTO_ANTI_SPAM_BARK_LIFT, 0f).toDouble(),
        lastAmbientCalibrationEpochMs = prefs.getLong(KEY_AUTO_LAST_AMBIENT_TS, 0L)
    )

    fun saveAutoConfig(config: AutoProfileConfig) {
        prefs.edit()
            .putBoolean(KEY_AUTO_ENABLED, config.enabled)
            .putString(KEY_AUTO_MODE, config.applyMode.name)
            .putBoolean(KEY_AUTO_CALIB_NOISE, config.autoCalibrateNoiseThreshold)
            .putInt(KEY_AUTO_AMBIENT_INTERVAL_MIN, config.safeAmbientRecalibrateMinutes)
            .putBoolean(KEY_AUTO_ADAPT_TRIGGERS, config.autoAdaptTriggers)
            .putString(KEY_AUTO_DEFENSE_LEVEL, config.defenseLevel.name)
            .putString(KEY_AUTO_US_NOISE, config.preferredUltrasonicNoise.name)
            .putString(KEY_AUTO_BARK_POLICY, config.barkPolicy.name)
            .putBoolean(KEY_AUTO_PRESERVE_MANUAL, config.preserveManualReactionTuning)
            .putBoolean(KEY_AUTO_ADAPT_US_QUAL, config.adaptUltrasonicQualification)
            .putBoolean(KEY_AUTO_ANTI_SPAM, config.autoAntiSpamLiftEnabled)
            .putBoolean(KEY_AUTO_ZERO_TRUST_WIFI, config.zeroTrustWifi)
            .putBoolean(KEY_AUTO_ADAPT_CELL, config.adaptCellularAndTravelRules)
            .putBoolean(KEY_AUTO_KEEP_DISCREET, config.keepDiscreetUntouched)
            .putBoolean(KEY_AUTO_NIGHT, config.respectNightQuietHours)
            .putInt(KEY_AUTO_NIGHT_START, config.safeNightStartHour)
            .putInt(KEY_AUTO_NIGHT_END, config.safeNightEndHour)
            .putString(KEY_AUTO_NIGHT_MODE, config.nightReactionMode.name)
            .putInt(KEY_AUTO_COOLDOWN_MIN, config.safeCooldownMinutes)
            .putLong(KEY_AUTO_PAUSED_UNTIL, config.pausedUntilEpochMs)
            .putString(KEY_AUTO_TRUSTED_WIFI, TrustedWifiEntry.serialize(config.trustedWifiZones))
            .putLong(KEY_AUTO_LAST_TS, config.lastAutoSwitchEpochMs)
            .putString(KEY_AUTO_LAST_ID, config.lastDetectedProfileId.orEmpty())
            .putLong(KEY_AUTO_LAST_AMBIENT_TS, config.lastAmbientCalibrationEpochMs)
            .apply {
                val ambient = config.lastAmbientDbfs
                if (ambient != null) putFloat(KEY_AUTO_LAST_AMBIENT, ambient.toFloat())
                else remove(KEY_AUTO_LAST_AMBIENT)
                val threshold = config.lastCalibratedThresholdDbfs
                if (threshold != null) putFloat(KEY_AUTO_LAST_THRESHOLD, threshold.toFloat())
                else remove(KEY_AUTO_LAST_THRESHOLD)
                val barkFloor = config.lastBarkFloorDbfs
                if (barkFloor != null) putFloat(KEY_AUTO_LAST_BARK_FLOOR, barkFloor.toFloat())
                else remove(KEY_AUTO_LAST_BARK_FLOOR)
                val barkThr = config.lastCalibratedBarkThresholdDbfs
                if (barkThr != null) putFloat(KEY_AUTO_LAST_BARK_THR, barkThr.toFloat())
                else remove(KEY_AUTO_LAST_BARK_THR)
                val hfFloor = config.lastHfFloorDbfs
                if (hfFloor != null) putFloat(KEY_AUTO_LAST_HF_FLOOR, hfFloor.toFloat())
                else remove(KEY_AUTO_LAST_HF_FLOOR)
                val usPeak = config.lastCalibratedUsMinPeakDbfs
                if (usPeak != null) putFloat(KEY_AUTO_LAST_US_PEAK, usPeak.toFloat())
                else remove(KEY_AUTO_LAST_US_PEAK)
                val usSnr = config.lastCalibratedUsMinSnrDb
                if (usSnr != null) putFloat(KEY_AUTO_LAST_US_SNR, usSnr.toFloat())
                else remove(KEY_AUTO_LAST_US_SNR)
                putFloat(KEY_AUTO_ANTI_SPAM_PEAK_LIFT, config.antiSpamPeakLiftDb.toFloat())
                putFloat(KEY_AUTO_ANTI_SPAM_BARK_LIFT, config.antiSpamBarkLiftDb.toFloat())
            }
            .apply()
    }

    fun loadCustomProfiles(): List<AppEnvironmentProfile> =
        AppEnvironmentProfileCatalog.deserializeCustom(prefs.getString(KEY_CUSTOM_PROFILES, null))

    fun saveCustomProfile(profile: AppEnvironmentProfile): List<AppEnvironmentProfile> {
        val current = loadCustomProfiles().filterNot { it.id == profile.id } + profile
        val trimmed = current.takeLast(MAX_CUSTOM_PROFILES)
        prefs.edit()
            .putString(KEY_CUSTOM_PROFILES, AppEnvironmentProfileCatalog.serializeCustom(trimmed))
            .putString(KEY_ACTIVE_ID, profile.id)
            .apply()
        return trimmed
    }

    fun replaceAllCustomProfiles(profiles: List<AppEnvironmentProfile>): List<AppEnvironmentProfile> {
        val trimmed = profiles.filterNot { it.builtIn }.takeLast(MAX_CUSTOM_PROFILES)
        prefs.edit()
            .putString(KEY_CUSTOM_PROFILES, AppEnvironmentProfileCatalog.serializeCustom(trimmed))
            .apply()
        return trimmed
    }

    fun deleteCustomProfile(id: String): List<AppEnvironmentProfile> {
        val updated = loadCustomProfiles().filterNot { it.id == id }
        val active = if (loadActiveProfileId() == id) null else loadActiveProfileId()
        prefs.edit()
            .putString(KEY_CUSTOM_PROFILES, AppEnvironmentProfileCatalog.serializeCustom(updated))
            .putString(KEY_ACTIVE_ID, active.orEmpty())
            .apply()
        return updated
    }

    fun resetDefaults() {
        prefs.edit()
            .remove(KEY_ACTIVE_ID)
            .remove(KEY_QUIET_SHIELD_ACTIVE)
            .remove(KEY_QUIET_PREV_US_ACTION)
            .remove(KEY_QUIET_PREV_PEAK_ACTION)
            .remove(KEY_QUIET_PREV_BARK_ENABLED)
            .remove(KEY_QUIET_PREV_DEFENSE_LEVEL)
            .remove(KEY_AUTO_ENABLED)
            .remove(KEY_AUTO_MODE)
            .remove(KEY_AUTO_CALIB_NOISE)
            .remove(KEY_AUTO_AMBIENT_INTERVAL_MIN)
            .remove(KEY_AUTO_ADAPT_TRIGGERS)
            .remove(KEY_AUTO_DEFENSE_LEVEL)
            .remove(KEY_AUTO_US_NOISE)
            .remove(KEY_AUTO_BARK_POLICY)
            .remove(KEY_AUTO_PRESERVE_MANUAL)
            .remove(KEY_AUTO_ADAPT_US_QUAL)
            .remove(KEY_AUTO_ANTI_SPAM)
            .remove(KEY_AUTO_ZERO_TRUST_WIFI)
            .remove(KEY_AUTO_ADAPT_CELL)
            .remove(KEY_AUTO_KEEP_DISCREET)
            .remove(KEY_AUTO_NIGHT)
            .remove(KEY_AUTO_NIGHT_START)
            .remove(KEY_AUTO_NIGHT_END)
            .remove(KEY_AUTO_NIGHT_MODE)
            .remove(KEY_AUTO_COOLDOWN_MIN)
            .remove(KEY_AUTO_PAUSED_UNTIL)
            .remove(KEY_AUTO_TRUSTED_WIFI)
            .remove(KEY_AUTO_LAST_TS)
            .remove(KEY_AUTO_LAST_ID)
            .remove(KEY_AUTO_LAST_AMBIENT)
            .remove(KEY_AUTO_LAST_THRESHOLD)
            .remove(KEY_AUTO_LAST_BARK_FLOOR)
            .remove(KEY_AUTO_LAST_BARK_THR)
            .remove(KEY_AUTO_LAST_HF_FLOOR)
            .remove(KEY_AUTO_LAST_US_PEAK)
            .remove(KEY_AUTO_LAST_US_SNR)
            .remove(KEY_AUTO_ANTI_SPAM_PEAK_LIFT)
            .remove(KEY_AUTO_ANTI_SPAM_BARK_LIFT)
            .remove(KEY_AUTO_LAST_AMBIENT_TS)
            .apply()
    }

    companion object {
        private const val FILE = "sentinel_app_profiles"
        private const val KEY_ACTIVE_ID = "active_profile_id"
        private const val KEY_CUSTOM_PROFILES = "custom_profiles_v1"
        private const val KEY_QUIET_SHIELD_ACTIVE = "quiet_shield_override_active"
        private const val KEY_QUIET_PREV_US_ACTION = "quiet_shield_prev_us_action"
        private const val KEY_QUIET_PREV_PEAK_ACTION = "quiet_shield_prev_peak_action"
        private const val KEY_QUIET_PREV_BARK_ENABLED = "quiet_shield_prev_bark_enabled"
        private const val KEY_QUIET_PREV_DEFENSE_LEVEL = "quiet_shield_prev_defense_level"
        private const val KEY_AUTO_ENABLED = "auto_profile_enabled"
        private const val KEY_AUTO_MODE = "auto_profile_mode"
        private const val KEY_AUTO_CALIB_NOISE = "auto_profile_calib_noise"
        private const val KEY_AUTO_AMBIENT_INTERVAL_MIN = "auto_profile_ambient_interval_min"
        private const val KEY_AUTO_ADAPT_TRIGGERS = "auto_profile_adapt_triggers"
        private const val KEY_AUTO_DEFENSE_LEVEL = "auto_profile_defense_level"
        private const val KEY_AUTO_US_NOISE = "auto_profile_us_noise"
        private const val KEY_AUTO_BARK_POLICY = "auto_profile_bark_policy"
        private const val KEY_AUTO_PRESERVE_MANUAL = "auto_profile_preserve_manual"
        private const val KEY_AUTO_ADAPT_US_QUAL = "auto_profile_adapt_us_qual"
        private const val KEY_AUTO_ANTI_SPAM = "auto_profile_anti_spam_lift"
        private const val KEY_AUTO_ZERO_TRUST_WIFI = "auto_profile_zero_trust_wifi"
        private const val KEY_AUTO_ADAPT_CELL = "auto_profile_adapt_cell"
        private const val KEY_AUTO_KEEP_DISCREET = "auto_profile_keep_discreet"
        private const val KEY_AUTO_NIGHT = "auto_profile_night"
        private const val KEY_AUTO_NIGHT_START = "auto_profile_night_start"
        private const val KEY_AUTO_NIGHT_END = "auto_profile_night_end"
        private const val KEY_AUTO_NIGHT_MODE = "auto_profile_night_mode"
        private const val KEY_AUTO_COOLDOWN_MIN = "auto_profile_cooldown_min"
        private const val KEY_AUTO_PAUSED_UNTIL = "auto_profile_paused_until"
        private const val KEY_AUTO_TRUSTED_WIFI = "auto_profile_trusted_wifi_v1"
        private const val KEY_AUTO_LAST_TS = "auto_profile_last_ts"
        private const val KEY_AUTO_LAST_ID = "auto_profile_last_id"
        private const val KEY_AUTO_LAST_AMBIENT = "auto_profile_last_ambient_dbfs"
        private const val KEY_AUTO_LAST_THRESHOLD = "auto_profile_last_threshold_dbfs"
        private const val KEY_AUTO_LAST_BARK_FLOOR = "auto_profile_last_bark_floor_dbfs"
        private const val KEY_AUTO_LAST_BARK_THR = "auto_profile_last_bark_thr_dbfs"
        private const val KEY_AUTO_LAST_HF_FLOOR = "auto_profile_last_hf_floor_dbfs"
        private const val KEY_AUTO_LAST_US_PEAK = "auto_profile_last_us_peak_dbfs"
        private const val KEY_AUTO_LAST_US_SNR = "auto_profile_last_us_snr_db"
        private const val KEY_AUTO_ANTI_SPAM_PEAK_LIFT = "auto_profile_anti_spam_peak_lift"
        private const val KEY_AUTO_ANTI_SPAM_BARK_LIFT = "auto_profile_anti_spam_bark_lift"
        private const val KEY_AUTO_LAST_AMBIENT_TS = "auto_profile_last_ambient_ts"
        private const val MAX_CUSTOM_PROFILES = 16
    }
}
