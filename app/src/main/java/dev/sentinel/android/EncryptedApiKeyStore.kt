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
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal data class StoredApiKeys(
    val openCellIdKey: String = "",
    val unwiredLabsToken: String = "",
    val mapProviderApiKey: String = ""
) {
    val isEmpty: Boolean
        get() = openCellIdKey.isBlank() && unwiredLabsToken.isBlank() && mapProviderApiKey.isBlank()

    fun normalized(): StoredApiKeys = copy(
        openCellIdKey = openCellIdKey.trim().take(MAX_KEY_LENGTH),
        unwiredLabsToken = unwiredLabsToken.trim().take(MAX_KEY_LENGTH),
        mapProviderApiKey = mapProviderApiKey.trim().take(MAX_KEY_LENGTH)
    )

    companion object {
        const val MAX_KEY_LENGTH = 256
    }
}

/**
 * Encrypts user-provided API keys (OpenCellID, Unwired Labs, optional map provider key) at rest
 * with AES-256-GCM backed by a dedicated Android Keystore key inside noBackupFilesDir.
 */
internal class EncryptedApiKeyStore internal constructor(
    context: Context,
    private val keys: KeyStoreBridge
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, KEYS_FILE))
    private val destructionMarker = VaultDestructionMarker(context)

    fun load(): StoredApiKeys = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized StoredApiKeys()
        val plaintext = runCatching { readPlaintext() }.getOrNull() ?: return@synchronized StoredApiKeys()
        try {
            val json = runCatching { JSONObject(String(plaintext, Charsets.UTF_8)) }.getOrNull()
                ?: return@synchronized StoredApiKeys()
            StoredApiKeys(
                openCellIdKey = json.optString(FIELD_OPEN_CELL_ID, ""),
                unwiredLabsToken = json.optString(FIELD_UNWIRED_LABS, ""),
                mapProviderApiKey = json.optString(FIELD_MAP_PROVIDER, "")
            ).normalized()
        } finally {
            plaintext.fill(0)
        }
    }

    fun save(values: StoredApiKeys): Boolean = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized false
        val normalized = values.normalized()
        if (normalized.isEmpty) {
            atomicFile.delete()
            return@synchronized true
        }
        val jsonBytes = JSONObject().apply {
            put(FIELD_OPEN_CELL_ID, normalized.openCellIdKey)
            put(FIELD_UNWIRED_LABS, normalized.unwiredLabsToken)
            put(FIELD_MAP_PROVIDER, normalized.mapProviderApiKey)
        }.toString().toByteArray(Charsets.UTF_8)
        return@synchronized try {
            writePlaintext(jsonBytes)
            true
        } catch (_: Exception) {
            false
        } finally {
            jsonBytes.fill(0)
        }
    }

    fun clear(): Boolean = synchronized(LOCK) {
        atomicFile.delete()
        !atomicFile.baseFile.hasAtomicFiles()
    }

    fun destroy(): Boolean = synchronized(LOCK) {
        val revoked = runCatching { keys.revoke(KeySlot.API_KEYS) }.getOrDefault(false)
        atomicFile.delete()
        revoked && !atomicFile.baseFile.hasAtomicFiles()
    }

    fun hasStoredCiphertext(): Boolean = synchronized(LOCK) {
        atomicFile.baseFile.exists() || File(atomicFile.baseFile.path + ".bak").exists()
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    private fun writePlaintext(plaintext: ByteArray) {
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "API key payload is too large" }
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
            val bytes = ByteArrayOutputStream(HEADER_BYTES + iv.size + encrypted.size)
            DataOutputStream(bytes).use { output ->
                output.write(aad)
                output.writeByte(iv.size)
                output.write(iv)
                output.writeInt(encrypted.size)
                output.write(encrypted)
            }
            envelope = bytes.toByteArray()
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
    private fun readPlaintext(): ByteArray? {
        val envelope = try {
            atomicFile.openRead().use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4_096)
                var total = 0
                try {
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_ENVELOPE_BYTES) throw IOException("API key envelope too large")
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                } finally {
                    buf.fill(0)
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
                    if (!magic.contentEquals(MAGIC)) throw IOException("Invalid API key vault marker")
                } finally {
                    magic.fill(0)
                }
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) throw IOException("Unsupported API key vault version")
                aad = authenticatedHeader()
                val nonceLength = input.readUnsignedByte()
                if (nonceLength != GCM_NONCE_BYTES) throw IOException("Invalid nonce length")
                nonce = ByteArray(nonceLength).also(input::readFully)
                val encryptedLength = input.readInt()
                if (encryptedLength < GCM_TAG_BYTES || encryptedLength > MAX_ENVELOPE_BYTES ||
                    encryptedLength != input.available()
                ) throw IOException("Invalid ciphertext length")
                encrypted = ByteArray(encryptedLength).also(input::readFully)

                val existingKey = keys.read(KeySlot.API_KEYS)
                    ?: throw GeneralSecurityException("API key store key is unavailable")
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, existingKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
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

    private fun getOrCreateKey(): SecretKey =
        keys.read(KeySlot.API_KEYS) ?: keys.create(KeySlot.API_KEYS)

    private fun authenticatedHeader(): ByteArray =
        byteArrayOf(MAGIC[0], MAGIC[1], MAGIC[2], MAGIC[3], FORMAT_VERSION.toByte())

    companion object {
        private val LOCK = Any()
        private const val KEYS_FILE = "sentinel-api-keys.bin"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_VERSION = 1
        private const val GCM_NONCE_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private val MAGIC = "SNKY".toByteArray(Charsets.US_ASCII)
        private const val HEADER_BYTES = 4 + 1 + 1 + GCM_NONCE_BYTES + 4
        private const val MAX_PLAINTEXT_BYTES = 16 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + HEADER_BYTES + GCM_TAG_BYTES
        private const val FIELD_OPEN_CELL_ID = "open_cell_id"
        private const val FIELD_UNWIRED_LABS = "unwired_labs"
        private const val FIELD_MAP_PROVIDER = "map_provider"
    }
}
