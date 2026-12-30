package dev.sentinel.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class MapTileGridResult(
    val centerTile: SlippyTileCoord,
    val centerLat: Double,
    val centerLon: Double,
    val tiles: Map<Pair<Int, Int>, ImageBitmap>,
    val activeSource: MapTileSource,
    val health: MapTileHealth,
    val diagnosticNote: String? = null
)

/**
 * Hybrid RAM + persistent offline disk / MBTiles slippy-map tile loader bound to the selected MapProvider
 * (OSM/Carto, Google, Yandex) with automatic bitmap health verification and fallback to Offline Canvas.
 * Offline disk caching & TTL are user-configurable via OfflineStorageConfig.
 */
internal object MapTileLoader {
    private const val MAX_TILE_BYTES = 512 * 1024
    private val cache = object : LruCache<String, ImageBitmap>(64) {}

    @Volatile
    private var diskStore: OfflineMapTileStore? = null

    @Volatile
    private var configProvider: () -> OfflineStorageConfig = { OfflineStorageConfig.Defaults }

    fun configure(context: Context, config: () -> OfflineStorageConfig) {
        diskStore = OfflineMapTileStore(context.applicationContext)
        configProvider = config
    }

    fun clearCache() {
        cache.evictAll()
    }

    suspend fun preloadArea(
        lat: Double,
        lon: Double,
        minZoom: Int,
        maxZoom: Int,
        darkTheme: Boolean,
        provider: MapProvider,
        onlineAllowed: Boolean,
        radiusTiles: Int = 1
    ): Int = withContext(Dispatchers.IO) {
        if (BuildConfig.OFFLINE_ONLY || !onlineAllowed) return@withContext 0
        val cfg = configProvider()
        if (!cfg.mapDiskCacheEnabled) return@withContext 0
        val chain = MapTileMath.fallbackChain(darkTheme = darkTheme, offlineOnly = false, provider = provider)
        val source = chain.firstOrNull { it != MapTileSource.OFFLINE_CANVAS } ?: return@withContext 0
        val zMin = minZoom.coerceIn(10, 16)
        val zMax = maxZoom.coerceIn(zMin, 17)
        val r = radiusTiles.coerceIn(1, 2)
        var saved = 0
        for (z in zMin..zMax) {
            val center = MapTileMath.latLonToTile(lat, lon, z, source.usesEllipsoidalMercator)
            val maxIdx = (1 shl z) - 1
            for (dy in -r..r) {
                for (dx in -r..r) {
                    val tx = (center.x + dx).coerceIn(0, maxIdx)
                    val ty = (center.y + dy).coerceIn(0, maxIdx)
                    val (bmp, _) = fetchVerifiedTile(source, z, tx, ty, allowOnline = true, cfg = cfg)
                    if (bmp != null) saved++
                }
            }
        }
        saved
    }

    suspend fun loadGrid(
        lat: Double,
        lon: Double,
        zoom: Int,
        darkTheme: Boolean,
        onlineAllowed: Boolean,
        provider: MapProvider = MapProvider.OPEN_STREET_MAP,
        preferredSourceIndex: Int = 0
    ): MapTileGridResult = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        val defaultCenter = MapTileMath.latLonToTile(lat, lon, zoom)
        val offlineOnly = BuildConfig.OFFLINE_ONLY || !onlineAllowed
        val chain = MapTileMath.fallbackChain(darkTheme = darkTheme, offlineOnly = offlineOnly, provider = provider)

        // When offline, try local MBTiles or persistent disk cache first before falling back to tactical grid
        if (offlineOnly || chain.first() == MapTileSource.OFFLINE_CANVAS) {
            val offlineTiles = loadOfflineGrid(defaultCenter, cfg)
            if (offlineTiles.isNotEmpty()) {
                return@withContext MapTileGridResult(
                    centerTile = defaultCenter,
                    centerLat = lat,
                    centerLon = lon,
                    tiles = offlineTiles,
                    activeSource = MapTileSource.OFFLINE_CANVAS,
                    health = MapTileHealth.FALLBACK_ALTERNATIVE,
                    diagnosticNote = "offline-disk-cache"
                )
            }
            return@withContext MapTileGridResult(
                centerTile = defaultCenter,
                centerLat = lat,
                centerLon = lon,
                tiles = emptyMap(),
                activeSource = MapTileSource.OFFLINE_CANVAS,
                health = MapTileHealth.OFFLINE_TACTICAL
            )
        }

