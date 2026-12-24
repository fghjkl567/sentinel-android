package dev.sentinel.android

import android.content.Context

internal enum class SentinelModule(
    val prefKey: String,
    val requiresNetwork: Boolean = false
) {
    PROFILE("module_profile"),
    ACOUSTIC("module_acoustic"),
    CELLULAR("module_cellular"),
    OPEN_CELL_ID("module_opencellid", requiresNetwork = true),
    HYGIENE("module_hygiene"),
    RADIO_PERIMETER("module_radio_perimeter"),
    AUDIO_MASKING("module_audio_masking"),
    ACOUSTIC_TRIGGER("module_acoustic_trigger"),
    WIRELESS_AUDIT("module_wireless_audit"),
    MAP_LAYER("module_map_layer"),
    NETWORK_METADATA("module_network_metadata"),
    APP_AUDIT("module_app_audit")
}

internal data class ModuleConfig(
    val profileEnabled: Boolean = true,
    val acousticEnabled: Boolean = true,
    val cellularEnabled: Boolean = true,
    val openCellIdEnabled: Boolean = true,
    val hygieneEnabled: Boolean = true,
    val radioPerimeterEnabled: Boolean = true,
    val audioMaskingEnabled: Boolean = true,
    val acousticTriggerEnabled: Boolean = true,
    val wirelessAuditEnabled: Boolean = true,
    val mapLayerEnabled: Boolean = true,
    val networkMetadataEnabled: Boolean = true,
    val appAuditEnabled: Boolean = true,
    val regionPreference: String = REGION_AUTO,
    val offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY
) {
    fun isEnabled(module: SentinelModule): Boolean = when (module) {
        SentinelModule.PROFILE -> profileEnabled
        SentinelModule.ACOUSTIC -> acousticEnabled
        SentinelModule.CELLULAR -> cellularEnabled
        SentinelModule.OPEN_CELL_ID -> !offlineOnly && openCellIdEnabled
        SentinelModule.HYGIENE -> hygieneEnabled
        SentinelModule.RADIO_PERIMETER -> radioPerimeterEnabled
        SentinelModule.AUDIO_MASKING -> audioMaskingEnabled
        SentinelModule.ACOUSTIC_TRIGGER -> acousticTriggerEnabled
        SentinelModule.WIRELESS_AUDIT -> wirelessAuditEnabled
        SentinelModule.MAP_LAYER -> mapLayerEnabled
        SentinelModule.NETWORK_METADATA -> networkMetadataEnabled
        SentinelModule.APP_AUDIT -> appAuditEnabled
    }

    fun isEffectivelyEnabled(module: SentinelModule): Boolean = when (module) {
        SentinelModule.OPEN_CELL_ID -> !offlineOnly && cellularEnabled && openCellIdEnabled
        else -> isEnabled(module)
    }

    fun withModule(module: SentinelModule, enabled: Boolean): ModuleConfig = when (module) {
        SentinelModule.PROFILE -> copy(profileEnabled = enabled)
        SentinelModule.ACOUSTIC -> copy(acousticEnabled = enabled)
        SentinelModule.CELLULAR -> copy(cellularEnabled = enabled)
        SentinelModule.OPEN_CELL_ID -> copy(openCellIdEnabled = if (offlineOnly) false else enabled)
        SentinelModule.HYGIENE -> copy(hygieneEnabled = enabled)
        SentinelModule.RADIO_PERIMETER -> copy(radioPerimeterEnabled = enabled)
        SentinelModule.AUDIO_MASKING -> copy(audioMaskingEnabled = enabled)
        SentinelModule.ACOUSTIC_TRIGGER -> copy(acousticTriggerEnabled = enabled)
        SentinelModule.WIRELESS_AUDIT -> copy(wirelessAuditEnabled = enabled)
        SentinelModule.MAP_LAYER -> copy(mapLayerEnabled = enabled)
        SentinelModule.NETWORK_METADATA -> copy(networkMetadataEnabled = enabled)
        SentinelModule.APP_AUDIT -> copy(appAuditEnabled = enabled)
    }

    fun resolveRegion(servingMcc: String?): CountryRadioProfile? = when (regionPreference) {
        REGION_OFF -> null
        REGION_AUTO -> RegionRadioCatalog.byMcc(servingMcc)
        else -> RegionRadioCatalog.byIso2(regionPreference)
    }

    val availableModules: List<SentinelModule>
        get() = if (offlineOnly) SentinelModule.entries.filterNot { it.requiresNetwork } else SentinelModule.entries

    val activeCount: Int
        get() = availableModules.count { isEffectivelyEnabled(it) }

    val totalCount: Int
        get() = availableModules.size

    val allEnabled: Boolean
        get() = activeCount == totalCount

    val anyEnabled: Boolean
        get() = activeCount > 0

    companion object {
        const val REGION_AUTO = "AUTO"
        const val REGION_OFF = "OFF"
        val regionCycleOptions: List<String> = listOf(REGION_AUTO) + RegionRadioCatalog.quickPresetCodes + listOf(REGION_OFF)
        val AllEnabled = ModuleConfig()
    }
}

