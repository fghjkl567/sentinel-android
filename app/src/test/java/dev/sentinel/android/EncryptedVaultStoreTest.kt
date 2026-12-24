package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Arrays

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedVaultStoreTest {
    private val keys = SoftwareKeys()
    private lateinit var context: Context
    private lateinit var store: EncryptedVaultStore
    private lateinit var vaultFile: File
    private lateinit var destructionMarker: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = EncryptedVaultStore(context, keys)
        vaultFile = File(context.noBackupFilesDir, "sentinel-vault.bin")
        destructionMarker = File(context.noBackupFilesDir, "sentinel-vault-destroyed")
        store.destroy()
        vaultFile.delete()
        destructionMarker.delete()
    }

    private fun ByteArray.containsSequence(sequence: ByteArray): Boolean =
        indices.any { start -> start + sequence.size <= size &&
            sequence.indices.all { offset -> this[start + offset] == sequence[offset] }
        }

    @After
    fun tearDown() {
        store.destroy()
        destructionMarker.delete()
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
    fun openReadRestoresAtomicFileBackupWhenBaseFileIsMissing() {
        val payload = "recover legacy backup".toByteArray(Charsets.UTF_8)
        store.write(payload)
        val backup = File(vaultFile.path + ".bak")
        assertTrue(vaultFile.renameTo(backup))

        val restored = store.read()

        assertArrayEquals(payload, restored)
        assertTrue(vaultFile.exists())
        assertFalse(backup.exists())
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
    fun eachWriteUsesAFreshGcmNonce() {
        val payload = "nonce uniqueness".toByteArray(Charsets.UTF_8)
        store.write(payload)
        val firstEnvelope = vaultFile.readBytes()
        store.write(payload)
        val secondEnvelope = vaultFile.readBytes()

        assertEquals(12, firstEnvelope[5].toInt() and 0xff)
        assertEquals(12, secondEnvelope[5].toInt() and 0xff)
        val firstNonce = firstEnvelope.copyOfRange(6, 18)
        val secondNonce = secondEnvelope.copyOfRange(6, 18)
        assertFalse(Arrays.equals(firstNonce, secondNonce))

        payload.fill(0)
        firstEnvelope.fill(0)
        secondEnvelope.fill(0)
        firstNonce.fill(0)
        secondNonce.fill(0)
    }

    @Test
    fun ciphertextFileDoesNotContainPlaintextPayload() {
        val payload = "SENTINEL-PRIVATE-JOURNAL-CONTENT".toByteArray(Charsets.UTF_8)
        store.write(payload)
        val envelope = vaultFile.readBytes()

        assertFalse(envelope.containsSequence(payload))

        payload.fill(0)
        envelope.fill(0)
    }

    @Test
    fun unsupportedEnvelopeVersionIsRejected() {
        store.write("version".toByteArray(Charsets.UTF_8))
        val envelope = vaultFile.readBytes()
        envelope[4] = 99
        vaultFile.writeBytes(envelope)
        envelope.fill(0)

        assertThrows(IOException::class.java) { store.read() }
    }

    @Test
    fun invalidNonceLengthIsRejected() {
        store.write("nonce".toByteArray(Charsets.UTF_8))
        val envelope = vaultFile.readBytes()
        envelope[5] = 8
        vaultFile.writeBytes(envelope)
        envelope.fill(0)

        assertThrows(IOException::class.java) { store.read() }
    }

    @Test
    fun permanentDestructionMarkerBlocksDirectVaultAccess() {
        store.write("before".toByteArray(Charsets.UTF_8))
        destructionMarker.writeText("SENTINEL_DESTROYED_V1", Charsets.US_ASCII)

        assertThrows(GeneralSecurityException::class.java) {
            store.write("after".toByteArray(Charsets.UTF_8))
        }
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
