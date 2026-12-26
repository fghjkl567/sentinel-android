package dev.sentinel.android

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinDisableUnbindTest {

    @Test
    fun unbindPinJournalToKeystorePreservesEntriesAndAllowsDisablingPin() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val keys = SoftwareKeys()
        val lock = AppLockStore(context, keys)
        val duressGuest = DuressAndGuestPinStore(context, keys, lock)
        val baseLogger = EventLogger(context, keys)

        assertTrue(lock.configure("123456".toCharArray()))
        baseLogger.append("AUDIO", "Before PIN enrollment")
        baseLogger.enrollPinJournal("123456".toCharArray()).use { pinLogger ->
            pinLogger.append("CELL", "Recorded under PIN vault")
        }
        assertTrue(duressGuest.configureGuestPin("123456".toCharArray(), "654321".toCharArray(), "654321".toCharArray()))
        assertTrue(duressGuest.isGuestConfigured)
        assertTrue(baseLogger.requiresPin())
        assertFalse(lock.canDisable())

        // Wrong PIN fails closed without touching PIN-bound vault or metadata
        var wrongFailed = false
        try {
            baseLogger.unbindPinJournalToKeystore("999999".toCharArray())
        } catch (_: GeneralSecurityException) {
            wrongFailed = true
        }
        assertTrue(wrongFailed)
        assertTrue(baseLogger.requiresPin())

        // Correct PIN re-encrypts journal back to Android Keystore with read-back verification
        baseLogger.unbindPinJournalToKeystore("123456".toCharArray())
        assertFalse(baseLogger.requiresPin())
        assertFalse(VaultKeyManager(context, keys).hasWrappingMetadata())
        assertTrue(lock.canDisable())

        // Now disabling PIN succeeds and secondary PINs can be cleared cleanly
        assertEquals(AppLockStore.VerifyResult.Success, lock.disablePin("123456".toCharArray()))
        assertFalse(lock.isEnabled)
        assertTrue(duressGuest.clearSecondaryPinsAfterPrimaryRemoved())
        assertFalse(duressGuest.isGuestConfigured)

        // All journal entries written before and during PIN mode remain intact in Keystore vault
        val restored = baseLogger.snapshot()
        assertEquals(2, restored.size)
        assertEquals("Before PIN enrollment", restored[0].message)
        assertEquals("Recorded under PIN vault", restored[1].message)

        // Calling unbind again when already in Keystore mode is a safe no-op
        baseLogger.unbindPinJournalToKeystore("123456".toCharArray())
        assertEquals(2, baseLogger.snapshot().size)
    }
}
