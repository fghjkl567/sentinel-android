package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class OpenCellIdLimitsTest {
    @Test
    fun acceptsExactByteLimitAndDecodesUtf8() {
        val bytes = "сота".toByteArray(Charsets.UTF_8)
        assertEquals("сота", OpenCellIdLimits.readUtf8(ByteArrayInputStream(bytes), bytes.size))
    }

    @Test
    fun rejectsResponseBeyondByteLimit() {
        assertThrows(IOException::class.java) {
            OpenCellIdLimits.readUtf8(ByteArrayInputStream(ByteArray(9)), 8)
        }
    }

    @Test
    fun cacheEvictsLeastRecentlyUsedEntry() {
        val cache = OpenCellIdLimits.newCache<String, Int>(2)
        cache["a"] = 1
        cache["b"] = 2
        assertEquals(1, cache["a"])
        cache["c"] = 3
        assertNull(cache["b"])
        assertEquals(2, cache.size)
        assertEquals(1, cache["a"])
        assertEquals(3, cache["c"])
    }

    @Test
    fun cacheExpiresEntriesPastTtlAndClockSkew() {
        val cache = OpenCellIdLimits.newCache<String, OpenCellIdLimits.CacheEntry<String>>(2)
        cache["k"] = OpenCellIdLimits.CacheEntry("v", storedAtMs = 10_000L)
        assertEquals("v", OpenCellIdLimits.getFresh(cache, "k", nowMs = 10_000L, ttlMs = 5_000L))
        assertEquals("v", OpenCellIdLimits.getFresh(cache, "k", nowMs = 14_999L, ttlMs = 5_000L))
        assertNull(OpenCellIdLimits.getFresh(cache, "k", nowMs = 15_000L, ttlMs = 5_000L))
        assertNull(cache["k"])

        cache["skew"] = OpenCellIdLimits.CacheEntry("v2", storedAtMs = 20_000L)
        assertNull(OpenCellIdLimits.getFresh(cache, "skew", nowMs = 19_000L, ttlMs = 5_000L))
        assertNull(cache["skew"])
    }

    @Test
    fun computeAreaBboxProducesBoundedSquareAndRejectsInvalidCoords() {
        val bbox = OpenCellIdLimits.computeAreaBbox(55.7558, 37.6173, halfSideMeters = 850.0)
        org.junit.Assert.assertNotNull(bbox)
        val parts = bbox!!.split(",").map { it.toDouble() }
        assertEquals(4, parts.size)
        org.junit.Assert.assertTrue(parts[0] < 55.7558 && parts[2] > 55.7558)
        org.junit.Assert.assertTrue(parts[1] < 37.6173 && parts[3] > 37.6173)
        // Clamped max half-side (900 m) keeps height < 0.02 deg (~1.8 km)
        val extreme = OpenCellIdLimits.computeAreaBbox(55.7558, 37.6173, halfSideMeters = 50_000.0)!!
            .split(",").map { it.toDouble() }
        org.junit.Assert.assertTrue((extreme[2] - extreme[0]) < 0.02)

        assertNull(OpenCellIdLimits.computeAreaBbox(0.0, 0.0))
        assertNull(OpenCellIdLimits.computeAreaBbox(Double.NaN, 37.0))
        assertNull(OpenCellIdLimits.computeAreaBbox(89.0, 37.0))
    }
}
