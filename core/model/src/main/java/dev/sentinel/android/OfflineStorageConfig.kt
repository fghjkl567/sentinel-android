package dev.sentinel.android

/**
 * Configurable offline storage settings for map tiles (OSM/Google/Yandex/Carto + MBTiles)
 * and persistent cell-tower databases (OpenCellID / BeaconDB / Unwired Labs / MLS).
 */
data class OfflineStorageConfig(
    val mapDiskCacheEnabled: Boolean = true,
    val mapCacheMaxMb: Int? = DEFAULT_MAP_CACHE_MAX_MB,
    val mapCacheTtlDays: Int? = DEFAULT_MAP_CACHE_TTL_DAYS,
    val mapPreloadMinZoom: Int = 13,
    val mapPreloadMaxZoom: Int = 15,
    val persistOpenCellIdToRoom: Boolean = true,
    val persistAllProvidersOffline: Boolean = true,
    val cellDbTtlDays: Int? = null,
    val positioningFallback: PositioningFallbackConfig = PositioningFallbackConfig.Defaults
) {
    val mapCacheMaxBytes: Long?
        get() = mapCacheMaxMb?.takeIf { it > 0 }?.toLong()?.times(1024L * 1024L)

    val mapCacheTtlMs: Long?
        get() = mapCacheTtlDays?.takeIf { it > 0 }?.toLong()?.times(24L * 60L * 60L * 1000L)

    val safePreloadMinZoom: Int get() = mapPreloadMinZoom.coerceIn(10, 16)
    val safePreloadMaxZoom: Int get() = mapPreloadMaxZoom.coerceIn(safePreloadMinZoom, 17)

    companion object {
        const val DEFAULT_MAP_CACHE_MAX_MB = 100
        const val DEFAULT_MAP_CACHE_TTL_DAYS = 30
        val MAP_CACHE_MB_OPTIONS: List<Int?> = listOf(25, 50, 100, 250, 500, null)
        val MAP_CACHE_TTL_DAY_OPTIONS: List<Int?> = listOf(7, 30, 90, 365, null)
        val Defaults = OfflineStorageConfig()
    }
}

data class OfflineCacheStats(
    val mapTileCount: Int = 0,
    val mapCacheBytes: Long = 0L,
    val mbtilesCount: Int = 0,
    val mbtilesBytes: Long = 0L,
    val roomTowerCount: Int = 0
) {
    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> "${"%.1f".format(java.util.Locale.US, bytes / (1024.0 * 1024.0))} MB"
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }
}
