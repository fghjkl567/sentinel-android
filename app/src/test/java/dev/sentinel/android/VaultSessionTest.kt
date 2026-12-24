package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class VaultSessionTest {
    @Test fun sessionOwnsItsKeyAndReturnsIndependentCopies() {
        val original = ByteArray(32) { it.toByte() }
        val input = original.copyOf()
        VaultKeyManager.VaultSession(input).use { session ->
            input.fill(0)
            val copy = session.copyKeyMaterial()
            assertArrayEquals(original, copy)
            copy.fill(0)
            assertArrayEquals(original, session.copyKeyMaterial())
        }
    }

    @Test fun closeIsIdempotentAndPreventsFurtherReads() {
        val session = VaultKeyManager.VaultSession(ByteArray(32))
        assertFalse(session.isClosed())
        session.close()
        session.close()
        assertTrue(session.isClosed())
        assertThrows(IllegalStateException::class.java) { session.copyKeyMaterial() }
    }

    @Test fun failedOperationClosesOnlyItsOwnSession() {
        val first = VaultKeyManager.VaultSession(ByteArray(32))
        VaultKeyManager.VaultSession(ByteArray(32)).use { second ->
            assertThrows(java.io.IOException::class.java) {
                first.use { throw java.io.IOException("Interrupted write") }
            }
            assertTrue(first.isClosed())
            assertFalse(second.isClosed())
        }
    }
}
