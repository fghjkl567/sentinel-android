package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLockStoreTest {
    private val keys = SoftwareKeys()
    private lateinit var context: Context
    private lateinit var store: AppLockStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        store = AppLockStore(context, keys)
    }

    @Test
    fun configureAndVerifyPinClearsMutableInput() {
        val configuredPin = "123456".toCharArray()

        assertTrue(store.configure(configuredPin))
        assertTrue(configuredPin.all { it == '\u0000' })
        assertTrue(store.isEnabled)

        val submittedPin = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.Success, store.verify(submittedPin))
        assertTrue(submittedPin.all { it == '\u0000' })
    }

    @Test
    fun invalidPinDoesNotEnableLock() {
        val invalidPin = "12a456".toCharArray()

        assertFalse(store.configure(invalidPin))
        assertTrue(invalidPin.all { it == '\u0000' })
        assertFalse(store.isEnabled)
    }

    @Test
    fun wrongPinIsRejectedAndAttemptsBecomeRateLimited() {
        assertTrue(store.configure("123456".toCharArray()))

        repeat(3) {
            assertEquals(
                AppLockStore.VerifyResult.Invalid,
                store.verify("000000".toCharArray())
            )
        }

        val limited = store.verify("123456".toCharArray())
        assertTrue(limited is AppLockStore.VerifyResult.RateLimited)
    }

    @Test
    fun slowVerificationCannotConsumeTheRetryDelay() {
        assertTrue(store.configure("123456".toCharArray()))
        val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putInt("failures", 2).commit())
        var time = 1_000L
        val slow = AppLockStore(context, keys) { time.also { time = 6_000L } }
        assertEquals(AppLockStore.VerifyResult.Invalid, slow.verify("000000".toCharArray()))

        val recreated = AppLockStore(context, keys) { time }
        assertEquals(AppLockStore.VerifyResult.RateLimited(2_000L), recreated.verify("123456".toCharArray()))
        time = 7_999L
        assertEquals(AppLockStore.VerifyResult.RateLimited(1L), recreated.verify("123456".toCharArray()))
        time = 8_000L
        assertEquals(AppLockStore.VerifyResult.Success, recreated.verify("123456".toCharArray()))
    }

    @Test
    fun malformedStoredSaltFailsClosed() {
        assertTrue(store.configure("123456".toCharArray()))
        context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
            .edit()
            .putString("salt", "00")
            .commit()

        assertEquals(
            AppLockStore.VerifyResult.StorageError,
            store.verify("123456".toCharArray())
        )
    }

    @Test
    fun malformedStoredVerifierFailsClosed() {
        assertTrue(store.configure("123456".toCharArray()))
        context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
            .edit()
            .putString("verifier", "00")
            .commit()

        assertEquals(
            AppLockStore.VerifyResult.StorageError,
            store.verify("123456".toCharArray())
        )
    }

    @Test
    fun successfulVerificationResetsFailureCounter() {
        assertTrue(store.configure("123456".toCharArray()))
        repeat(2) {
            assertEquals(
                AppLockStore.VerifyResult.Invalid,
                store.verify("000000".toCharArray())
            )
        }

        assertEquals(
            AppLockStore.VerifyResult.Success,
            store.verify("123456".toCharArray())
        )
        assertEquals(
            AppLockStore.VerifyResult.Invalid,
            store.verify("000000".toCharArray())
        )
    }

    @Test
    fun manualLockSurvivesRecreationWithAutoLockDisabled() {
        assertTrue(store.configure("123456".toCharArray()))
        store.setAutoLockEnabled(false)
        assertFalse(store.shouldLockOnLaunch)
        assertTrue(store.markManuallyLocked())

        val recreated = AppLockStore(context, keys)
        assertTrue(recreated.shouldLockOnLaunch)
        assertEquals(AppLockStore.VerifyResult.Invalid, recreated.verify("000000".toCharArray()))
        assertTrue(AppLockStore(context, keys).shouldLockOnLaunch)
        assertEquals(AppLockStore.VerifyResult.Success, recreated.verify("123456".toCharArray()))
        assertFalse(AppLockStore(context, keys).shouldLockOnLaunch)
    }

    @Test
    fun clockRollbackExpiresGracePeriod() {
        val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("enabled", true)
            .putLong("backgrounded_at_ms", System.currentTimeMillis() + 120_000L).commit()
        assertTrue(store.shouldLockOnLaunch)
        store.setAutoLockTimeoutMs(0)
        assertTrue(store.shouldLockOnLaunch)
        store.setAutoLockTimeoutMs(60_000)
        store.markBackgrounded()
        assertFalse(store.shouldLockOnLaunch)
        store.clearBackgroundTimestamp()
        assertTrue(store.shouldLockOnLaunch)
    }
}
