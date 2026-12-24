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
import java.io.IOException
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultMigrationCoordinatorTest {
    private val keys = SoftwareKeys()
    private lateinit var context: Context
    private lateinit var manager: VaultKeyManager
    private lateinit var legacy: EncryptedVaultStore
    private lateinit var pinStore: PinEncryptedVaultStore
    private lateinit var legacyFile: File
    private lateinit var pinFile: File
    private lateinit var intentFile: File
    private lateinit var manifestFile: File
    private lateinit var marker: File
    private val original = "Sentinel migration payload — preserve exactly".toByteArray()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = VaultKeyManager(context, keys)
        legacy = EncryptedVaultStore(context, keys)
        pinStore = PinEncryptedVaultStore(context)
        legacyFile = File(context.noBackupFilesDir, "sentinel-vault.bin")
        pinFile = File(context.noBackupFilesDir, "sentinel-vault-pin-session.bin")
        manifestFile = File(context.noBackupFilesDir, "sentinel-vault-migration.bin")
        intentFile = File(context.noBackupFilesDir, "sentinel-vault-migration-started.bin")
        marker = File(context.noBackupFilesDir, "sentinel-vault-destroyed")
        legacy.destroy()
        manager.destroy()
        legacyFile.delete()
        pinFile.delete()
        android.util.AtomicFile(manifestFile).delete()
        android.util.AtomicFile(intentFile).delete()
        marker.delete()
        legacy.write(original)
    }

    @After
    fun tearDown() {
        legacy.destroy()
        manager.destroy()
        legacyFile.delete()
        pinFile.delete()
        android.util.AtomicFile(manifestFile).delete()
        android.util.AtomicFile(intentFile).delete()
        marker.delete()
        original.fill(0)
    }

    @Test
    fun migrationVerifiesPinCopyBeforeDestroyingLegacyKey() {
        val coordinator = coordinator()
        manager.initialize("123456".toCharArray())
        manager.unlock("123456".toCharArray()).use { session ->
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator.migrateToPin(session))
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator.currentState(session))
            assertFalse(legacyFile.exists())
            assertTrue(pinFile.exists())
            val restored = pinStore.read(session)
            assertArrayEquals(original, restored)
            restored?.fill(0)
        }
    }

    @Test
    fun interruptionBeforeManifestKeepsLegacyAuthoritativeAndRetryable() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_FIRST_PIN_VERIFICATION)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, coordinator().currentState(session))
            assertTrue(legacyFile.exists())
            assertTrue(pinFile.exists())
            assertEquals(
                VaultMigrationCoordinator.State.PIN_ACTIVE,
                coordinator().migrateToPin(session)
            )
        }
        assertFalse(legacyFile.exists())
    }

    @Test
    fun interruptionAfterManifestRecoversOnlyThroughPinVault() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().currentState(session))
            assertTrue(legacyFile.exists())
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().recover(session))
        }
        assertFalse(legacyFile.exists())
    }

    @Test
    fun interruptionAfterLegacyDestructionRecoversPinVaultWithoutLegacyFallback() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_LEGACY_DESTRUCTION)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            assertFalse(legacyFile.exists())
            assertTrue(pinFile.exists())
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().recover(session))
            val restored = pinStore.read(session)
            assertArrayEquals(original, restored)
            restored?.fill(0)
        }
    }

    @Test
    fun wrongPinAfterManifestDoesNotFallBackOrDeleteLegacyArtifacts() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
        }

        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("654321".toCharArray()).use { coordinator().recover(it) }
        }
        assertTrue(legacyFile.exists())
        assertTrue(pinFile.exists())
    }

    @Test
    fun corruptPinVaultAfterManifestFailsClosedAndPreservesLegacyArtifacts() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
        }
        val bytes = pinFile.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        pinFile.writeBytes(bytes)
        bytes.fill(0)

        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(GeneralSecurityException::class.java) { coordinator().recover(session) }
        }
        assertTrue(legacyFile.exists())
    }

    @Test
    fun missingPepperAfterManifestDoesNotRecreateKeyOrDeleteLegacy() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
        }
        keys.delete(KeySlot.VAULT_PEPPER)

        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("123456".toCharArray())
        }
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
        assertTrue(legacyFile.exists())
        assertTrue(pinFile.exists())
    }

    @Test
    fun incompleteLatchBlocksAccessButCannotAuthorizePinCleanup() {
        manager.initialize("123456".toCharArray())
        manager.unlock("123456".toCharArray()).use { coordinator().migrateToPin(it) }
        assertFalse(VaultMigrationCoordinator.resumePinCleanup(context, keys))
        for (invalid in listOf("", "SENTINEL_DESTROYED", "SENTINEL_DESTROYED_V1!")) {
            marker.writeText(invalid)
            assertFalse(VaultMigrationCoordinator.resumePinCleanup(context, keys))
            assertTrue(keys.contains(KeySlot.VAULT_PEPPER))
            assertTrue(pinFile.exists())
            assertTrue(manifestFile.exists())
        }
    }

    @Test
    fun cleanupRetriesRevocationBeforeDeletingPinFilesAndKeepsLatch() {
        manager.initialize("123456".toCharArray())
        manager.unlock("123456".toCharArray()).use { coordinator().migrateToPin(it) }
        marker.writeText("SENTINEL_DESTROYED_V1")
        val stuck = object : KeyStoreBridge by keys {
            override fun delete(slot: KeySlot) { /* Simulate a provider ignoring deletion. */ }
        }
        assertFalse(VaultMigrationCoordinator.resumePinCleanup(context, stuck))
        assertTrue(manager.hasWrappingMetadata())
        assertTrue(keys.contains(KeySlot.VAULT_PEPPER))
        assertTrue(pinFile.exists())
        assertTrue(manifestFile.exists())

        val interrupted = object : KeyStoreBridge by keys {
            override fun delete(slot: KeySlot) {
                keys.delete(slot)
                throw IOException("Interrupted after Keystore deletion")
            }
        }
        assertThrows(IOException::class.java) {
            VaultMigrationCoordinator.resumePinCleanup(context, interrupted)
        }
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
        assertTrue(pinFile.exists())
        val backup = File(pinFile.path + ".bak")
        val pending = File(manifestFile.path + ".new")
        pinFile.copyTo(backup)
        manifestFile.copyTo(pending)
        repeat(2) { assertTrue(VaultMigrationCoordinator.resumePinCleanup(context, keys)) }
        assertTrue(marker.exists())
        for (file in listOf(pinFile, backup, manifestFile, pending, intentFile)) assertFalse(file.exists())
        assertThrows(GeneralSecurityException::class.java) {
            VaultKeyManager(context, keys).unlock("123456".toCharArray())
        }
    }

    @Test
    fun destructionMarkerBlocksMigrationAndRecovery() {
        manager.initialize("123456".toCharArray())
        manager.unlock("123456".toCharArray()).use { session ->
            marker.writeText("SENTINEL_DESTROYED_V1")
            assertThrows(GeneralSecurityException::class.java) {
                coordinator().migrateToPin(session)
            }
            assertThrows(GeneralSecurityException::class.java) {
                coordinator().recover(session)
            }
        }
        assertTrue(legacyFile.exists())
    }


    @Test
    fun interruptionImmediatelyAfterIntentIsPendingAndCanBeResumed() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_INTENT_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            assertTrue(intentFile.exists())
            assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, coordinator().currentState(session))
            assertThrows(IOException::class.java) { coordinator().recover(session) }
            assertTrue(legacyFile.exists())
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().migrateToPin(session))
        }
        assertFalse(legacyFile.exists())
    }

    @Test
    fun missingManifestAfterIntentNeverFallsBackToLegacy() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            assertTrue(intentFile.exists())
            assertTrue(manifestFile.delete())
            assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, coordinator().currentState(session))
            assertThrows(IOException::class.java) { coordinator().recover(session) }
            assertTrue(legacyFile.exists())
        }
    }

    @Test
    fun modifiedManifestMacFailsClosedAndPreservesLegacy() {
        manager.initialize("123456".toCharArray())
        val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
        }
        val bytes = manifestFile.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        manifestFile.writeBytes(bytes)
        bytes.fill(0)

        manager.unlock("123456".toCharArray()).use { session ->
            assertThrows(GeneralSecurityException::class.java) { coordinator().recover(session) }
        }
        assertTrue(legacyFile.exists())
        assertTrue(pinFile.exists())
    }

    @Test
    fun newManifestUsesDomainSeparatedAuthenticationKey() {
        manager.initialize("123456".toCharArray())
        manager.unlock("123456".toCharArray()).use { session ->
            coordinator().migrateToPin(session)
            val bytes = manifestFile.readBytes()
            assertEquals(3, bytes[4].toInt())
            val body = bytes.copyOfRange(0, 6)
            val key = session.copyKeyMaterial()
            try {
                val mac = javax.crypto.Mac.getInstance("HmacSHA256")
                mac.init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"))
                val directMac = mac.doFinal(body)
                val derived = mac.doFinal("Sentinel/vault/manifest-auth/v3".toByteArray(Charsets.US_ASCII))
                try {
                    mac.init(javax.crypto.spec.SecretKeySpec(derived, "HmacSHA256"))
                    val actual = bytes.copyOfRange(6, bytes.size)
                    assertArrayEquals(mac.doFinal(body), actual)
                    assertFalse(directMac.contentEquals(actual))
                } finally {
                    derived.fill(0)
                    directMac.fill(0)
                }
            } finally {
                key.fill(0)
                bytes.fill(0)
                body.fill(0)
            }
        }
    }

    @Test
    fun authenticatedVersionTwoManifestRemainsReadable() {
        manager.initialize("123456".toCharArray())
        manager.unlock("123456".toCharArray()).use { session ->
            coordinator().migrateToPin(session)
            val body = manifestFile.readBytes().copyOfRange(0, 6)
            body[4] = 2
            val key = session.copyKeyMaterial()
            try {
                val mac = javax.crypto.Mac.getInstance("HmacSHA256")
                mac.init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"))
                manifestFile.writeBytes(body + mac.doFinal(body))
                assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().recover(session))
            } finally {
                key.fill(0)
                body.fill(0)
            }
        }
    }

    private fun coordinator(
        stopAt: VaultMigrationCoordinator.Checkpoint? = null
    ) = VaultMigrationCoordinator(context, legacy, pinStore) { point ->
        if (point == stopAt) throw IOException("Simulated process interruption at $point")
    }

    @Test
    fun recoveryRetainsLegacyWhenVerifiedCopiesDiverge() {
        VaultKeyManager.VaultSession(ByteArray(32) { it.toByte() }).use { session ->
            val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            pinStore.write("different payload".toByteArray(), session)
            assertThrows(IOException::class.java) { coordinator().recover(session) }
            assertArrayEquals(original, legacy.read())
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().currentState(session))
        }
    }

    @Test
    fun cleanRecoveryAndRepeatedMigrationAreIdempotent() {
        VaultKeyManager.VaultSession(ByteArray(32)).use { session ->
            assertEquals(VaultMigrationCoordinator.State.LEGACY_ACTIVE, coordinator().recover(session))
            assertFalse(intentFile.exists())
            coordinator().migrateToPin(session)
            val saved = pinFile.readBytes()
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().migrateToPin(session))
            assertArrayEquals(saved, pinFile.readBytes())
            assertFalse(legacy.hasKey())
        }
    }

    @Test
    fun missingCommittedPinPayloadCannotTriggerLegacyDeletion() {
        VaultKeyManager.VaultSession(ByteArray(32)).use { session ->
            val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_SECOND_PIN_VERIFICATION)
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            assertTrue(pinFile.delete())
            assertThrows(IOException::class.java) { coordinator().recover(session) }
            assertArrayEquals(original, legacy.read())
        }
    }

    @Test
    fun interruptedKeyDeletionCanFinishWithoutRecreatingLegacyKey() {
        VaultKeyManager.VaultSession(ByteArray(32)).use { session ->
            val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            keys.delete(KeySlot.JOURNAL)
            assertTrue(legacy.containsCiphertext())
            assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, coordinator().recover(session))
            assertFalse(legacy.hasKey())
            assertFalse(legacy.containsCiphertext())
            assertArrayEquals(original, pinStore.read(session))
        }
    }

    @Test
    fun missingOrDifferentCopyBeforeVerificationNeverCommits() {
        VaultKeyManager.VaultSession(ByteArray(32)).use { session ->
            for (missing in listOf(true, false)) {
                val migration = VaultMigrationCoordinator(context, legacy, pinStore) { point ->
                    if (point == VaultMigrationCoordinator.Checkpoint.AFTER_PIN_WRITE) {
                        if (missing) assertTrue(pinFile.delete()) else pinStore.write(byteArrayOf(0), session)
                    }
                }
                assertThrows(IOException::class.java) { migration.migrateToPin(session) }
                assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, coordinator().currentState(session))
                assertFalse(manifestFile.exists())
                assertArrayEquals(original, legacy.read())
            }
        }
    }

    @Test
    fun authenticatedUnknownFormatOrStateCannotActivatePinVault() {
        val material = ByteArray(32) { it.toByte() }
        VaultKeyManager.VaultSession(material).use { session ->
            val interrupted = coordinator(VaultMigrationCoordinator.Checkpoint.AFTER_MANIFEST_COMMIT)
            assertThrows(IOException::class.java) { interrupted.migrateToPin(session) }
            val mac = javax.crypto.Mac.getInstance("HmacSHA256")
            mac.init(javax.crypto.spec.SecretKeySpec(material, "HmacSHA256"))
            for (body in listOf("XXXX".toByteArray() + byteArrayOf(2, 1),
                "SVMG".toByteArray() + byteArrayOf(2, 99))) {
                manifestFile.writeBytes(body + mac.doFinal(body))
                assertThrows(IOException::class.java) { coordinator().recover(session) }
            }
            manifestFile.writeBytes("SVMG".toByteArray() + byteArrayOf(4, 1) + ByteArray(32))
            assertThrows(GeneralSecurityException::class.java) { coordinator().recover(session) }
            assertArrayEquals(original, legacy.read())
        }
    }
}
