package dev.sentinel.android

import android.content.Context

internal class AppProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun loadActiveProfileId(): String? = prefs.getString(KEY_ACTIVE_ID, null)?.takeIf { it.isNotBlank() }

    fun saveActiveProfileId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_ID, id.orEmpty()).apply()
    }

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
        adaptCellularAndTravelRules = prefs.getBoolean(KEY_AUTO_ADAPT_CELL, true),
        keepDiscreetUntouched = prefs.getBoolean(KEY_AUTO_KEEP_DISCREET, true),
        respectNightQuietHours = prefs.getBoolean(KEY_AUTO_NIGHT, true),
        switchCooldownMinutes = prefs.getInt(KEY_AUTO_COOLDOWN_MIN, AutoProfileConfig.DEFAULT_COOLDOWN_MINUTES)
            .coerceIn(AutoProfileConfig.MIN_COOLDOWN_MINUTES, AutoProfileConfig.MAX_COOLDOWN_MINUTES),
        lastAutoSwitchEpochMs = prefs.getLong(KEY_AUTO_LAST_TS, 0L),
        lastDetectedProfileId = prefs.getString(KEY_AUTO_LAST_ID, null)?.takeIf { it.isNotBlank() },
        lastAmbientDbfs = if (prefs.contains(KEY_AUTO_LAST_AMBIENT)) {
            prefs.getFloat(KEY_AUTO_LAST_AMBIENT, -50f).toDouble()
        } else null,
        lastCalibratedThresholdDbfs = if (prefs.contains(KEY_AUTO_LAST_THRESHOLD)) {
            prefs.getFloat(KEY_AUTO_LAST_THRESHOLD, -25f).toDouble()
        } else null,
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
            .putBoolean(KEY_AUTO_ADAPT_CELL, config.adaptCellularAndTravelRules)
            .putBoolean(KEY_AUTO_KEEP_DISCREET, config.keepDiscreetUntouched)
            .putBoolean(KEY_AUTO_NIGHT, config.respectNightQuietHours)
            .putInt(KEY_AUTO_COOLDOWN_MIN, config.safeCooldownMinutes)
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
            .remove(KEY_AUTO_ENABLED)
            .remove(KEY_AUTO_MODE)
            .remove(KEY_AUTO_CALIB_NOISE)
            .remove(KEY_AUTO_AMBIENT_INTERVAL_MIN)
            .remove(KEY_AUTO_ADAPT_TRIGGERS)
            .remove(KEY_AUTO_DEFENSE_LEVEL)
            .remove(KEY_AUTO_ADAPT_CELL)
            .remove(KEY_AUTO_KEEP_DISCREET)
            .remove(KEY_AUTO_NIGHT)
            .remove(KEY_AUTO_COOLDOWN_MIN)
            .remove(KEY_AUTO_LAST_TS)
            .remove(KEY_AUTO_LAST_ID)
            .remove(KEY_AUTO_LAST_AMBIENT)
            .remove(KEY_AUTO_LAST_THRESHOLD)
            .remove(KEY_AUTO_LAST_AMBIENT_TS)
            .apply()
    }

    companion object {
        private const val FILE = "sentinel_app_profiles"
        private const val KEY_ACTIVE_ID = "active_profile_id"
        private const val KEY_CUSTOM_PROFILES = "custom_profiles_v1"
        private const val KEY_AUTO_ENABLED = "auto_profile_enabled"
        private const val KEY_AUTO_MODE = "auto_profile_mode"
        private const val KEY_AUTO_CALIB_NOISE = "auto_profile_calib_noise"
        private const val KEY_AUTO_AMBIENT_INTERVAL_MIN = "auto_profile_ambient_interval_min"
        private const val KEY_AUTO_ADAPT_TRIGGERS = "auto_profile_adapt_triggers"
        private const val KEY_AUTO_DEFENSE_LEVEL = "auto_profile_defense_level"
        private const val KEY_AUTO_ADAPT_CELL = "auto_profile_adapt_cell"
        private const val KEY_AUTO_KEEP_DISCREET = "auto_profile_keep_discreet"
        private const val KEY_AUTO_NIGHT = "auto_profile_night"
        private const val KEY_AUTO_COOLDOWN_MIN = "auto_profile_cooldown_min"
        private const val KEY_AUTO_LAST_TS = "auto_profile_last_ts"
        private const val KEY_AUTO_LAST_ID = "auto_profile_last_id"
        private const val KEY_AUTO_LAST_AMBIENT = "auto_profile_last_ambient_dbfs"
        private const val KEY_AUTO_LAST_THRESHOLD = "auto_profile_last_threshold_dbfs"
        private const val KEY_AUTO_LAST_AMBIENT_TS = "auto_profile_last_ambient_ts"
        private const val MAX_CUSTOM_PROFILES = 16
    }
}
