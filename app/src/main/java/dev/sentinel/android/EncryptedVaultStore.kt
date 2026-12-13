package dev.sentinel.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Versioned AES-GCM storage for Sentinel-owned data.
 *
 * This primitive is deliberately separate from AppLockStore and is not wired to
 * EventLogger yet. Deleting its Keystore alias revokes access to the ciphertext;
 * it does not guarantee physical flash erasure.
 */
class EncryptedVaultStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, VAULT_FILE))

    @Throws(GeneralSecurityException::class, IOException::class)
    fun write(plaintext: ByteArray) {
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Vault payload is too large" }
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv.size == GCM_NONCE_BYTES) { "Unexpected AES-GCM nonce size" }

        val aad = authenticatedHeader()
        cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(plaintext)
        val envelope = try {
            ByteArrayOutputStream(HEADER_BYTES + iv.size + encrypted.size).use { bytes ->
                DataOutputStream(bytes).use { output ->
                    output.write(aad)
                    output.writeByte(iv.size)
                    output.write(iv)
                    output.writeInt(encrypted.size)
                    output.write(encrypted)
                }
                bytes.toByteArray()
            }
        } finally {
            encrypted.fill(0)
            iv.fill(0)
        }

        var stream: java.io.FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(envelope)
            atomicFile.finishWrite(stream)
            stream = null
        } catch (error: IOException) {
            stream?.let(atomicFile::failWrite)
            throw error
        } finally {
            envelope.fill(0)
            aad.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun read(): ByteArray? {
        if (!atomicFile.baseFile.exists()) return null
        val envelope = atomicFile.openRead().use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_ENVELOPE_BYTES) throw IOException("Vault envelope is too large")
                output.write(buffer, 0, count)
            }
            buffer.fill(0)
            output.toByteArray()
        }

        var iv: ByteArray? = null
        var encrypted: ByteArray? = null
        try {
            DataInputStream(ByteArrayInputStream(envelope)).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) throw IOException("Invalid vault format marker")
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) throw IOException("Unsupported vault format version")
                val aad = authenticatedHeader()
                val nonceLength = input.readUnsignedByte()
                if (nonceLength != GCM_NONCE_BYTES) throw IOException("Invalid vault nonce length")
                val nonce = ByteArray(nonceLength).also(input::readFully)
                iv = nonce
                val encryptedLength = input.readInt()
                if (encryptedLength < GCM_TAG_BYTES || encryptedLength > MAX_ENVELOPE_BYTES ||
                    encryptedLength != input.available()
                ) throw IOException("Invalid vault ciphertext length")
                val ciphertext = ByteArray(encryptedLength).also(input::readFully)
                encrypted = ciphertext

                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getExistingKey(), GCMParameterSpec(GCM_TAG_BITS, nonce))
                cipher.updateAAD(aad)
                aad.fill(0)
                return cipher.doFinal(encrypted)
            }
        } finally {
            envelope.fill(0)
            iv?.fill(0)
            encrypted?.fill(0)
        }
    }

    /**
     * Revokes the dedicated encryption key first, then best-effort deletes this
     * app-owned ciphertext file. It does not touch other Sentinel or device data.
     */
    @Throws(GeneralSecurityException::class)
    fun destroy(): Boolean {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        atomicFile.delete()
        return !keyStore.containsAlias(KEY_ALIAS) && !atomicFile.baseFile.exists()
    }

    fun containsCiphertext(): Boolean = atomicFile.baseFile.exists()

    private fun getOrCreateKey(): SecretKey {
        val existing = getKeyOrNull()
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun getExistingKey(): SecretKey =
        getKeyOrNull() ?: throw GeneralSecurityException("Vault key is unavailable")

    private fun getKeyOrNull(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun authenticatedHeader(): ByteArray =
        byteArrayOf(MAGIC[0], MAGIC[1], MAGIC[2], MAGIC[3], FORMAT_VERSION.toByte())

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "sentinel_vault_aes_gcm_v1"
        private const val VAULT_FILE = "sentinel-vault.bin"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_VERSION = 1
        private const val GCM_NONCE_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val MAGIC = "SNTL".toByteArray(Charsets.US_ASCII)
        private const val HEADER_BYTES = 4 + 1 + 1 + GCM_NONCE_BYTES + 4
        private const val MAX_PLAINTEXT_BYTES = 8 * 1024 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + HEADER_BYTES + GCM_TAG_BYTES
    }
}
