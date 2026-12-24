package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Exhaustive migration interruption, fail-closed corruption/restart and backup-exclusion matrix
 * verifying 0.4 roadmap guarantees.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultFailureAndBackupMatrixTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun everyMigrationCheckpointRecoversToSingleConsistentDecryptableFormat() {
        for (crashPoint in VaultMigrationCoordinator.Checkpoint.entries) {
            val keys = SoftwareKeys()
            clearAppVaultFiles()
            val legacyVault = EncryptedVaultStore(context, keys)
            val pinVault = PinEncryptedVaultStore(context)
            val payload = "sentinel-records-${crashPoint.name}".toByteArray(Charsets.UTF_8)
            legacyVault.write(payload)

            val keyManager = VaultKeyManager(context, keys)
            assertTrue(keyManager.initialize("246810".toCharArray()))

            // Simulate interruption at this exact checkpoint.
            keyManager.unlock("246810".toCharArray()).use { session ->
                val crashingCoordinator = VaultMigrationCoordinator(context, legacyVault, pinVault) { cp ->
                    if (cp == crashPoint) throw IOException("simulated-crash-$cp")
                }
                assertThrows(IOException::class.java) {
                    crashingCoordinator.migrateToPin(session)
                }
            }

            // Simulate process restart and resume migration with the same KeyStoreBridge.
            val restartedKeyManager = VaultKeyManager(context, keys)
            restartedKeyManager.unlock("246810".toCharArray()).use { session ->
                val resumed = VaultMigrationCoordinator(context, EncryptedVaultStore(context, keys), PinEncryptedVaultStore(context))
                assertEquals(VaultMigrationCoordinator.State.PIN_ACTIVE, resumed.migrateToPin(session))
                val recovered = PinEncryptedVaultStore(context).read(session)
                assertTrue("Payload mismatch after recovering from $crashPoint", payload.contentEquals(recovered))
                // Exactly one decryptable copy remains: legacy key and ciphertext are gone.
                assertFalse("Legacy ciphertext lingered after $crashPoint", EncryptedVaultStore(context, keys).containsCiphertext())
                assertFalse("Legacy key lingered after $crashPoint", keys.contains(KeySlot.JOURNAL))
            }
        }
    }

    @Test
    fun wrongPinCorruptedWrapperTamperedCiphertextAndMissingPepperAllFailClosedAcrossRestarts() {
        val keys = SoftwareKeys()
        clearAppVaultFiles()
        val lock = AppLockStore(context, keys)
        assertTrue(lock.configure("135790".toCharArray()))
        val legacy = EventLogger(context, keys)
        legacy.append("AUDIT", "confidential-entry")

        legacy.enrollPinJournal("135790".toCharArray()).use { pinLogger ->
            assertEquals(1, pinLogger.snapshot().size)
        }

        // 1. Wrong PIN fails closed.
        assertThrows(GeneralSecurityException::class.java) {
            EventLogger(context, keys).openPinJournal("999999".toCharArray())
        }

        // 2. Tampered PIN vault ciphertext fails closed across process restart.
        val pinFile = File(context.noBackupFilesDir, PinEncryptedVaultStore.VAULT_FILE)
        assertTrue(pinFile.exists())
        val originalBytes = pinFile.readBytes()
        val tampered = originalBytes.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        pinFile.writeBytes(tampered)
        assertThrows(Exception::class.java) {
            EventLogger(context, keys).openPinJournal("135790".toCharArray()).use { it.snapshot() }
        }
        pinFile.writeBytes(originalBytes)

        // 3. Corrupted wrapped key fails closed.
        val wrapPrefs = context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE)
        val originalWrapped = wrapPrefs.getString("wrapped_key", null)!!
        val flippedHex = (if (originalWrapped.startsWith("0")) "f" else "0") + originalWrapped.substring(1)
        wrapPrefs.edit().putString("wrapped_key", flippedHex).commit()
        assertThrows(GeneralSecurityException::class.java) {
            EventLogger(context, keys).openPinJournal("135790".toCharArray())
        }
        wrapPrefs.edit().putString("wrapped_key", originalWrapped).commit()

        // 4. Missing Keystore pepper (simulated Keystore loss / device transfer) fails closed and never recreates key.
        keys.delete(KeySlot.VAULT_PEPPER)
        assertThrows(GeneralSecurityException::class.java) {
            EventLogger(context, keys).openPinJournal("135790".toCharArray())
        }
        assertFalse("Lost pepper must never be auto-recreated on unlock", keys.contains(KeySlot.VAULT_PEPPER))
    }

    @Test
    fun dataExtractionRulesExcludeCloudBackupAndDeviceTransferDomains() {
        val rulesFile = File("src/main/res/xml/data_extraction_rules.xml")
        assertTrue("data_extraction_rules.xml must exist", rulesFile.isFile)
        val xml = rulesFile.readText(Charsets.UTF_8)
        assertTrue(xml.contains("<cloud-backup>"))
        assertTrue(xml.contains("<device-transfer>"))
        for (domain in listOf("root", "file", "database", "sharedpref", "external")) {
            val pattern = "<exclude domain=\"$domain\" path=\".\" />"
            val occurrences = xml.split(pattern).size - 1
            assertTrue("Domain $domain must be excluded in both cloud-backup and device-transfer", occurrences >= 2)
        }
    }

    private fun clearAppVaultFiles() {
        context.noBackupFilesDir.listFiles()?.forEach { it.deleteRecursively() }
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        context.getSharedPreferences(AppLockStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("sentinel_duress_guest_lock", Context.MODE_PRIVATE).edit().clear().commit()
    }
}
