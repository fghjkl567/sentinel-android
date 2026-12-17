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
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

@RunWith(AndroidJUnit4::class)
class VaultMigrationCoordinatorTest {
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
        manager = VaultKeyManager(context)
        legacy = EncryptedVaultStore(context)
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
        java.security.KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            deleteEntry("sentinel.vault.pin-pepper.v1")
        }

        assertThrows(GeneralSecurityException::class.java) {
            manager.unlock("123456".toCharArray())
        }
        assertTrue(legacyFile.exists())
        assertTrue(pinFile.exists())
    }

    @Test
    fun destructionMarkerBlocksMigrationAndRecovery() {
        manager.initialize("123456".toCharArray())
        marker.writeText("SENTINEL_DESTROYED_V1")
        manager.unlock("123456".toCharArray()).use { session ->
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
}
