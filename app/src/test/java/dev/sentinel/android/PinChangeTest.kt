package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinChangeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val keys = SoftwareKeys()
    private val gate = AppLockStore(context, keys)
    private val manager = VaultKeyManager(context, keys)
    private val logger = EventLogger(context, keys)
    private val success = AppLockStore.VerifyResult.Success
    private fun old() = "123456".toCharArray()
    private fun fresh() = "654321".toCharArray()

    private fun enroll() {
        assertTrue(gate.configure(old()))
        logger.enrollPinJournal(old()).use { it.append("TEST", "preserve") }
    }

    @Test fun rejectionAndRateLimitLeaveOriginalPinIntact() {
        assertTrue(gate.configure(old()))
        assertFalse(gate.configure(fresh()))
        val invalid = AppLockStore.VerifyResult.Invalid
        assertEquals(invalid, gate.changePin(old(), old(), old()))
        assertEquals(invalid, gate.changePin(old(), fresh(), old()))
        repeat(3) { assertEquals(invalid, gate.changePin("000000".toCharArray(), fresh(), fresh())) }
        assertTrue(gate.changePin(old(), fresh(), fresh()) is AppLockStore.VerifyResult.RateLimited)
        assertFalse(manager.hasWrappingMetadata())
    }

    @Test fun appOnlyRotationDoesNotEnrollTheVault() {
        assertTrue(gate.configure(old()))
        val buffers = listOf(old(), fresh(), fresh())
        assertEquals(success, gate.changePin(buffers[0], buffers[1], buffers[2]))
        assertTrue(buffers.all { chars -> chars.all { it == '\u0000' } })
        assertFalse(manager.hasWrappingMetadata())
        assertEquals(AppLockStore.VerifyResult.Invalid, gate.verify(old()))
        assertEquals(success, gate.verify(fresh()))
    }

    @Test fun disableRequiresCurrentPinAndPreservesUnmigratedJournal() {
        assertTrue(gate.configure(old()))
        logger.append("TEST", "retain")
        assertTrue(gate.canDisable())
        assertEquals(AppLockStore.VerifyResult.Invalid, gate.disablePin(fresh()))
        assertTrue(gate.isEnabled)
        val supplied = old()
        assertEquals(success, gate.disablePin(supplied))
        assertTrue(supplied.all { it == '\u0000' })
        assertFalse(AppLockStore(context, keys).isEnabled)
        assertEquals("retain", logger.snapshot().single().message)
        assertTrue(gate.configure(fresh()))
        assertEquals(success, gate.verify(fresh()))
    }

    @Test fun disableIsBlockedEvenBeforeMigrationCompletes() {
        assertTrue(gate.configure(old()))
        assertTrue(manager.initialize(old()))
        assertFalse(gate.canDisable())
        assertEquals(AppLockStore.VerifyResult.StorageError, gate.disablePin(old()))
        logger.enrollPinJournal(old()).close()
        assertEquals(success, gate.changePin(old(), fresh(), fresh()))
        assertFalse(gate.canDisable())
        assertEquals(AppLockStore.VerifyResult.StorageError, gate.disablePin(fresh()))
        assertTrue(gate.isEnabled)
        logger.openPinJournal(fresh()).close()
    }

    @Test fun missingPepperCannotChangeTheVerifier() {
        enroll()
        keys.delete(KeySlot.VAULT_PEPPER)
        assertEquals(AppLockStore.VerifyResult.StorageError, gate.changePin(old(), fresh(), fresh()))
        assertEquals(success, gate.verify(old()))
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
    }

    private class Interrupted : RuntimeException()

    private fun interruptAt(point: AppLockStore.ChangePoint) {
        enroll()
        val payload = File(context.noBackupFilesDir, PinEncryptedVaultStore.VAULT_FILE)
        val original = payload.readBytes()
        val pepper = keys.read(KeySlot.VAULT_PEPPER)
        assertThrows(Interrupted::class.java) {
            gate.changePin(old(), fresh(), fresh()) { if (it == point) throw Interrupted() }
        }
        val committed = point == AppLockStore.ChangePoint.COMMITTED
        val accepted = if (committed) ::fresh else ::old
        val rejected = if (committed) ::old else ::fresh
        val restarted = AppLockStore(context, keys)
        assertEquals(AppLockStore.VerifyResult.Invalid, restarted.verify(rejected()))
        assertThrows(GeneralSecurityException::class.java) {
            VaultKeyManager(context, keys).unlock(rejected()).close()
        }
        assertEquals(success, restarted.verify(accepted()))
        EventLogger(context, keys).openPinJournal(accepted()).use {
            assertEquals("preserve", it.snapshot().single().message)
        }
        assertEquals(success, restarted.changePin(accepted(), rejected(), rejected()))
        assertTrue(restarted.shouldLockOnLaunch)
        assertEquals(success, restarted.verify(rejected()))
        logger.openPinJournal(rejected()).use { assertEquals("preserve", it.snapshot().single().message) }
        assertArrayEquals(original, payload.readBytes())
        assertSame(pepper, keys.read(KeySlot.VAULT_PEPPER))
        assertTrue(context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE).all.isEmpty())
    }

    @Test fun interruptAfterCopy() = interruptAt(AppLockStore.ChangePoint.COPIED)
    @Test fun interruptAfterRetiringLegacyWrapper() = interruptAt(AppLockStore.ChangePoint.RETIRED)
    @Test fun interruptBeforeCommit() = interruptAt(AppLockStore.ChangePoint.PREPARED)
    @Test fun interruptAfterCommit() = interruptAt(AppLockStore.ChangePoint.COMMITTED)
}
