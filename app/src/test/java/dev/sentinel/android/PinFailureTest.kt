package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith

import org.junit.Assert.*
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinFailureTest {
    private val keys = SoftwareKeys()

    private val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private val prefs = context.getSharedPreferences("sentinel_lock", android.content.Context.MODE_PRIVATE)

    @org.junit.After
    fun cleanup() { prefs.edit().clear().commit() }

    @Test
    fun malformedPreferenceFailsClosedAndWipesPin() {
        prefs.edit().clear().putBoolean("enabled", true).putInt("salt", 42).commit()
        val pin = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.StorageError, AppLockStore(context, keys).verify(pin))
        assertTrue(pin.all { it == '\u0000' })
    }

    @Test
    fun verifyingWithoutKeyDoesNotProvisionAReplacement() {
        prefs.edit().clear().putBoolean("enabled", true).putString("salt", "00".repeat(16))
            .putString("verifier", "00".repeat(32)).commit()
        assertEquals(AppLockStore.VerifyResult.StorageError, AppLockStore(context, keys).verify("123456".toCharArray()))
        assertFalse(keys.contains(KeySlot.LOCK_VERIFIER))
        assertFalse(prefs.contains("failures"))
    }
}
