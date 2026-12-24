package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.GeneralSecurityException
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class AndroidKeyStoreIntegrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)

    @Before fun prepare() = cleanup()

    @After fun cleanup() {
        EncryptedVaultStore(context).destroy()
        VaultKeyManager(context).destroy()
        AndroidKeyStoreBridge.delete(KeySlot.LOCK_VERIFIER)
        prefs.edit().clear().commit()
    }

    @Test fun aesSurvivesReopenAndIsRevokedOnDestroy() {
        val data = "test journal".toByteArray()
        EncryptedVaultStore(context).write(data)
        val stored = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = requireNotNull(stored.getKey("sentinel_vault_aes_gcm_v1", null))
        assertEquals("AES", key.algorithm)
        assertNull(key.encoded)
        val reopened = EncryptedVaultStore(context)
        assertArrayEquals(data, reopened.read())
        assertTrue(reopened.destroy())
        assertFalse(stored.containsAlias("sentinel_vault_aes_gcm_v1"))
    }

    @Test fun pepperSurvivesReopenAndIsNeverRecreatedByUnlock() {
        assertTrue(VaultKeyManager(context).initialize("123456".toCharArray()))
        val reopened = VaultKeyManager(context)
        reopened.unlock("123456".toCharArray()).use { assertFalse(it.isClosed()) }
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "sentinel.vault.pin-pepper.v1"
        assertNull(requireNotNull(keys.getKey(alias, null)).encoded)
        keys.deleteEntry(alias)
        assertThrows(GeneralSecurityException::class.java) { reopened.unlock("123456".toCharArray()) }
        assertFalse(keys.containsAlias(alias))
    }

    @Test fun restoredWrappingCannotUseAReplacementKeystoreKey() {
        val manager = VaultKeyManager(context)
        assertTrue(manager.initialize("123456".toCharArray()))
        manager.unlock("123456".toCharArray()).close()
        val metadata = context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE)
        val original = metadata.all
        assertTrue(manager.destroy())
        assertFalse(AndroidKeyStoreBridge.contains(KeySlot.VAULT_PEPPER))

        // Model a stale preferences restore and a fresh key under the old alias.
        val restored = metadata.edit()
        original.forEach { (name, value) ->
            when (value) {
                is Int -> restored.putInt(name, value)
                is String -> restored.putString(name, value)
                else -> error("Unexpected wrapping metadata type")
            }
        }
        assertTrue(restored.commit())
        assertEquals(original, metadata.all)
        AndroidKeyStoreBridge.create(KeySlot.VAULT_PEPPER)
        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            VaultKeyManager(context).unlock("123456".toCharArray()).close()
        }
    }

    @Test fun pinVerifierRequiresItsOriginalHmacKey() {
        assertTrue(AppLockStore(context).configure("123456".toCharArray()))
        val store = AppLockStore(context)
        assertEquals(AppLockStore.VerifyResult.Success, store.verify("123456".toCharArray()))
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "sentinel.app-lock.hmac.v1"
        assertNull(requireNotNull(keys.getKey(alias, null)).encoded)
        keys.deleteEntry(alias)
        assertEquals(AppLockStore.VerifyResult.StorageError, store.verify("123456".toCharArray()))
        assertFalse(keys.containsAlias(alias))
    }
}
