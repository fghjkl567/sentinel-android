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
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

internal enum class ApiKeyLoadStatus {
    LOADED,
    EMPTY,
    KEYSTORE_UNAVAILABLE,
    CORRUPTED
}

internal data class ApiKeyLoadResult(
    val keys: StoredApiKeys,
    val status: ApiKeyLoadStatus
)

/**
 * Persists user-configurable retention settings for provider API keys inside private SharedPreferences
 * (survives in-place app updates automatically; never stores actual secret keys).
 */
internal class ApiKeyRetentionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): ApiKeyRetentionConfig {
        val lastBackup = prefs.getLong(KEY_LAST_BACKUP_MS, -1L).takeIf { it > 0L }
        return ApiKeyRetentionConfig(
            persistAcrossUpdates = prefs.getBoolean(KEY_PERSIST_UPDATES, true),
            preserveOnSettingsReset = prefs.getBoolean(KEY_PRESERVE_ON_RESET, true),
            clearFromRamOnLock = prefs.getBoolean(KEY_CLEAR_RAM_ON_LOCK, true),
            lastEncryptedBackupEpochMs = lastBackup
        )
    }

    fun save(config: ApiKeyRetentionConfig) {
        prefs.edit()
            .putBoolean(KEY_PERSIST_UPDATES, config.persistAcrossUpdates)
            .putBoolean(KEY_PRESERVE_ON_RESET, config.preserveOnSettingsReset)
            .putBoolean(KEY_CLEAR_RAM_ON_LOCK, config.clearFromRamOnLock)
            .putLong(KEY_LAST_BACKUP_MS, config.lastEncryptedBackupEpochMs ?: -1L)
            .apply()
    }

    fun recordBackupTimestamp(epochMs: Long): ApiKeyRetentionConfig {
        val updated = load().copy(lastEncryptedBackupEpochMs = epochMs)
        save(updated)
        return updated
    }

    fun resetDefaults(): ApiKeyRetentionConfig {
        val preservedBackupTs = load().lastEncryptedBackupEpochMs
        val defaults = ApiKeyRetentionConfig.Defaults.copy(lastEncryptedBackupEpochMs = preservedBackupTs)
        save(defaults)
        return defaults
    }

    companion object {
        internal const val FILE = "sentinel_api_key_retention"
        private const val KEY_PERSIST_UPDATES = "persist_across_updates"
        private const val KEY_PRESERVE_ON_RESET = "preserve_on_settings_reset"
        private const val KEY_CLEAR_RAM_ON_LOCK = "clear_from_ram_on_lock"
        private const val KEY_LAST_BACKUP_MS = "last_encrypted_backup_ms"
    }
}

/**
 * Portable passphrase-encrypted backup container (.skeys) using PBKDF2-HMAC-SHA256 + AES-256-GCM.
 * Independent of Android Keystore so users can preserve API keys across clean reinstalls,
 * debug/release signing switches, OEM Keystore resets, or device migrations without plaintext files.
 */
internal object ApiKeyBackupCrypto {
    private val MAGIC = "SNKB".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION = 1
    internal const val DEFAULT_ITERATIONS = 310_000
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val KEY_BYTES = 32
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val MAX_PLAINTEXT_BYTES = 16 * 1024
    private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + 256
    private const val FIELD_OPEN_CELL_ID = "open_cell_id"
    private const val FIELD_UNWIRED_LABS = "unwired_labs"
    private const val FIELD_MAP_PROVIDER = "map_provider"

