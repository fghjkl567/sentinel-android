package dev.sentinel.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.InputStream

internal class OfflineStorageConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): OfflineStorageConfig = OfflineStorageConfig(
        mapDiskCacheEnabled = prefs.getBoolean(KEY_MAP_DISK_ENABLED, true),
        mapCacheMaxMb = readOptionalPositiveInt(KEY_MAP_MAX_MB, OfflineStorageConfig.DEFAULT_MAP_CACHE_MAX_MB),
        mapCacheTtlDays = readOptionalPositiveInt(KEY_MAP_TTL_DAYS, OfflineStorageConfig.DEFAULT_MAP_CACHE_TTL_DAYS),
        mapPreloadMinZoom = prefs.getInt(KEY_PRELOAD_MIN_Z, 13).coerceIn(10, 16),
        mapPreloadMaxZoom = prefs.getInt(KEY_PRELOAD_MAX_Z, 15).coerceIn(10, 17),
        mapInitialFocusMode = MapInitialFocusMode.entries.firstOrNull {
            it.name == prefs.getString(KEY_MAP_INITIAL_FOCUS, MapInitialFocusMode.LAST_CELL_TOWER.name)
        } ?: MapInitialFocusMode.LAST_CELL_TOWER,
        persistOpenCellIdToRoom = prefs.getBoolean(KEY_PERSIST_OCID_ROOM, true),
        persistAllProvidersOffline = prefs.getBoolean(KEY_PERSIST_ALL_CELL, true),
        cellDbTtlDays = readOptionalPositiveInt(KEY_CELL_TTL_DAYS, -1),
        positioningFallback = PositioningFallbackConfig(
            preferGps = prefs.getBoolean(KEY_POS_GPS, false),
            allowOsNetworkFallback = prefs.getBoolean(KEY_POS_OS_NET, true),
            allowOfflineCellTriangulation = prefs.getBoolean(KEY_POS_TRIANGULATE, true),
            allowOnlineMultiCellFallback = prefs.getBoolean(KEY_POS_ONLINE_MULTI, true)
        )
    )

    fun save(config: OfflineStorageConfig) {
        prefs.edit()
            .putBoolean(KEY_MAP_DISK_ENABLED, config.mapDiskCacheEnabled)
            .putInt(KEY_MAP_MAX_MB, config.mapCacheMaxMb ?: UNLIMITED_SENTINEL)
            .putInt(KEY_MAP_TTL_DAYS, config.mapCacheTtlDays ?: UNLIMITED_SENTINEL)
            .putInt(KEY_PRELOAD_MIN_Z, config.safePreloadMinZoom)
            .putInt(KEY_PRELOAD_MAX_Z, config.safePreloadMaxZoom)
            .putString(KEY_MAP_INITIAL_FOCUS, config.mapInitialFocusMode.name)
            .putBoolean(KEY_PERSIST_OCID_ROOM, config.persistOpenCellIdToRoom)
            .putBoolean(KEY_PERSIST_ALL_CELL, config.persistAllProvidersOffline)
            .putInt(KEY_CELL_TTL_DAYS, config.cellDbTtlDays ?: UNLIMITED_SENTINEL)
            .putBoolean(KEY_POS_GPS, config.positioningFallback.preferGps)
            .putBoolean(KEY_POS_OS_NET, config.positioningFallback.allowOsNetworkFallback)
            .putBoolean(KEY_POS_TRIANGULATE, config.positioningFallback.allowOfflineCellTriangulation)
            .putBoolean(KEY_POS_ONLINE_MULTI, config.positioningFallback.allowOnlineMultiCellFallback)
            .apply()
    }

    fun resetDefaults(): OfflineStorageConfig {
        save(OfflineStorageConfig.Defaults)
        return OfflineStorageConfig.Defaults
    }

    private fun readOptionalPositiveInt(key: String, defaultValue: Int): Int? {
        val raw = if (prefs.contains(key)) prefs.getInt(key, defaultValue) else defaultValue
        return if (raw <= 0) null else raw
    }

    companion object {
        internal const val FILE = "sentinel_offline_storage"
        private const val UNLIMITED_SENTINEL = -1
        private const val KEY_MAP_DISK_ENABLED = "map_disk_cache_enabled"
        private const val KEY_MAP_MAX_MB = "map_cache_max_mb"
        private const val KEY_MAP_TTL_DAYS = "map_cache_ttl_days"
        private const val KEY_PRELOAD_MIN_Z = "map_preload_min_zoom"
        private const val KEY_PRELOAD_MAX_Z = "map_preload_max_zoom"
        private const val KEY_MAP_INITIAL_FOCUS = "map_initial_focus_mode"
        private const val KEY_PERSIST_OCID_ROOM = "persist_ocid_to_room"
        private const val KEY_PERSIST_ALL_CELL = "persist_all_providers_offline"
        private const val KEY_CELL_TTL_DAYS = "cell_db_ttl_days"
        private const val KEY_POS_GPS = "pos_prefer_gps"
        private const val KEY_POS_OS_NET = "pos_allow_os_network"
        private const val KEY_POS_TRIANGULATE = "pos_allow_cell_triangulation"
        private const val KEY_POS_ONLINE_MULTI = "pos_allow_online_multicell"
    }
}

/**
 * Persistent on-device offline map tile store + read-only SQLite MBTiles archive reader.
 * Stored inside noBackupFilesDir (never uploaded to Android cloud backup) with user-configurable
 * size cap (LRU eviction), TTL expiration, and manual clear.
 */
