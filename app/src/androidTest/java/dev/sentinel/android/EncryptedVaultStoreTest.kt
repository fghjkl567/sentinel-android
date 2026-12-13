package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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

@RunWith(AndroidJUnit4::class)
class EncryptedVaultStoreTest {
    private lateinit var context: Context
    private lateinit var store: EncryptedVaultStore
    private lateinit var vaultFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = EncryptedVaultStore(context)
        vaultFile = File(context.noBackupFilesDir, "sentinel-vault.bin")
        store.destroy()
        vaultFile.delete()
    }

    @After
    fun tearDown() {
        store.destroy()
    }

    @Test
    fun roundTripRestoresExactPayload() {
        val payload = "Sentinel vault test — приватные данные".toByteArray(Charsets.UTF_8)

        store.write(payload)
        val restored = store.read()

        assertTrue(store.containsCiphertext())
        assertArrayEquals(payload, restored)
        payload.fill(0)
        restored?.fill(0)
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        store.write("integrity".toByteArray(Charsets.UTF_8))
        val envelope = vaultFile.readBytes()
        envelope[envelope.lastIndex] = (envelope.last().toInt() xor 0x01).toByte()
        vaultFile.writeBytes(envelope)
        envelope.fill(0)

        assertThrows(GeneralSecurityException::class.java) { store.read() }
    }

    @Test
    fun destroyRevokesKeyAndRemovesCiphertext() {
        store.write("erase access".toByteArray(Charsets.UTF_8))

        assertTrue(store.destroy())
        assertFalse(store.containsCiphertext())
        assertNull(store.read())
    }
}