    @Throws(GeneralSecurityException::class, IOException::class)
    fun encrypt(
        keys: StoredApiKeys,
        passphrase: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        require(passphrase.size >= ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH) {
            "Backup passphrase must be at least ${ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH} characters"
        }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Unsupported KDF iteration count" }
        val normalized = keys.normalized()
        require(!normalized.isEmpty) { "No API keys to export" }

        val plaintext = JSONObject().apply {
            put(FIELD_OPEN_CELL_ID, normalized.openCellIdKey)
            put(FIELD_UNWIRED_LABS, normalized.unwiredLabsToken)
            put(FIELD_MAP_PROVIDER, normalized.mapProviderApiKey)
        }.toString().toByteArray(Charsets.UTF_8)

        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        var derivedKey: ByteArray? = null
        var aad: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "API key payload is too large" }
            derivedKey = Pbkdf2HmacSha256.derive(passphrase, salt, iterations, KEY_BYTES)
            aad = buildAad(iterations, salt)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, nonce)
            )
            cipher.updateAAD(aad)
            ciphertext = cipher.doFinal(plaintext)

            val out = ByteArrayOutputStream(aad.size + 1 + nonce.size + 4 + ciphertext.size)
            DataOutputStream(out).use { stream ->
                stream.write(aad)
                stream.writeByte(nonce.size)
                stream.write(nonce)
                stream.writeInt(ciphertext.size)
                stream.write(ciphertext)
            }
            return out.toByteArray()
        } finally {
            plaintext.fill(0)
            salt.fill(0)
            nonce.fill(0)
            derivedKey?.fill(0)
            aad?.fill(0)
            ciphertext?.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun decrypt(
        envelope: ByteArray,
        passphrase: CharArray
    ): StoredApiKeys {
        require(passphrase.isNotEmpty()) { "Backup passphrase is required" }
        if (envelope.size > MAX_ENVELOPE_BYTES) throw IOException("Backup file is too large")

        var salt: ByteArray? = null
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        var derivedKey: ByteArray? = null
        var aad: ByteArray? = null
        var plaintext: ByteArray? = null
        try {
            DataInputStream(ByteArrayInputStream(envelope)).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) throw IOException("Invalid Sentinel key backup header")
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) throw IOException("Unsupported backup version: $version")
                val iterations = input.readInt()
                if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw IOException("Invalid KDF iterations")
                val saltLen = input.readUnsignedByte()
                if (saltLen != SALT_BYTES) throw IOException("Invalid salt length")
                salt = ByteArray(saltLen).also(input::readFully)
                val nonceLen = input.readUnsignedByte()
                if (nonceLen != NONCE_BYTES) throw IOException("Invalid nonce length")
                nonce = ByteArray(nonceLen).also(input::readFully)
                val cipherLen = input.readInt()
                if (cipherLen < GCM_TAG_BYTES || cipherLen > MAX_ENVELOPE_BYTES || cipherLen != input.available()) {
                    throw IOException("Invalid ciphertext length")
                }
                ciphertext = ByteArray(cipherLen).also(input::readFully)

                val s = salt
                val n = nonce
                val c = ciphertext
                derivedKey = Pbkdf2HmacSha256.derive(passphrase, s, iterations, KEY_BYTES)
                aad = buildAad(iterations, s)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(derivedKey, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, n)
                )
                cipher.updateAAD(aad)
                val decrypted = cipher.doFinal(c)
                plaintext = decrypted
                val json = JSONObject(String(decrypted, Charsets.UTF_8))
                return StoredApiKeys(
                    openCellIdKey = json.optString(FIELD_OPEN_CELL_ID, ""),
                    unwiredLabsToken = json.optString(FIELD_UNWIRED_LABS, ""),
                    mapProviderApiKey = json.optString(FIELD_MAP_PROVIDER, "")
                ).normalized()
            }
        } finally {
            salt?.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
            derivedKey?.fill(0)
            aad?.fill(0)
            plaintext?.fill(0)
        }
    }

    private fun buildAad(iterations: Int, salt: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(MAGIC.size + 1 + 4 + 1 + salt.size)
        DataOutputStream(out).use { stream ->
            stream.write(MAGIC)
            stream.writeByte(FORMAT_VERSION)
            stream.writeInt(iterations)
            stream.writeByte(salt.size)
            stream.write(salt)
        }
        return out.toByteArray()
    }
}

/**
 * Encrypts user-provided API keys (OpenCellID, Unwired Labs, optional map provider key) at rest
 * with AES-256-GCM backed by a dedicated Android Keystore key inside noBackupFilesDir.
 *
 * Keys persist across in-place app updates and restarts as long as the APK signing key stays consistent.
 * If Android Keystore ever fails to return the key while ciphertext exists on disk, loadDetailed()
 * reports KEYSTORE_UNAVAILABLE rather than silently overwriting the ciphertext on partial updates.
 */
