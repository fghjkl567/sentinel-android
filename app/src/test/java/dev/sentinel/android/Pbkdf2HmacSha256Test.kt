package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class Pbkdf2HmacSha256Test {
    @Test
    fun portableFallbackMatchesRfc6070StyleSha256Vector() {
        val derived = Pbkdf2HmacSha256.derivePortable(
            password = "password".toCharArray(),
            salt = "salt".toByteArray(Charsets.UTF_8),
            iterations = 1,
            outputBytes = 32
        )
        val expected = "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b"
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(expected, derived)
        derived.fill(0)
        expected.fill(0)
    }

    @Test
    fun portableFallbackSupportsMultipleIterationsAndBlocks() {
        val first = Pbkdf2HmacSha256.derivePortable(
            "sentinel".toCharArray(), byteArrayOf(1, 2, 3, 4), 2, 64
        )
        val second = Pbkdf2HmacSha256.derivePortable(
            "sentinel".toCharArray(), byteArrayOf(1, 2, 3, 4), 2, 64
        )
        assertEquals(64, first.size)
        assertArrayEquals(first, second)
        first.fill(0)
        second.fill(0)
    }
}
