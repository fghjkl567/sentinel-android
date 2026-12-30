package dev.sentinel.android

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Bounds server-controlled data and the in-memory lookup cache. */
object OpenCellIdLimits {
    const val MAX_RESPONSE_BYTES = 64 * 1024
    const val MAX_AREA_RESPONSE_BYTES = 256 * 1024
    const val MAX_CACHE_ENTRIES = 128
    const val MAX_CACHE_TTL_MS = 15 * 60 * 1000L

    /**
     * Computes a bounding box string (`latMin,lonMin,latMax,lonMax`) centered on [centerLat]/[centerLon]
     * that stays safely within OpenCellID's 4 sq km free-tier limit (half-side clamped to 150..900 m).
     */
    fun computeAreaBbox(
        centerLat: Double,
        centerLon: Double,
        halfSideMeters: Double = 850.0
    ): String? {
        if (!centerLat.isFinite() || !centerLon.isFinite() ||
            centerLat !in -85.0..85.0 || centerLon !in -180.0..180.0 ||
            (centerLat == 0.0 && centerLon == 0.0)
        ) {
            return null
        }
        val clamped = halfSideMeters.coerceIn(150.0, 900.0)
        val dLat = clamped / 111_320.0
        val cosLat = kotlin.math.cos(Math.toRadians(centerLat)).coerceAtLeast(0.15)
        val dLon = clamped / (111_320.0 * cosLat)
        val latMin = (centerLat - dLat).coerceAtLeast(-89.9999)
        val latMax = (centerLat + dLat).coerceAtMost(89.9999)
        val lonMin = (centerLon - dLon).coerceAtLeast(-179.9999)
        val lonMax = (centerLon + dLon).coerceAtMost(179.9999)
        return java.util.Locale.US.let { loc ->
            "${"%.6f".format(loc, latMin)},${"%.6f".format(loc, lonMin)},${"%.6f".format(loc, latMax)},${"%.6f".format(loc, lonMax)}"
        }
    }

    data class CacheEntry<V>(val value: V, val storedAtMs: Long)

    fun readUtf8(input: InputStream, maxBytes: Int = MAX_RESPONSE_BYTES): String {
        require(maxBytes > 0)
        val output = ByteArrayOutputStream(minOf(maxBytes, 8192))
        val buffer = ByteArray(4096)
        var remaining = maxBytes
        while (true) {
            // Read at most one byte beyond the limit to distinguish EOF from oversize.
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining.toLong() + 1).toInt())
            if (count < 0) break
            if (count > remaining) throw IOException("OpenCellID response exceeds byte limit")
            output.write(buffer, 0, count)
            remaining -= count
        }
        return output.toByteArray().toString(Charsets.UTF_8)
    }

    /** Access-order LRU; callers must synchronize all access, including reads. */
    fun <K, V> newCache(maxEntries: Int = MAX_CACHE_ENTRIES): MutableMap<K, V> {
        require(maxEntries > 0)
        return object : LinkedHashMap<K, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
                size > maxEntries
        }
    }

    /** Read a cached entry if it is still within TTL (or session-only when ttlMs == null); evict expired or skewed entries. */
    fun <K, V> getFresh(
        cache: MutableMap<K, CacheEntry<V>>,
        key: K,
        nowMs: Long,
        ttlMs: Long? = MAX_CACHE_TTL_MS
    ): V? {
        require(ttlMs == null || ttlMs > 0L)
        val entry = cache[key] ?: return null
        val age = nowMs - entry.storedAtMs
        if (age < 0L || (ttlMs != null && age >= ttlMs)) {
            cache.remove(key)
            return null
        }
        return entry.value
    }
}
