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
}