internal class EncryptedApiKeyStore internal constructor(
    context: Context,
    private val keys: KeyStoreBridge
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, KEYS_FILE))
    private val destructionMarker = VaultDestructionMarker(context)

    fun load(): StoredApiKeys = loadDetailed().keys

    fun loadDetailed(): ApiKeyLoadResult = synchronized(LOCK) {
        if (destructionMarker.present) {
            return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.EMPTY)
        }
        if (!hasStoredCiphertext()) {
            return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.EMPTY)
        }
        val plaintext = try {
            readPlaintext()
        } catch (_: GeneralSecurityException) {
            return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE)
        } catch (_: IOException) {
            return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.CORRUPTED)
        } catch (_: Exception) {
            return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.CORRUPTED)
        } ?: return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.EMPTY)

        try {
            val json = runCatching { JSONObject(String(plaintext, Charsets.UTF_8)) }.getOrNull()
                ?: return@synchronized ApiKeyLoadResult(StoredApiKeys(), ApiKeyLoadStatus.CORRUPTED)
            val parsed = StoredApiKeys(
                openCellIdKey = json.optString(FIELD_OPEN_CELL_ID, ""),
                unwiredLabsToken = json.optString(FIELD_UNWIRED_LABS, ""),
                mapProviderApiKey = json.optString(FIELD_MAP_PROVIDER, "")
            ).normalized()
            ApiKeyLoadResult(
                keys = parsed,
                status = if (parsed.isEmpty) ApiKeyLoadStatus.EMPTY else ApiKeyLoadStatus.LOADED
            )
        } finally {
            plaintext.fill(0)
        }
    }

    /**
     * Safely updates one or more stored keys without silently clobbering existing ciphertext
     * if Android Keystore is transiently unavailable.
     */
    fun update(transform: (StoredApiKeys) -> StoredApiKeys): Boolean = synchronized(LOCK) {
        val current = loadDetailed()
        if (current.status == ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE && hasStoredCiphertext()) {
            return@synchronized false
        }
        save(transform(current.keys))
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

/**
 * Main-thread-safe in-memory cache + serialized Dispatchers.IO writer over [EncryptedApiKeyStore].
 * Prevents synchronous AndroidKeyStore IPC and AtomicFile fsync on Compose composition or keystrokes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AsyncApiKeyStore(
    private val store: EncryptedApiKeyStore,
    private val scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val serializedIo = ioDispatcher.limitedParallelism(1)
    private val stateLock = Any()

    @Volatile
    private var cachedKeys: StoredApiKeys = StoredApiKeys()

    private val _keys = MutableStateFlow(StoredApiKeys())
    val keys: StateFlow<StoredApiKeys> = _keys.asStateFlow()

    private val _status = MutableStateFlow(ApiKeyLoadStatus.EMPTY)
    val status: StateFlow<ApiKeyLoadStatus> = _status.asStateFlow()

    private var pendingWriteJob: Job? = null

    fun loadCached(): StoredApiKeys = cachedKeys

    fun clearRamCacheOnly() {
        synchronized(stateLock) {
            cachedKeys = StoredApiKeys()
            _keys.value = StoredApiKeys()
        }
    }

    suspend fun refreshFromDisk(): ApiKeyLoadResult = withContext(serializedIo) {
        val loaded = store.loadDetailed()
        synchronized(stateLock) {
            cachedKeys = loaded.keys
            _keys.value = loaded.keys
            _status.value = loaded.status
        }
        loaded
    }

    fun updateDebounced(delayMs: Long = 350L, transform: (StoredApiKeys) -> StoredApiKeys) {
        val next = synchronized(stateLock) {
            val updated = transform(cachedKeys).normalized()
            cachedKeys = updated
            _keys.value = updated
            updated
        }
        pendingWriteJob?.cancel()
        pendingWriteJob = scope.launch(serializedIo) {
            if (delayMs > 0L) delay(delayMs)
            store.update { next }
            val result = store.loadDetailed()
            synchronized(stateLock) {
                _status.value = result.status
            }
        }
    }

    fun saveAsync(values: StoredApiKeys) {
        val normalized = values.normalized()
        synchronized(stateLock) {
            cachedKeys = normalized
            _keys.value = normalized
        }
        pendingWriteJob?.cancel()
        pendingWriteJob = scope.launch(serializedIo) {
            store.save(normalized)
            val result = store.loadDetailed()
            synchronized(stateLock) {
                _status.value = result.status
            }
        }
    }

    suspend fun saveNowOnIo(values: StoredApiKeys): ApiKeyLoadStatus = withContext(serializedIo) {
        val normalized = values.normalized()
        pendingWriteJob?.cancel()
        store.save(normalized)
        val result = store.loadDetailed()
        synchronized(stateLock) {
            cachedKeys = if (result.status == ApiKeyLoadStatus.LOADED) result.keys else normalized
            _keys.value = cachedKeys
            _status.value = result.status
        }
        result.status
    }

    fun clearAsync() {
        synchronized(stateLock) {
            cachedKeys = StoredApiKeys()
            _keys.value = StoredApiKeys()
            _status.value = ApiKeyLoadStatus.EMPTY
        }
        pendingWriteJob?.cancel()
        pendingWriteJob = scope.launch(serializedIo) {
            store.clear()
            synchronized(stateLock) {
                _status.value = ApiKeyLoadStatus.EMPTY
            }
        }
    }
}
