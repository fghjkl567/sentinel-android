package dev.sentinel.android

enum class MapInitialFocusMode {
    LAST_CELL_TOWER,
    LAST_BLACKLISTED_TOWER,
    GENERAL_MAP;

    fun label(isRussian: Boolean): String = when (this) {
        LAST_CELL_TOWER -> if (isRussian) "Последняя БС (по умолчанию)" else "Last base station (default)"
        LAST_BLACKLISTED_TOWER -> if (isRussian) "Последняя БС из ЧС / опасная" else "Last blacklisted / alert BS"
        GENERAL_MAP -> if (isRussian) "Общая карта (все метки)" else "General map (all pins)"
    }

    fun shortLabel(isRussian: Boolean): String = when (this) {
        LAST_CELL_TOWER -> if (isRussian) "Последняя БС" else "Last BS"
        LAST_BLACKLISTED_TOWER -> if (isRussian) "Последняя ЧС БС" else "Last alert BS"
        GENERAL_MAP -> if (isRussian) "Общая карта" else "All pins"
    }

    fun resolveFocusPin(pins: List<MapPin>): MapPin? {
        if (pins.isEmpty()) return null
        val cellPins = pins.filter { it.kind == MapPinKind.CELL_OBSERVATION }
        val realCellPins = cellPins.filterNot { it.isEstimatedNeighbor }
        val preferredCells = if (realCellPins.isNotEmpty()) realCellPins else cellPins
        return when (this) {
            GENERAL_MAP -> null
            LAST_CELL_TOWER -> preferredCells.maxByOrNull { it.timestampMs } ?: pins.lastOrNull()
            LAST_BLACKLISTED_TOWER ->
                preferredCells.filter { it.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS }
                    .maxByOrNull { it.timestampMs }
                    ?: preferredCells.maxByOrNull { it.timestampMs }
                    ?: pins.lastOrNull()
        }
    }

    fun resolveCenter(pins: List<MapPin>): Pair<Double, Double>? {
        if (pins.isEmpty()) return null
        val explicitJournalPin = pins.firstOrNull { it.id.startsWith("journal_event_") }
        if (explicitJournalPin != null) {
            return explicitJournalPin.latitude to explicitJournalPin.longitude
        }
        val focused = resolveFocusPin(pins)
        if (focused != null) return focused.latitude to focused.longitude
        val bounds = MapProjection.computeBounds(pins) ?: return null
        return ((bounds.minLat + bounds.maxLat) / 2.0) to ((bounds.minLon + bounds.maxLon) / 2.0)
    }
}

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
    val mapInitialFocusMode: MapInitialFocusMode = MapInitialFocusMode.LAST_CELL_TOWER,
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
