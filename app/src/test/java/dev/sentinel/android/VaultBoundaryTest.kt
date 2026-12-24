package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultBoundaryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val keys = SoftwareKeys()
    private val legacy = EncryptedVaultStore(context, keys)
    private val pin = PinEncryptedVaultStore(context)
    private val manager = VaultKeyManager(context, keys)
    private val lock = AppLockStore(context, keys)
    private fun file(name: String) = File(context.noBackupFilesDir, name)

    @Test fun emptyLegacyMigrationStaysPendingWithoutCreatingKeys() {
        VaultKeyManager.VaultSession(ByteArray(32)).use { session ->
            val migration = VaultMigrationCoordinator(context, legacy, pin)
            assertThrows(IOException::class.java) { migration.migrateToPin(session) }
            assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, migration.currentState(session))
            assertFalse(legacy.hasKey())
            assertFalse(pin.containsCiphertext())
        }
    }

    @Test fun missingLegacyKeyDoesNotProvisionAReplacement() {
        legacy.write(byteArrayOf(1))
        keys.delete(KeySlot.JOURNAL)
        assertThrows(GeneralSecurityException::class.java) { legacy.read() }
        assertFalse(legacy.hasKey())
        assertTrue(legacy.containsCiphertext())
    }

    @Test fun bothReadersRejectMalformedEnvelopesBeforeDecryption() {
        fun verify(file: File, read: () -> ByteArray?) {
            val valid = file.readBytes()
            for (index in listOf(0, 4, 5)) {
                file.writeBytes(valid.copyOf().apply { this[index] = 0 })
                assertThrows(IOException::class.java) { read() }
            }
            for (length in listOf(-1, 15, 16, Int.MAX_VALUE)) {
                file.writeBytes(valid.copyOf().also { ByteBuffer.wrap(it).putInt(18, length) })
                assertThrows(IOException::class.java) { read() }
            }
            file.writeBytes(valid)
            assertArrayEquals(byteArrayOf(42), read())
        }
        legacy.write(byteArrayOf(42))
        verify(file("sentinel-vault.bin"), legacy::read)
        VaultKeyManager.VaultSession(ByteArray(32)).use { session ->
            pin.write(byteArrayOf(42), session)
            verify(file("sentinel-vault-pin-session.bin")) { pin.read(session) }
        }
    }

    @Test fun payloadAndSessionLimitsAreCheckedBeforeWriting() {
        val oversized = ByteArray(8 * 1024 * 1024 + 1)
        assertThrows(IllegalArgumentException::class.java) { legacy.write(oversized) }
        VaultKeyManager.VaultSession(ByteArray(31)).use { invalid ->
            assertThrows(IllegalArgumentException::class.java) { pin.write(oversized, invalid) }
            assertThrows(GeneralSecurityException::class.java) { pin.write(byteArrayOf(1), invalid) }
            assertFalse(pin.containsCiphertext())
            VaultKeyManager.VaultSession(ByteArray(32)).use { pin.write(byteArrayOf(1), it) }
            assertThrows(GeneralSecurityException::class.java) { pin.read(invalid) }
        }
        assertFalse(legacy.containsCiphertext())
    }

    @Test fun invalidPinAndMissingMetadataWipeInputWithoutProvisioning() {
        for (value in listOf("", "12345", "1234567890123", "12345x")) {
            val code = value.toCharArray()
            assertFalse(manager.initialize(code))
            assertArrayEquals(CharArray(value.length), code)
            assertFalse(lock.configure(value.toCharArray()))
            assertThrows(GeneralSecurityException::class.java) { manager.unlock(value.toCharArray()) }
        }
        assertEquals(AppLockStore.VerifyResult.NotConfigured, lock.verify("123456".toCharArray()))
        val code = "123456".toCharArray()
        assertThrows(GeneralSecurityException::class.java) { manager.unlock(code) }
        assertArrayEquals(CharArray(6), code)
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
    }

    @Test fun malformedWrappingFieldsDoNotReplacePepperOrResetVault() {
        assertTrue(manager.initialize("123456".toCharArray()))
        val secret = keys.read(KeySlot.VAULT_PEPPER)
        val prefs = context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE)
        for (field in listOf("salt", "nonce", "wrapped_key")) {
            val saved = requireNotNull(prefs.getString(field, null))
            for (bad in listOf(null, "00", "z".repeat(saved.length))) {
                prefs.edit().putString(field, bad).commit()
                assertThrows(GeneralSecurityException::class.java) { manager.unlock("123456".toCharArray()) }
                assertSame(secret, keys.read(KeySlot.VAULT_PEPPER))
                assertThrows(GeneralSecurityException::class.java) { manager.initialize("123456".toCharArray()) }
            }
            prefs.edit().putString(field, saved).commit()
        }
        manager.unlock("123456".toCharArray()).close()
    }

    @Test fun lockSettingsAndRetryScheduleSurviveReopen() {
        assertFalse(lock.shouldLockOnLaunch)
        assertTrue(lock.stopMicOnBackground)
        lock.setStopMicOnBackground(false)
        assertFalse(AppLockStore(context, keys).stopMicOnBackground)
        assertThrows(IllegalArgumentException::class.java) { lock.setAutoLockTimeoutMs(42) }
        assertTrue(lock.configure("123456".toCharArray()))
        val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
        for ((previous, seconds) in listOf(2 to 2, 4 to 10, 7 to 30, 11 to 60)) {
            prefs.edit().putInt("failures", previous).putLong("next_allowed", 0).commit()
            val current = AppLockStore(context, keys) { 10_000L }
            assertEquals(AppLockStore.VerifyResult.Invalid, current.verify("654321".toCharArray()))
            val reopened = AppLockStore(context, keys) { 10_001L }
            assertEquals(AppLockStore.VerifyResult.RateLimited(seconds * 1000L - 1),
                reopened.verify("123456".toCharArray()))
        }
    }

    @Test fun invalidKdfParametersAreRejectedByBothEntryPoints() {
        val password = "test".toCharArray()
        val salt = byteArrayOf(1)
        for ((iterations, length) in listOf(0 to 32, 1 to 0, -1 to 1, 1 to -1)) {
            assertThrows(IllegalArgumentException::class.java) {
                Pbkdf2HmacSha256.derive(password, salt, iterations, length)
            }
            assertThrows(IllegalArgumentException::class.java) {
                Pbkdf2HmacSha256.derivePortable(password, salt, iterations, length)
            }
        }
    }

    @Test fun incompleteLockPreferencesRejectPinBeforeUsingKeys() {
        val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
        for (field in listOf("salt", "verifier")) {
            for (value in listOf(null, "0", "zz", "aa".repeat(33))) {
                prefs.edit().putBoolean("enabled", true).putString("salt", "00".repeat(16))
                    .putString("verifier", "00".repeat(32)).putString(field, value).commit()
                val code = "123456".toCharArray()
                assertEquals(AppLockStore.VerifyResult.StorageError, lock.verify(code))
                assertArrayEquals(CharArray(code.size), code)
                assertFalse(keys.contains(KeySlot.LOCK_VERIFIER))
            }
        }
    }

    @Test fun wrappedKeyAlonePreventsInitialization() {
        context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE)
            .edit().putString("wrapped_key", "00").commit()
        assertThrows(GeneralSecurityException::class.java) { manager.initialize("123456".toCharArray()) }
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
    }

    @Test fun existingPepperIsReusedByInitialization() {
        val existing = keys.create(KeySlot.VAULT_PEPPER)
        assertTrue(manager.initialize("123456".toCharArray()))
        assertSame(existing, keys.read(KeySlot.VAULT_PEPPER))
        manager.unlock("123456".toCharArray()).close()
    }

    @Test fun oversizedEnvelopesAreRejectedBeforeParsing() {
        for (name in listOf("sentinel-vault.bin", "sentinel-vault-pin-session.bin")) {
            java.io.RandomAccessFile(file(name), "rw").use { it.setLength(9L * 1024 * 1024) }
        }
        assertThrows(IOException::class.java) { legacy.read() }
        VaultKeyManager.VaultSession(ByteArray(32)).use { key ->
            assertThrows(IOException::class.java) { pin.read(key) }
        }
    }
}
