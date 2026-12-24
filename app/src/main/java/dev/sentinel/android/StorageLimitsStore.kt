package dev.sentinel.android

import android.content.Context

internal class StorageLimitsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): StorageLimitsConfig = StorageLimitsConfig(
        baselineMaxEntries = readOptionalInt(KEY_BASELINE_MAX, StorageBudgetCatalog.BASELINE_MAX_ENTRIES),
        baselineRetentionDays = readOptionalInt(KEY_BASELINE_DAYS, StorageBudgetCatalog.BASELINE_RETENTION_DAYS),
        roomImportMaxRows = readOptionalInt(KEY_ROOM_ROWS, StorageBudgetCatalog.ROOM_IMPORT_MAX_ROWS),
        waterfallMaxFrames = prefs.getInt(KEY_WATERFALL_FRAMES, StorageBudgetCatalog.SPECTRUM_WATERFALL_MAX_FRAMES)
            .coerceIn(16, 512),
        openCellIdCacheTtlMinutes = readOptionalInt(KEY_OCID_TTL_MIN, StorageBudgetCatalog.OPEN_CELL_ID_TTL_MINUTES),
        neighborCellSpoilerThreshold = readOptionalNonNegativeInt(
            KEY_NEIGHBOR_SPOILER,
            StorageBudgetCatalog.DEFAULT_NEIGHBOR_SPOILER_THRESHOLD
        )
    )

    fun save(config: StorageLimitsConfig) {
        prefs.edit()
            .putInt(KEY_BASELINE_MAX, config.baselineMaxEntries ?: UNLIMITED_SENTINEL)
            .putInt(KEY_BASELINE_DAYS, config.baselineRetentionDays ?: UNLIMITED_SENTINEL)
            .putInt(KEY_ROOM_ROWS, config.roomImportMaxRows ?: UNLIMITED_SENTINEL)
            .putInt(KEY_WATERFALL_FRAMES, config.waterfallMaxFrames)
            .putInt(KEY_OCID_TTL_MIN, config.openCellIdCacheTtlMinutes ?: UNLIMITED_SENTINEL)
            .putInt(KEY_NEIGHBOR_SPOILER, config.neighborCellSpoilerThreshold ?: UNLIMITED_SENTINEL)
            .apply()
    }

    fun resetDefaults(): StorageLimitsConfig {
        save(StorageLimitsConfig.Defaults)
        return StorageLimitsConfig.Defaults
    }

    private fun readOptionalInt(key: String, defaultValue: Int): Int? {
        if (!prefs.contains(key)) return defaultValue
        val raw = prefs.getInt(key, defaultValue)
        return if (raw <= 0) null else raw
    }

    private fun readOptionalNonNegativeInt(key: String, defaultValue: Int): Int? {
        if (!prefs.contains(key)) return defaultValue
        val raw = prefs.getInt(key, defaultValue)
        return if (raw < 0) null else raw
    }

    companion object {
        internal const val FILE = "sentinel_storage_limits"
        private const val UNLIMITED_SENTINEL = -1
        private const val KEY_BASELINE_MAX = "baseline_max_entries"
        private const val KEY_BASELINE_DAYS = "baseline_retention_days"
        private const val KEY_ROOM_ROWS = "room_import_max_rows"
        private const val KEY_WATERFALL_FRAMES = "waterfall_max_frames"
        private const val KEY_OCID_TTL_MIN = "opencellid_cache_ttl_min"
        private const val KEY_NEIGHBOR_SPOILER = "neighbor_cell_spoiler_threshold"
    }
}