internal class OfflineMapTileStore(
    context: Context,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private val tilesRoot = File(context.noBackupFilesDir, "offline_map_tiles")
    private val mbtilesRoot = File(context.noBackupFilesDir, "offline_mbtiles")

    fun readDiskTile(sourceId: String, zoom: Int, x: Int, y: Int, ttlMs: Long?): ByteArray? {
        val file = tileFile(sourceId, zoom, x, y)
        if (!file.isFile) return null
        val now = clockMs()
        if (ttlMs != null && ttlMs > 0L && (now - file.lastModified()) > ttlMs) {
            runCatching { file.delete() }
            return null
        }
        return runCatching {
            file.setLastModified(now)
            file.readBytes()
        }.getOrNull()
    }

    fun readAnyCachedTile(zoom: Int, x: Int, y: Int, ttlMs: Long?): ByteArray? {
        readMbtilesTile(zoom, x, y)?.let { return it }
        if (!tilesRoot.isDirectory) return null
        val dirs = tilesRoot.listFiles()?.filter { it.isDirectory } ?: return null
        for (srcDir in dirs) {
            readDiskTile(srcDir.name, zoom, x, y, ttlMs)?.let { return it }
        }
        return null
    }

    fun writeDiskTile(sourceId: String, zoom: Int, x: Int, y: Int, bytes: ByteArray, maxBytes: Long?) {
        if (bytes.isEmpty() || bytes.size > MAX_SINGLE_TILE_BYTES) return
        val file = tileFile(sourceId, zoom, x, y)
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                file.writeBytes(bytes)
                tmp.delete()
            }
            file.setLastModified(clockMs())
        }
        if (maxBytes != null && maxBytes > 0L) {
            enforceSizeCap(maxBytes)
        }
    }

    fun importMbtiles(input: InputStream, suggestedName: String): File? {
        return runCatching {
            mbtilesRoot.mkdirs()
            val safeName = suggestedName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .take(64)
                .ifBlank { "offline_map.mbtiles" }
                .let { if (it.endsWith(".mbtiles", ignoreCase = true)) it else "$it.mbtiles" }
            val dest = File(mbtilesRoot, safeName)
            val tmp = File(mbtilesRoot, "$safeName.tmp")
            tmp.outputStream().use { out ->
                input.copyTo(out, bufferSize = 16 * 1024)
            }
            // Validate SQLite MBTiles schema before accepting
            val valid = runCatching {
                SQLiteDatabase.openDatabase(tmp.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name='tiles'", null).use { c ->
                        c.moveToFirst()
                    }
                }
            }.getOrDefault(false)
            if (!valid) {
                tmp.delete()
                return null
            }
            if (!tmp.renameTo(dest)) {
                dest.delete()
                tmp.renameTo(dest)
            }
            dest
        }.getOrNull()
    }

    fun readMbtilesTile(zoom: Int, x: Int, y: Int): ByteArray? {
        if (!mbtilesRoot.isDirectory) return null
        val files = mbtilesRoot.listFiles { f -> f.isFile && f.name.endsWith(".mbtiles", ignoreCase = true) }
            ?: return null
        if (files.isEmpty()) return null
        // MBTiles uses TMS row numbering (origin at bottom-left)
        val tmsY = (1 shl zoom) - 1 - y
        for (dbFile in files) {
            val bytes = runCatching {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.rawQuery(
                        "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? LIMIT 1",
                        arrayOf(zoom.toString(), x.toString(), tmsY.toString())
                    ).use { cursor ->
                        if (cursor.moveToFirst()) cursor.getBlob(0) else null
                    }
                }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) return bytes
        }
        return null
    }

    fun computeStats(roomTowerCount: Int = 0): OfflineCacheStats {
        var tileCount = 0
        var tileBytes = 0L
        if (tilesRoot.isDirectory) {
            tilesRoot.walkTopDown().forEach { f ->
                if (f.isFile && f.name.endsWith(".tile")) {
                    tileCount++
                    tileBytes += f.length()
                }
            }
        }
        var mbCount = 0
        var mbBytes = 0L
        if (mbtilesRoot.isDirectory) {
            mbtilesRoot.listFiles()?.forEach { f ->
                if (f.isFile && f.name.endsWith(".mbtiles", ignoreCase = true)) {
                    mbCount++
                    mbBytes += f.length()
                }
            }
        }
        return OfflineCacheStats(
            mapTileCount = tileCount,
            mapCacheBytes = tileBytes,
            mbtilesCount = mbCount,
            mbtilesBytes = mbBytes,
            roomTowerCount = roomTowerCount
        )
    }

    fun clearDiskTiles() {
        runCatching { tilesRoot.deleteRecursively() }
    }

    fun clearMbtiles() {
        runCatching { mbtilesRoot.deleteRecursively() }
    }

    fun clearAll() {
        clearDiskTiles()
        clearMbtiles()
    }

    private fun enforceSizeCap(maxBytes: Long) {
        if (!tilesRoot.isDirectory) return
        val files = tilesRoot.walkTopDown().filter { it.isFile && it.name.endsWith(".tile") }.toList()
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        val sortedOldest = files.sortedBy { it.lastModified() }
        for (f in sortedOldest) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun tileFile(sourceId: String, zoom: Int, x: Int, y: Int): File {
        val safeSrc = sourceId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(tilesRoot, "$safeSrc/$zoom/$x/$y.tile")
    }

    companion object {
        private const val MAX_SINGLE_TILE_BYTES = 512 * 1024
    }
}