internal class ModuleConfigStore(
    context: Context,
    private val offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY
) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): ModuleConfig = ModuleConfig(
        profileEnabled = prefs.getBoolean(SentinelModule.PROFILE.prefKey, true),
        acousticEnabled = prefs.getBoolean(SentinelModule.ACOUSTIC.prefKey, true),
        cellularEnabled = prefs.getBoolean(SentinelModule.CELLULAR.prefKey, true),
        openCellIdEnabled = !offlineOnly && prefs.getBoolean(SentinelModule.OPEN_CELL_ID.prefKey, true),
        hygieneEnabled = prefs.getBoolean(SentinelModule.HYGIENE.prefKey, true),
        radioPerimeterEnabled = prefs.getBoolean(SentinelModule.RADIO_PERIMETER.prefKey, true),
        audioMaskingEnabled = prefs.getBoolean(SentinelModule.AUDIO_MASKING.prefKey, true),
        acousticTriggerEnabled = prefs.getBoolean(SentinelModule.ACOUSTIC_TRIGGER.prefKey, true),
        wirelessAuditEnabled = prefs.getBoolean(SentinelModule.WIRELESS_AUDIT.prefKey, true),
        mapLayerEnabled = prefs.getBoolean(SentinelModule.MAP_LAYER.prefKey, true),
        networkMetadataEnabled = prefs.getBoolean(SentinelModule.NETWORK_METADATA.prefKey, true),
        appAuditEnabled = prefs.getBoolean(SentinelModule.APP_AUDIT.prefKey, true),
        regionPreference = prefs.getString(KEY_REGION, ModuleConfig.REGION_AUTO) ?: ModuleConfig.REGION_AUTO,
        offlineOnly = offlineOnly
    )

    fun save(config: ModuleConfig) {
        prefs.edit()
            .putBoolean(SentinelModule.PROFILE.prefKey, config.profileEnabled)
            .putBoolean(SentinelModule.ACOUSTIC.prefKey, config.acousticEnabled)
            .putBoolean(SentinelModule.CELLULAR.prefKey, config.cellularEnabled)
            .putBoolean(SentinelModule.OPEN_CELL_ID.prefKey, config.openCellIdEnabled)
            .putBoolean(SentinelModule.HYGIENE.prefKey, config.hygieneEnabled)
            .putBoolean(SentinelModule.RADIO_PERIMETER.prefKey, config.radioPerimeterEnabled)
            .putBoolean(SentinelModule.AUDIO_MASKING.prefKey, config.audioMaskingEnabled)
            .putBoolean(SentinelModule.ACOUSTIC_TRIGGER.prefKey, config.acousticTriggerEnabled)
            .putBoolean(SentinelModule.WIRELESS_AUDIT.prefKey, config.wirelessAuditEnabled)
            .putBoolean(SentinelModule.MAP_LAYER.prefKey, config.mapLayerEnabled)
            .putBoolean(SentinelModule.NETWORK_METADATA.prefKey, config.networkMetadataEnabled)
            .putBoolean(SentinelModule.APP_AUDIT.prefKey, config.appAuditEnabled)
            .putString(KEY_REGION, config.regionPreference)
            .apply()
    }

    fun setEnabled(module: SentinelModule, enabled: Boolean): ModuleConfig {
        val updated = load().withModule(module, enabled)
        save(updated)
        return updated
    }

    fun setRegionPreference(code: String): ModuleConfig {
        val updated = load().copy(regionPreference = code)
        save(updated)
        return updated
    }

    fun cycleRegionPreference(): ModuleConfig {
        val current = load()
        val options = ModuleConfig.regionCycleOptions
        val index = options.indexOf(current.regionPreference).coerceAtLeast(0)
        return setRegionPreference(options[(index + 1) % options.size])
    }

    fun enableAll(): ModuleConfig {
        val updated = load().copy(
            profileEnabled = true,
            acousticEnabled = true,
            cellularEnabled = true,
            openCellIdEnabled = !offlineOnly,
            hygieneEnabled = true,
            radioPerimeterEnabled = true,
            audioMaskingEnabled = true,
            acousticTriggerEnabled = true,
            wirelessAuditEnabled = true,
            mapLayerEnabled = true,
            networkMetadataEnabled = true,
            appAuditEnabled = true
        )
        save(updated)
        return updated
    }

    fun disableAll(): ModuleConfig {
        val updated = load().copy(
            profileEnabled = false,
            acousticEnabled = false,
            cellularEnabled = false,
            openCellIdEnabled = false,
            hygieneEnabled = false,
            radioPerimeterEnabled = false,
            audioMaskingEnabled = false,
            acousticTriggerEnabled = false,
            wirelessAuditEnabled = false,
            mapLayerEnabled = false,
            networkMetadataEnabled = false,
            appAuditEnabled = false
        )
        save(updated)
        return updated
    }

    fun resetDefaults(): ModuleConfig {
        val defaults = ModuleConfig(
            openCellIdEnabled = !offlineOnly,
            regionPreference = ModuleConfig.REGION_AUTO,
            offlineOnly = offlineOnly
        )
        save(defaults)
        return defaults
    }

    companion object {
        internal const val FILE = "sentinel_modules"
        private const val KEY_REGION = "region_preference"
    }
}

internal class LazyModelHandle<T>(private val provider: () -> T) {
    private var initialized = false

    fun get(): T {
        initialized = true
        return provider()
    }

    fun ifInitialized(block: (T) -> Unit) {
        if (initialized) block(provider())
    }
}
