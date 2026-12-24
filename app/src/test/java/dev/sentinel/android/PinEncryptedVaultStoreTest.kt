package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.GeneralSecurityException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinEncryptedVaultStoreTest {
    private val keys = SoftwareKeys()
    private lateinit var context: Context
    private lateinit var manager: VaultKeyManager
    private lateinit var store: PinEncryptedVaultStore
    private lateinit var vaultFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = VaultKeyManager(context, keys)
        manager.destroy()
        vaultFile = File(context.noBackupFilesDir, "sentinel-vault-pin-session.bin")
        vaultFile.delete()
        File(context.noBackupFilesDir, "sentinel-vault-destroyed").delete()
        store = PinEncryptedVaultStore(context)
    }

    @After
    fun tearDown() {
        vaultFile.delete()
        manager.destroy()
    }

    @Test
    fun writesAndReadsOnlyWithUnlockedSession() {
        unlock().use { assertNull(store.read(it)) }
        val expected = "private journal payload".toByteArray()
        unlock().use { session -> store.write(expected, session) }
        assertTrue(store.containsCiphertext())

        val restored = unlock().use { session -> store.read(session) }
        assertArrayEquals(expected, restored)
        expected.fill(0)
        restored?.fill(0)
    }

    @Test
    fun openReadRestoresAtomicFileBackupWhenBaseFileIsMissing() {
        val payload = "recover PIN vault backup".toByteArray()
        unlock().use { store.write(payload, it) }
        val backup = File(vaultFile.path + ".bak")
        assertTrue(vaultFile.renameTo(backup))

        val restored = unlock().use { store.read(it) }

        assertArrayEquals(payload, restored)
        assertTrue(vaultFile.exists())
        assertFalse(backup.exists())
        payload.fill(0)
        restored?.fill(0)
    }

    @Test
    fun closedSessionCannotReadOrWrite() {
        val session = unlock()
        store.write(byteArrayOf(1, 2, 3), session)
        session.close()

        assertThrows(IllegalStateException::class.java) {
            store.write(byteArrayOf(4, 5, 6), session)
        }
        assertThrows(IllegalStateException::class.java) {
            store.read(session)
        }
        assertTrue(store.containsCiphertext())
    }

    @Test
    fun modifiedCiphertextFailsAuthentication() {
        val plaintext = "authenticated data".toByteArray()
        unlock().use { store.write(plaintext, it) }

        val bytes = vaultFile.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
        vaultFile.writeBytes(bytes)
        bytes.fill(0)
        plaintext.fill(0)

        assertThrows(GeneralSecurityException::class.java) {
            unlock().use { store.read(it) }
        }
    }

    @Test
    fun persistentDestructionMarkerBlocksPinStore() {
        unlock().use { session ->
            File(context.noBackupFilesDir, "sentinel-vault-destroyed").writeText("SENTINEL_DESTROYED_V1")
            assertThrows(GeneralSecurityException::class.java) {
                store.write(byteArrayOf(1), session)
            }
            assertThrows(GeneralSecurityException::class.java) { store.read(session) }
        }
    }

    private fun unlock(): VaultKeyManager.VaultSession {
        if (!context.getSharedPreferences("sentinel_vault_key_wrap", Context.MODE_PRIVATE)
                .contains("wrapped_key")
        ) {
            manager.initialize("123456".toCharArray())
        }
        return manager.unlock("123456".toCharArray())
    }
}
