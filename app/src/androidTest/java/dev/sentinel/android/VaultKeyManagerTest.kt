package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.GeneralSecurityException
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class VaultKeyManagerTest {
    private lateinit var context: Context
    private lateinit var manager: VaultKeyManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = VaultKeyManager(context)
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
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            deleteEntry("sentinel.vault.pin-pepper.v1")
        }

        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("123456".toCharArray())
        }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertFalse(keyStore.containsAlias("sentinel.vault.pin-pepper.v1"))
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
