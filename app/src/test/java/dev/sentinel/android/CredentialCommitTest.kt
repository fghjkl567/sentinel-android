package dev.sentinel.android

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CredentialCommitTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val keys = SoftwareKeys()
    private val gate = AppLockStore(context, keys)
    private val logger = EventLogger(context, keys)
    private val success = AppLockStore.VerifyResult.Success
    private fun old() = "123456".toCharArray()
    private fun fresh() = "654321".toCharArray()

    // Android updates the process cache before commit() reports an I/O failure.
    // Capture only synchronous credential commits, not the attempt counter's apply().
    private class Fault(context: Context, val at: Int, val throws: Boolean = false) : ContextWrapper(context) {
        var commits = 0
        var failedFile: String? = null

        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val real = super.getSharedPreferences(name, mode)
            return object : SharedPreferences by real {
                override fun edit(): SharedPreferences.Editor {
                    val target = real.edit()
                    return object : SharedPreferences.Editor by target {
                        override fun commit(): Boolean {
                            if (++commits != at) return target.commit()
                            failedFile = name
                            target.apply()
                            if (throws) throw IOException("Simulated storage failure")
                            return false
                        }
                    }
                }
            }
        }
    }

    @Test fun failedSetupRestoresAllFieldsAndAllowsRetry() {
        val prefs = context.getSharedPreferences(AppLockStore.FILE, Context.MODE_PRIVATE)
        prefs.edit().putLong("next_allowed", 12L).putInt("failures", 1).commit()
        val before = prefs.all
        val pin = old()
        assertFalse(AppLockStore(Fault(context, 1), keys).configure(pin))
        assertTrue(pin.all { it == '\u0000' })
        assertEquals(before, prefs.all)
        assertFalse(gate.isEnabled)
        assertTrue(gate.configure(fresh()))
        assertEquals(success, gate.verify(fresh()))
    }

    @Test fun failedDisableKeepsTheLockAndOriginalVerifier() {
        assertTrue(gate.configure(old()))
        assertTrue(gate.markManuallyLocked())
        val attempted = AppLockStore(Fault(context, 1), keys)
        assertEquals(AppLockStore.VerifyResult.StorageError, attempted.disablePin(old()))
        assertTrue(gate.isEnabled)
        assertTrue(gate.shouldLockOnLaunch)
        assertEquals(success, gate.verify(old()))
    }

    private fun failRotation(index: Int, expectedFile: String, throws: Boolean = false) {
        assertTrue(gate.configure(old()))
        logger.enrollPinJournal(old()).use { it.append("TEST", "retained") }
        assertTrue(gate.markManuallyLocked())
        val fault = Fault(context, index, throws)
        val result = AppLockStore(fault, keys).changePin(old(), fresh(), fresh())
        assertEquals(expectedFile, fault.failedFile)
        assertEquals(AppLockStore.VerifyResult.StorageError, result)
        assertTrue(gate.shouldLockOnLaunch)
        assertEquals(AppLockStore.VerifyResult.Invalid, gate.verify(fresh()))
        assertEquals(success, gate.verify(old()))
        logger.openPinJournal(old()).use { assertEquals("retained", it.snapshot().single().message) }
        assertEquals(success, gate.changePin(old(), fresh(), fresh()))
        assertEquals(success, gate.verify(fresh()))
        logger.openPinJournal(fresh()).use { assertEquals("retained", it.snapshot().single().message) }
    }

    @Test fun copyFailure() = failRotation(1, AppLockStore.FILE)
    @Test fun retirementFailure() = failRotation(2, "sentinel_vault_key_wrap")
    @Test fun replacementFailure() = failRotation(3, AppLockStore.FILE)
    @Test fun replacementException() = failRotation(3, AppLockStore.FILE, throws = true)
}
