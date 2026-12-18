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
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class EncryptedVaultStore(context: Context) {
    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, VAULT_FILE))
    private val destructionMarker = File(context.noBackupFilesDir, DESTROYED_MARKER)

    @Throws(GeneralSecurityException::class, IOException::class)
    fun write(plaintext: ByteArray) {
        ensureAvailable()
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Vault payload is too large" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val aad = authenticatedHeader()
        var encrypted: ByteArray? = null
        var envelope: ByteArray? = null
        var stream: java.io.FileOutputStream? = null
        try {
            require(iv.size == GCM_NONCE_BYTES) { "Unexpected AES-GCM nonce size" }
            cipher.updateAAD(aad)
            encrypted = cipher.doFinal(plaintext)
            val bytes = WipingByteArrayOutputStream(HEADER_BYTES + iv.size + encrypted.size)
            try {
                DataOutputStream(bytes).use { output ->
                    output.write(aad)
                    output.writeByte(iv.size)
                    output.write(iv)
                    output.writeInt(encrypted.size)
                    output.write(encrypted)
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
            iv.fill(0)
            aad.fill(0)
            encrypted?.fill(0)
            envelope?.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun read(): ByteArray? {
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

        var nonce: ByteArray? = null
        var encrypted: ByteArray? = null
        var aad: ByteArray? = null
        try {
            DataInputStream(ByteArrayInputStream(envelope)).use { input ->
                val magic = ByteArray(MAGIC.size)
                try {
                    input.readFully(magic)
                    if (!magic.contentEquals(MAGIC)) throw IOException("Invalid vault format marker")
                } finally {
                    magic.fill(0)
                }
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) throw IOException("Unsupported vault format version")
                aad = authenticatedHeader()
                val nonceLength = input.readUnsignedByte()
                if (nonceLength != GCM_NONCE_BYTES) throw IOException("Invalid vault nonce length")
                nonce = ByteArray(nonceLength).also(input::readFully)
                val encryptedLength = input.readInt()
                if (encryptedLength < GCM_TAG_BYTES || encryptedLength > MAX_ENVELOPE_BYTES ||
                    encryptedLength != input.available()
                ) throw IOException("Invalid vault ciphertext length")
                encrypted = ByteArray(encryptedLength).also(input::readFully)

                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getExistingKey(), GCMParameterSpec(GCM_TAG_BITS, nonce))
                cipher.updateAAD(aad)
                return cipher.doFinal(encrypted)
            }
        } finally {
            envelope.fill(0)
            nonce?.fill(0)
            encrypted?.fill(0)
            aad?.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class)
    fun destroy(): Boolean {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        atomicFile.delete()
        return !keyStore.containsAlias(KEY_ALIAS) && !atomicFile.baseFile.exists()
    }

    fun containsCiphertext(): Boolean =
        atomicFile.baseFile.exists() || File(atomicFile.baseFile.path + ".bak").exists()

    internal fun hasKey(): Boolean = getKeyOrNull() != null

    private fun ensureAvailable() {
        if (destructionMarker.exists()) {
            throw GeneralSecurityException("Vault is permanently disabled on this installation")
        }
    }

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

    private class WipingByteArrayOutputStream(initialSize: Int = 32) : ByteArrayOutputStream(initialSize) {
        fun wipe() {
            buf.fill(0)
            reset()
        }
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "sentinel_vault_aes_gcm_v1"
        private const val VAULT_FILE = "sentinel-vault.bin"
        private const val DESTROYED_MARKER = "sentinel-vault-destroyed"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_VERSION = 1
        private const val GCM_NONCE_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private val MAGIC = "SNTL".toByteArray(Charsets.US_ASCII)
        private const val HEADER_BYTES = 4 + 1 + 1 + GCM_NONCE_BYTES + 4
        private const val MAX_PLAINTEXT_BYTES = 8 * 1024 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + HEADER_BYTES + GCM_TAG_BYTES
    }
}
