package dev.sentinel.android

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Isolated AES-GCM storage backed by a short-lived PIN-unlocked vault session.
 *
 * This store is intentionally separate from EventLogger until the complete
 * crash-safe migration protocol is implemented and verified.
 */
class PinEncryptedVaultStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, VAULT_FILE))
    private val destructionMarker = File(context.noBackupFilesDir, DESTROYED_MARKER)

    @Synchronized
    @Throws(GeneralSecurityException::class, IOException::class)
    fun write(plaintext: ByteArray, session: VaultKeyManager.VaultSession) {
        ensureAvailable()
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Vault payload is too large" }

        val key = session.copyKeyMaterial()
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        var envelope: ByteArray? = null
        var stream: java.io.FileOutputStream? = null
        try {
            if (key.size != KEY_BYTES) throw GeneralSecurityException("Invalid vault session key length")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, AES))
            nonce = cipher.iv
            if (nonce.size != NONCE_BYTES) throw GeneralSecurityException("Unexpected AES-GCM nonce size")
            cipher.updateAAD(AAD)
            ciphertext = cipher.doFinal(plaintext)

            val bytes = WipingByteArrayOutputStream(HEADER_BYTES + nonce.size + ciphertext.size)
            try {
                DataOutputStream(bytes).use { output ->
                    output.write(MAGIC)
                    output.writeByte(FORMAT_VERSION)
                    output.writeByte(nonce.size)
                    output.write(nonce)
                    output.writeInt(ciphertext.size)
                    output.write(ciphertext)
                }
                envelope = bytes.toByteArray()
            } finally {
                bytes.wipe()
            }

            stream = atomicFile.startWrite()
            stream.write(envelope)
            atomicFile.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(atomicFile::failWrite)
            throw error
        } finally {
            key.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
            envelope?.fill(0)
        }
    }

    @Synchronized
    @Throws(GeneralSecurityException::class, IOException::class)
    fun read(session: VaultKeyManager.VaultSession): ByteArray? {
        ensureAvailable()
        val envelope = try {
            atomicFile.openRead().use { input ->
            val output = WipingByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            var total = 0
            try {
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_ENVELOPE_BYTES) throw IOException("Vault envelope is too large")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } finally {
                buffer.fill(0)
                output.wipe()
            }
            }
        } catch (_: FileNotFoundException) {
            return null
        }

        val key = session.copyKeyMaterial()
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            if (key.size != KEY_BYTES) throw GeneralSecurityException("Invalid vault session key length")
            DataInputStream(ByteArrayInputStream(envelope)).use { input ->
                val magic = ByteArray(MAGIC.size)
                try {
                    input.readFully(magic)
                    if (!magic.contentEquals(MAGIC)) throw IOException("Invalid PIN vault format marker")
                } finally {
                    magic.fill(0)
                }
                if (input.readUnsignedByte() != FORMAT_VERSION) {
                    throw IOException("Unsupported PIN vault format version")
                }
                val nonceLength = input.readUnsignedByte()
                if (nonceLength != NONCE_BYTES) throw IOException("Invalid PIN vault nonce length")
                nonce = ByteArray(nonceLength).also(input::readFully)
                val ciphertextLength = input.readInt()
                if (ciphertextLength < TAG_BYTES || ciphertextLength > MAX_ENVELOPE_BYTES ||
                    ciphertextLength != input.available()
                ) throw IOException("Invalid PIN vault ciphertext length")
                ciphertext = ByteArray(ciphertextLength).also(input::readFully)

                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(key, AES),
                    GCMParameterSpec(TAG_BITS, nonce)
                )
                cipher.updateAAD(AAD)
                return cipher.doFinal(ciphertext)
            }
        } finally {
            key.fill(0)
            envelope.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
        }
    }

    fun containsCiphertext(): Boolean = atomicFile.baseFile.exists()

    private fun ensureAvailable() {
        if (destructionMarker.exists()) {
            throw GeneralSecurityException("Vault is permanently disabled on this installation")
        }
    }

    private class WipingByteArrayOutputStream(initialSize: Int = 32) : ByteArrayOutputStream(initialSize) {
        fun wipe() {
            buf.fill(0)
            reset()
        }
    }

    companion object {
        private const val VAULT_FILE = "sentinel-vault-pin-session.bin"
        private const val DESTROYED_MARKER = "sentinel-vault-destroyed"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val AES = "AES"
        private const val FORMAT_VERSION = 1
        private const val KEY_BYTES = 32
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val TAG_BYTES = TAG_BITS / 8
        private const val HEADER_BYTES = 4 + 1 + 1 + NONCE_BYTES + 4
        private const val MAX_PLAINTEXT_BYTES = 8 * 1024 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + HEADER_BYTES + TAG_BYTES
        private val MAGIC = "SPNV".toByteArray(Charsets.US_ASCII)
        private val AAD = "SENTINEL-PIN-VAULT-V1".toByteArray(Charsets.US_ASCII)
    }
}
