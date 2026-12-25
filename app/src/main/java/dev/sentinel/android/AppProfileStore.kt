package dev.sentinel.android

import android.content.Context

internal class AppProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun loadActiveProfileId(): String? = prefs.getString(KEY_ACTIVE_ID, null)?.takeIf { it.isNotBlank() }

    fun saveActiveProfileId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_ID, id.orEmpty()).apply()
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
        prefs.edit().remove(KEY_ACTIVE_ID).apply()
    }

    companion object {
        private const val FILE = "sentinel_app_profiles"
        private const val KEY_ACTIVE_ID = "active_profile_id"
        private const val KEY_CUSTOM_PROFILES = "custom_profiles_v1"
        private const val MAX_CUSTOM_PROFILES = 16
    }
}
