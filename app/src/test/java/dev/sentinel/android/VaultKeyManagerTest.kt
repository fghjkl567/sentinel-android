package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultKeyManagerTest {
    private val keys = SoftwareKeys()
    private lateinit var context: Context
    private lateinit var manager: VaultKeyManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = VaultKeyManager(context, keys)
        manager.destroy()
    }

    @After
    fun tearDown() {
        manager.destroy()
    }

    @Test
    fun pinWrapCanBeUnlockedAndSessionCloses() {
        val setupPin = "123456".toCharArray()
        assertTrue(manager.initialize(setupPin))
        assertTrue(setupPin.all { it == '\u0000' })

        val session = manager.unlock("123456".toCharArray())
        val first = session.copyKeyMaterial()
        val second = manager.unlock("123456".toCharArray()).use { it.copyKeyMaterial() }
        assertEquals(32, first.size)
        assertArrayEquals(first, second)

        session.close()
        assertTrue(session.isClosed())
        assertThrows(IllegalStateException::class.java) { session.copyKeyMaterial() }
        first.fill(0)
        second.fill(0)
    }

    @Test
    fun wrongPinCannotUnwrapDataKey() {
        assertTrue(manager.initialize("123456".toCharArray()))
        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("654321".toCharArray())
        }
    }

    @Test
    fun malformedWrappedKeyMetadataFailsClosed() {
        assertTrue(manager.initialize("123456".toCharArray()))
        context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE)
            .edit().putString("wrapped_key", "00").commit()

        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("123456".toCharArray())
        }
    }

    @Test
    fun missingKeystorePepperFailsClosedWithoutRecreatingIt() {
        assertTrue(manager.initialize("123456".toCharArray()))
        keys.delete(KeySlot.VAULT_PEPPER)

        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("123456".toCharArray())
        }
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
    }

    @Test
    fun markerBlocksReopenAndReEnrollmentButAllowsRepeatedRevocation() {
        assertTrue(manager.initialize("123456".toCharArray()))
        val marker = File(context.noBackupFilesDir, "sentinel-vault-destroyed")
        try {
            assertTrue(marker.createNewFile()) // Even an empty marker must fail closed.
            val reopened = VaultKeyManager(context, keys)
            val unlockPin = "123456".toCharArray()
            assertThrows(GeneralSecurityException::class.java) { reopened.unlock(unlockPin) }
            assertTrue(unlockPin.all { it == '\u0000' })
            assertTrue(reopened.destroy())
            assertTrue(reopened.destroy())
            val setupPin = "123456".toCharArray()
            assertThrows(GeneralSecurityException::class.java) { manager.initialize(setupPin) }
            assertTrue(setupPin.all { it == '\u0000' })
            assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
            assertTrue(marker.exists())
        } finally {
            marker.delete()
        }
    }

    @Test
    fun wrappedKeyCannotBeInitializedTwice() {
        assertTrue(manager.initialize("123456".toCharArray()))
        assertThrows(GeneralSecurityException::class.java) {
            manager.initialize("123456".toCharArray())
        }
    }

    @Test
    fun invalidPinIsWipedAndRejected() {
        val invalid = "12a456".toCharArray()
        assertFalse(manager.initialize(invalid))
        assertTrue(invalid.all { it == '\u0000' })
    }
}
