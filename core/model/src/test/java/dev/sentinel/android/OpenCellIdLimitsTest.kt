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
}