        val onlineSources = chain.filter { it != MapTileSource.OFFLINE_CANVAS }
        val shift = if (onlineSources.isNotEmpty()) preferredSourceIndex % onlineSources.size else 0
        val ordered = onlineSources.drop(shift) + onlineSources.take(shift)

        val failures = mutableListOf<String>()
        for ((attemptIdx, source) in ordered.withIndex()) {
            val center = MapTileMath.latLonToTile(lat, lon, zoom, source.usesEllipsoidalMercator)
            val maxIdx = (1 shl center.zoom) - 1
            val (centerBmp, reason) = fetchVerifiedTile(source, center.zoom, center.x, center.y, allowOnline = true, cfg = cfg)
            if (centerBmp == null) {
                failures += "${source.id}: ${reason ?: "err"}"
                continue
            }
            val map = LinkedHashMap<Pair<Int, Int>, ImageBitmap>(9)
            map[0 to 0] = centerBmp
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val tx = (center.x + dx).coerceIn(0, maxIdx)
                    val ty = (center.y + dy).coerceIn(0, maxIdx)
                    val (bmp, _) = fetchVerifiedTile(source, center.zoom, tx, ty, allowOnline = true, cfg = cfg)
                    if (bmp != null) map[dx to dy] = bmp
                }
            }
            val health = if (attemptIdx == 0 && source == chain.first()) {
                MapTileHealth.HEALTHY_PRIMARY
            } else {
                MapTileHealth.FALLBACK_ALTERNATIVE
            }
            return@withContext MapTileGridResult(
                centerTile = center,
                centerLat = lat,
                centerLon = lon,
                tiles = map,
                activeSource = source,
                health = health,
                diagnosticNote = failures.takeIf { it.isNotEmpty() }?.joinToString("; ")
            )
        }

        // All online providers failed -> fallback to local offline disk/MBTiles cache if available
        val offlineFallback = loadOfflineGrid(defaultCenter, cfg)
        if (offlineFallback.isNotEmpty()) {
            return@withContext MapTileGridResult(
                centerTile = defaultCenter,
                centerLat = lat,
                centerLon = lon,
                tiles = offlineFallback,
                activeSource = MapTileSource.OFFLINE_CANVAS,
                health = MapTileHealth.FALLBACK_ALTERNATIVE,
                diagnosticNote = (failures + "offline-disk-cache").joinToString("; ")
            )
        }

        MapTileGridResult(
            centerTile = defaultCenter,
            centerLat = lat,
            centerLon = lon,
            tiles = emptyMap(),
            activeSource = MapTileSource.OFFLINE_CANVAS,
            health = MapTileHealth.OFFLINE_TACTICAL,
            diagnosticNote = failures.takeIf { it.isNotEmpty() }?.joinToString("; ")
        )
    }

    private fun loadOfflineGrid(center: SlippyTileCoord, cfg: OfflineStorageConfig): Map<Pair<Int, Int>, ImageBitmap> {
        val store = diskStore ?: return emptyMap()
        val maxIdx = (1 shl center.zoom) - 1
        val out = LinkedHashMap<Pair<Int, Int>, ImageBitmap>(9)
        for (dy in -1..1) {
            for (dx in -1..1) {
                val tx = (center.x + dx).coerceIn(0, maxIdx)
                val ty = (center.y + dy).coerceIn(0, maxIdx)
                val raw = store.readAnyCachedTile(center.zoom, tx, ty, cfg.mapCacheTtlMs) ?: continue
                val bmp = decodeHealthyBitmap(raw) ?: continue
                out[dx to dy] = bmp
            }
        }
        return out
    }

    private fun fetchVerifiedTile(
        source: MapTileSource,
        zoom: Int,
        x: Int,
        y: Int,
        allowOnline: Boolean,
        cfg: OfflineStorageConfig
    ): Pair<ImageBitmap?, String?> {
        val key = "${source.id}/$zoom/$x/$y"
        cache.get(key)?.let { return it to null }

        val store = diskStore
        if (store != null) {
            // 1. Check imported offline MBTiles first (instant & 100% offline)
            store.readMbtilesTile(zoom, x, y)?.let { mbBytes ->
                decodeHealthyBitmap(mbBytes)?.let { image ->
                    cache.put(key, image)
                    return image to null
                }
            }
            // 2. Check persistent disk tile cache
            if (cfg.mapDiskCacheEnabled) {
                store.readDiskTile(source.id, zoom, x, y, cfg.mapCacheTtlMs)?.let { diskBytes ->
                    decodeHealthyBitmap(diskBytes)?.let { image ->
                        cache.put(key, image)
                        return image to null
                    }
                }
            }
        }

        if (!allowOnline) return null to "offline"
        val urlStr = source.tileUrl(zoom, x, y) ?: return null to "no-url"
        val (bytes, err) = downloadBounded(urlStr, source)
        if (bytes == null) return null to err
        val image = decodeHealthyBitmap(bytes) ?: return null to "decode-or-blank"
        cache.put(key, image)
        if (store != null && cfg.mapDiskCacheEnabled) {
            store.writeDiskTile(source.id, zoom, x, y, bytes, cfg.mapCacheMaxBytes)
        }
        return image to null
    }

    private fun decodeHealthyBitmap(bytes: ByteArray): ImageBitmap? {
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return null
        if (!isBitmapHealthy(bitmap)) {
            bitmap.recycle()
            return null
        }
        return bitmap.asImageBitmap()
    }

    private fun isBitmapHealthy(bitmap: Bitmap): Boolean {
        if (bitmap.width < 64 || bitmap.height < 64) return false
        val samples = IntArray(16)
        var idx = 0
        for (ry in 1..4) {
            val py = (bitmap.height * ry / 5).coerceIn(0, bitmap.height - 1)
            for (rx in 1..4) {
                val px = (bitmap.width * rx / 5).coerceIn(0, bitmap.width - 1)
                samples[idx++] = bitmap.getPixel(px, py)
            }
        }
        return MapTileMath.isTileSampleHealthy(bitmap.width, bitmap.height, samples)
    }

    internal fun isAllowedTileUrl(urlStr: String): Boolean {
        val parsed = runCatching { URL(urlStr) }.getOrNull() ?: return false
        return parsed.protocol.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
    }

    private fun downloadBounded(urlStr: String, source: MapTileSource): Pair<ByteArray?, String?> {
        if (!isAllowedTileUrl(urlStr)) return null to "disallowed-url"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 5_000
                readTimeout = 5_000
                val ua = when (source) {
                    MapTileSource.OSM_STANDARD -> "Sentinel/${BuildConfig.VERSION_NAME} (+https://github.com/fghjkl567/sentinel-android)"
                    else -> "Mozilla/5.0 (Linux; Android 14) Sentinel/${BuildConfig.VERSION_NAME}"
                }
                setRequestProperty("User-Agent", ua)
                if (source == MapTileSource.OSM_STANDARD) {
                    setRequestProperty("Referer", "https://github.com/fghjkl567/sentinel-android")
                }
                setRequestProperty("Accept", "image/png,image/webp,image/*")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                runCatching { conn.errorStream?.close() }
                return null to "HTTP $code"
            }
            val ctype = conn.contentType.orEmpty()
            if (ctype.isNotBlank() && !ctype.startsWith("image/", ignoreCase = true)) {
                return null to "non-image:$ctype"
            }
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_TILE_BYTES) return null to "too-large"
                    out.write(buf, 0, read)
                }
                out.toByteArray() to null
            }
        } catch (e: Throwable) {
            null to (e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }
}
