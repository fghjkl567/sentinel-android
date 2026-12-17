package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class PinFailureTest {

    private val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private val prefs = context.getSharedPreferences("sentinel_lock", android.content.Context.MODE_PRIVATE)

    @org.junit.After
    fun cleanup() { prefs.edit().clear().commit() }

    @Test
    fun malformedPreferenceFailsClosedAndWipesPin() {
        prefs.edit().clear().putBoolean("enabled", true).putInt("salt", 42).commit()
        val pin = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.StorageError, AppLockStore(context).verify(pin))
        assertTrue(pin.all { it == '\u0000' })
    }

    @Test
    fun verifyingWithoutKeyDoesNotProvisionAReplacement() {
        val alias = "sentinel.app-lock.hmac.v1"
        val keys = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        keys.deleteEntry(alias)
        prefs.edit().clear().putBoolean("enabled", true).putString("salt", "00".repeat(16))
            .putString("verifier", "00".repeat(32)).commit()
        assertEquals(AppLockStore.VerifyResult.StorageError, AppLockStore(context).verify("123456".toCharArray()))
        assertFalse(keys.containsAlias(alias))
        assertFalse(prefs.contains("failures"))
    }
}
