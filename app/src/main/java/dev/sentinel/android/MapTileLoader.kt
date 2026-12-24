package dev.sentinel.android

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
 * RAM-only slippy-map tile fetcher bound to the selected MapProvider (OSM/Carto, Google, Yandex)
 * with automatic bitmap health verification and fallback to Esri / Carto / Offline Tactical Canvas.
 * Never persists tiles to disk; cleared immediately on lock.
 */
internal object MapTileLoader {
    private const val MAX_TILE_BYTES = 512 * 1024
    private val cache = object : LruCache<String, ImageBitmap>(48) {}

    fun clearCache() {
        cache.evictAll()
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
        val defaultCenter = MapTileMath.latLonToTile(lat, lon, zoom)
        val offlineOnly = BuildConfig.OFFLINE_ONLY || !onlineAllowed
        val chain = MapTileMath.fallbackChain(darkTheme = darkTheme, offlineOnly = offlineOnly, provider = provider)
        if (offlineOnly || chain.first() == MapTileSource.OFFLINE_CANVAS) {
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
            val (centerBmp, reason) = fetchVerifiedTile(source, center.zoom, center.x, center.y)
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
                    val (bmp, _) = fetchVerifiedTile(source, center.zoom, tx, ty)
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

    private fun fetchVerifiedTile(source: MapTileSource, zoom: Int, x: Int, y: Int): Pair<ImageBitmap?, String?> {
        val key = "${source.id}/$zoom/$x/$y"
        cache.get(key)?.let { return it to null }
        val urlStr = source.tileUrl(zoom, x, y) ?: return null to "no-url"
        val (bytes, err) = downloadBounded(urlStr, source)
        if (bytes == null) return null to err
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            ?: return null to "decode-fail"
        if (!isBitmapHealthy(bitmap)) {
            bitmap.recycle()
            return null to "blank-tile"
        }
        val image = bitmap.asImageBitmap()
        cache.put(key, image)
        return image to null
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

    private fun downloadBounded(urlStr: String, source: MapTileSource): Pair<ByteArray?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 5_000
                readTimeout = 5_000
                val ua = when (source) {
                    MapTileSource.OSM_STANDARD -> "SentinelAndroid/0.3.5 (+https://github.com/fghjkl567/sentinel-android)"
                    else -> "Mozilla/5.0 (Linux; Android 14) SentinelAndroid/0.3.5"
                }
                setRequestProperty("User-Agent", ua)
                if (source == MapTileSource.OSM_STANDARD) {
                    setRequestProperty("Referer", "https://github.com/fghjkl567/sentinel-android")
                }
                setRequestProperty("Accept", "image/png,image/webp,image/*")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) return null to "HTTP $code"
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
