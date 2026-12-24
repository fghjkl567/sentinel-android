package dev.sentinel.android

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Exercise Android files and preferences with synthetic sessions. No Keystore provider is installed.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class VaultStorageRobolectricTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun file(name: String) = File(context.noBackupFilesDir, name)
    private val intent get() = file("sentinel-vault-migration-started.bin")
    private val manifest get() = file("sentinel-vault-migration.bin")
    private val keys = SoftwareKeys()
    private fun coordinator() = VaultMigrationCoordinator(context, EncryptedVaultStore(context, keys))
    private fun session() = VaultKeyManager.VaultSession(ByteArray(32) { it.toByte() })

    @Test fun restartAfterIntentRequiresExplicitResume() {
        session().use { key ->
            assertEquals(VaultMigrationCoordinator.State.LEGACY_ACTIVE, coordinator().currentState(key))
            val interrupted = VaultMigrationCoordinator(context, EncryptedVaultStore(context, keys)) { point ->
                assertEquals(VaultMigrationCoordinator.Checkpoint.AFTER_INTENT_COMMIT, point)
                throw IOException("Interrupted")
            }
            assertThrows(IOException::class.java) { interrupted.migrateToPin(key) }
        }
        session().use { key ->
            assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, coordinator().currentState(key))
            assertThrows(IOException::class.java) { coordinator().recover(key) }
            assertTrue(intent.isFile)
            assertFalse(manifest.exists())
        }
    }

    @Test fun firstIntentTemporaryFileRequiresExplicitResumeEvenWhenEmptyOrComplete() {
        val pending = File(intent.path + ".new")
        session().use { key ->
            for (prefix in listOf("", "SV", "SVMI1")) {
                pending.writeText(prefix)
                assertEquals(VaultMigrationCoordinator.State.MIGRATION_PENDING, coordinator().currentState(key))
                assertThrows(IOException::class.java) { coordinator().recover(key) }
                assertFalse(intent.exists())
                assertEquals(prefix, pending.readText())
            }
        }
    }

    @Test fun invalidTemporaryIntentOrLaterArtifactsCannotAuthorizeResume() {
        val pending = File(intent.path + ".new")
        session().use { key ->
            for (invalid in listOf("SVMI0", "SVMI1!")) {
                pending.writeText(invalid)
                assertThrows(IOException::class.java) { coordinator().migrateToPin(key) }
                assertEquals(invalid, pending.readText())
            }
            pending.writeText("SV")
            for (file in listOf(file(PinEncryptedVaultStore.VAULT_FILE), File(manifest.path + ".new"))) {
                file.writeText("preserve")
                assertThrows(IOException::class.java) { coordinator().migrateToPin(key) }
                assertFalse(intent.exists())
                assertEquals("preserve", file.readText())
                assertTrue(file.delete())
            }
        }
    }

    @Test fun invalidIntentDoesNotSelectLegacy() {
        session().use { key ->
            for (data in listOf(byteArrayOf(), "SVMI0".toByteArray(), ByteArray(4096))) {
                intent.writeBytes(data)
                assertThrows(IOException::class.java) { coordinator().recover(key) }
                assertArrayEquals(data, intent.readBytes())
            }
        }
    }

    @Test fun orphanedManifestIsPreserved() {
        val data = ByteArray(38)
        manifest.writeBytes(data)
        session().use { key ->
            assertThrows(IOException::class.java) { coordinator().recover(key) }
        }
        assertFalse(intent.exists())
        assertArrayEquals(data, manifest.readBytes())
    }

    @Test fun malformedManifestNeverBecomesPendingOrLegacy() {
        intent.writeText("SVMI1")
        session().use { key ->
            for (size in listOf(0, 37, 39, 4096)) {
                manifest.writeBytes(ByteArray(size))
                assertThrows(IOException::class.java) { coordinator().currentState(key) }
            }
        }
    }

    @Test fun partialMarkerBlocksFirstRunBeforeKeyCreation() {
        val gate = AppLockStore(context, keys)
        val manager = VaultKeyManager(context, keys)
        val logger = EventLogger(context, keys)
        for (suffix in listOf("", ".new", ".bak")) {
            val marker = file("sentinel-vault-destroyed$suffix")
            marker.writeText("")
            val appPin = "123456".toCharArray()
            val vaultPin = appPin.copyOf()
            assertTrue(gate.shouldLockOnLaunch)
            assertFalse(gate.configure(appPin))
            assertThrows(GeneralSecurityException::class.java) { manager.initialize(vaultPin) }
            assertTrue((appPin + vaultPin).all { it == '\u0000' })
            assertThrows(IOException::class.java) { logger.append("TEST", "blocked") }
            assertFalse(KeySlot.entries.any(keys::contains))
            assertTrue(marker.delete())
        }
    }

    @Test fun pendingMarkerBlocksExistingCredentialsAndBothJournalFormats() {
        val gate = AppLockStore(context, keys)
        assertTrue(gate.configure("123456".toCharArray()))
        gate.setAutoLockEnabled(false)
        val legacy = EncryptedVaultStore(context, keys)
        val pin = PinEncryptedVaultStore(context)
        val data = byteArrayOf(1, 2, 3)
        legacy.write(data)
        session().use { key ->
            pin.write(data, key)
            val marker = file("sentinel-vault-destroyed.new")
            marker.writeText("SENTINEL_DESTROYED_V1")
            assertTrue(gate.shouldLockOnLaunch)
            assertEquals(AppLockStore.VerifyResult.StorageError, gate.verify("123456".toCharArray()))
            assertFalse(gate.canDisable())
            assertThrows(GeneralSecurityException::class.java) { legacy.read() }
            assertThrows(GeneralSecurityException::class.java) { pin.read(key) }
            assertThrows(GeneralSecurityException::class.java) { coordinator().recover(key) }
            assertFalse(VaultMigrationCoordinator.resumePinCleanup(context, keys))
            assertTrue(marker.delete())
            assertArrayEquals(data, legacy.read())
            assertArrayEquals(data, pin.read(key))
        }
    }

    @Test fun ambiguousMarkerNeverAuthorizesCleanup() {
        val logger = EventLogger(context, keys)
        logger.append("TEST", "preserve")
        val original = logger.snapshot()
        val marker = file("sentinel-vault-destroyed")
        val backup = File(marker.path + ".bak")
        backup.writeText("SENTINEL_DESTROYED_V1")
        assertFalse(logger.destroyAllStoredData())
        assertFalse(marker.exists())
        marker.writeText("SENTINEL_DESTROYED_V1")
        assertFalse(logger.destroyAllStoredData())
        assertFalse(VaultMigrationCoordinator.resumePinCleanup(context, keys))
        assertTrue(backup.delete())
        assertTrue(marker.delete())
        assertEquals(original, logger.snapshot())
    }

    @Test fun permanentDestructionBlocksAllMigrationEntryPoints() {
        file("sentinel-vault-destroyed").writeText("1")
        session().use { key ->
            val migration = coordinator()
            assertThrows(GeneralSecurityException::class.java) { migration.currentState(key) }
            assertThrows(GeneralSecurityException::class.java) { migration.recover(key) }
            assertThrows(GeneralSecurityException::class.java) { migration.migrateToPin(key) }
        }
        assertFalse(intent.exists())
        assertFalse(manifest.exists())
    }

    @Test fun pinPayloadSurvivesReopeningAndRejectsClosedSession() {
        val data = "test payload".toByteArray()
        val closed = session()
        closed.use { PinEncryptedVaultStore(context).write(data, it) }
        val store = PinEncryptedVaultStore(context)
        assertThrows(IllegalStateException::class.java) { store.read(closed) }
        session().use { assertArrayEquals(data, store.read(it)) }
    }

    @Test fun invalidLockMetadataClearsInputAndKeepsManualLock() {
        val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putBoolean("enabled", true).putBoolean("manual_locked", true)
            .putString("next_allowed", "invalid").commit())
        val pin = "123456".toCharArray()
        val store = AppLockStore(context, keys)
        assertEquals(AppLockStore.VerifyResult.StorageError, store.verify(pin))
        assertArrayEquals(CharArray(pin.size), pin)
        assertTrue(AppLockStore(context, keys).shouldLockOnLaunch)
    }
}
