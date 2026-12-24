package dev.sentinel.android

import android.content.Context
import android.content.SharedPreferences
import java.io.Closeable
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * PIN-bound wrapping for a randomly generated vault data-encryption key.
 *
 * EventLogger uses this through explicit PIN journal enrollment and unlock only.
 */
class VaultKeyManager internal constructor(context: Context, private val keys: KeyStoreBridge) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val destructionMarker = VaultDestructionMarker(context)
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val lock = context.applicationContext.getSharedPreferences(AppLockStore.FILE, Context.MODE_PRIVATE)
    private val random = SecureRandom()

    private fun combined() = FIELDS.any { lock.contains(PREFIX + it) }

    internal fun hasWrappingMetadata(): Boolean = combined() || legacyMetadata()

    private fun legacyMetadata(): Boolean =
        prefs.contains(KEY_VERSION) || prefs.contains(KEY_SALT) ||
            prefs.contains(KEY_NONCE) || prefs.contains(KEY_WRAPPED)

    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun initialize(pin: CharArray): Boolean {
        ensureAvailable(pin)
        if (!validPin(pin)) {
            pin.fill('\u0000')
            return false
        }
        if (hasWrappingMetadata()) {
            pin.fill('\u0000')
            throw GeneralSecurityException("Vault key wrapping is already initialized")
        }

        val editor = prefs.edit()
        stageWrapper(pin, ByteArray(DATA_KEY_BYTES).also(random::nextBytes), editor, "")
        var saved = false
        try {
            saved = editor.commit()
            return saved
        } finally {
            if (!saved) removeWrappingMetadata()
        }
    }

    private fun stageWrapper(
        pin: CharArray,
        dataKey: ByteArray,
        editor: SharedPreferences.Editor,
        prefix: String
    ) {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        var wrappingKey: ByteArray? = null
        var nonce: ByteArray? = null
        var wrapped: ByteArray? = null
        try {
            wrappingKey = deriveWrappingKey(pin, salt, createPepper = prefix.isEmpty())
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrappingKey, AES), random)
            nonce = cipher.iv
            if (nonce?.size != NONCE_BYTES) throw GeneralSecurityException("Unexpected wrapping nonce size")
            cipher.updateAAD(AAD)
            wrapped = cipher.doFinal(dataKey)
            ensureAvailable(pin)
            editor.putInt(prefix + KEY_VERSION, FORMAT_VERSION)
            editor.putString(prefix + KEY_SALT, salt.toHex())
            editor.putString(prefix + KEY_NONCE, nonce.toHex())
            editor.putString(prefix + KEY_WRAPPED, wrapped.toHex())
        } finally {
            pin.fill('\u0000')
            salt.fill(0)
            dataKey.fill(0)
            wrappingKey?.fill(0)
            nonce?.fill(0)
            wrapped?.fill(0)
        }
    }

    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun unlock(pin: CharArray): VaultSession {
        ensureAvailable(pin)
        if (!validPin(pin)) {
            pin.fill('\u0000')
            throw GeneralSecurityException("Invalid PIN format")
        }
        val useCombined = combined()
        val source = if (useCombined) lock else prefs
        val prefix = if (useCombined) PREFIX else ""
        val version = source.getInt(prefix + KEY_VERSION, -1)
        val salt = source.getString(prefix + KEY_SALT, null)?.hexToBytes(SALT_BYTES)
        val nonce = source.getString(prefix + KEY_NONCE, null)?.hexToBytes(NONCE_BYTES)
        val wrapped = source.getString(prefix + KEY_WRAPPED, null)?.hexToBytes(DATA_KEY_BYTES + TAG_BYTES)
        var wrappingKey: ByteArray? = null
        var dataKey: ByteArray? = null
        try {
            if (version != FORMAT_VERSION || salt?.size != SALT_BYTES ||
                nonce?.size != NONCE_BYTES || wrapped?.size != DATA_KEY_BYTES + TAG_BYTES
            ) {
                throw GeneralSecurityException("Vault key wrapping metadata is missing or malformed")
            }
            wrappingKey = deriveWrappingKey(pin, salt, createPepper = false)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(wrappingKey, AES),
                GCMParameterSpec(TAG_BITS, nonce)
            )
            cipher.updateAAD(AAD)
            dataKey = cipher.doFinal(wrapped)
            if (dataKey.size != DATA_KEY_BYTES) throw GeneralSecurityException("Invalid vault data key length")
            ensureAvailable(pin)
            return VaultSession(dataKey)
        } finally {
            pin.fill('\u0000')
            salt?.fill(0)
            nonce?.fill(0)
            wrapped?.fill(0)
            wrappingKey?.fill(0)
            dataKey?.fill(0)
        }
    }

    /**
     * Move the authenticated old wrapper beside the verifier before changing either.
     * Once combined fields exist, never fall back to the old file on corruption.
     * The caller holds the journal lock and commits both new values in one editor.
     */
    internal fun stagePinChange(
        old: CharArray,
        replacement: CharArray,
        editor: SharedPreferences.Editor,
        checkpoint: (AppLockStore.ChangePoint) -> Unit
    ) {
        unlock(old).use { session ->
            if (legacyMetadata()) {
                if (!combined()) {
                    val copy = lock.edit()
                    copy.putInt(PREFIX + KEY_VERSION, prefs.getInt(KEY_VERSION, -1))
                    for (field in listOf(KEY_SALT, KEY_NONCE, KEY_WRAPPED)) {
                        copy.putString(PREFIX + field, prefs.getString(field, null))
                    }
                    if (!lock.commitCredentials(copy, combinedFields)) throw java.io.IOException("Wrapper copy failed")
                    checkpoint(AppLockStore.ChangePoint.COPIED)
                }
                val cleanup = prefs.edit()
                FIELDS.forEach { cleanup.remove(it) }
                if (!prefs.commitCredentials(cleanup, FIELDS)) throw java.io.IOException("Wrapper cleanup failed")
                checkpoint(AppLockStore.ChangePoint.RETIRED)
            }
            ensureAvailable(replacement)
            stageWrapper(replacement, session.copyKeyMaterial(), editor, PREFIX)
        }
    }

    /**
     * Removes the wrapped key and its independent Keystore pepper.
     * Call only after a persistent destruction latch has been committed.
     */
    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun destroy(): Boolean {
        if (!keys.revoke(KeySlot.VAULT_PEPPER)) return false
        val cleared = if (combined()) {
            val editor = lock.edit()
            combinedFields.forEach { editor.remove(it) }
            editor.commit()
        } else true
        return removeWrappingMetadata() && cleared && !hasWrappingMetadata()
    }

    private fun removeWrappingMetadata(): Boolean = prefs.edit()
        .remove(KEY_VERSION)
        .remove(KEY_SALT)
        .remove(KEY_NONCE)
        .remove(KEY_WRAPPED)
        .commit()

    private fun deriveWrappingKey(pin: CharArray, salt: ByteArray, createPepper: Boolean): ByteArray {
        val derived = Pbkdf2HmacSha256.derive(pin, salt, PBKDF2_ITERATIONS, DERIVED_BITS / 8)
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(if (createPepper) getOrCreatePepper() else getExistingPepper())
            mac.doFinal(derived)
        } finally {
            derived.fill(0)
        }
    }

    private fun getExistingPepper(): SecretKey =
        keys.read(KeySlot.VAULT_PEPPER) ?: throw GeneralSecurityException("Vault PIN pepper is unavailable")

    private fun getOrCreatePepper(): SecretKey =
        keys.read(KeySlot.VAULT_PEPPER) ?: keys.create(KeySlot.VAULT_PEPPER)

    // Check again after the expensive derivation in case destruction began meanwhile.
    private fun ensureAvailable(pin: CharArray) {
        if (destructionMarker.present) {
            pin.fill('\u0000')
            throw GeneralSecurityException("Vault is permanently disabled on this installation")
        }
    }

    private fun validPin(pin: CharArray): Boolean =
        pin.size in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all(Char::isDigit)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(maxBytes: Int): ByteArray? = runCatching {
        require(length == maxBytes * 2)
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }.getOrNull()

    class VaultSession internal constructor(keyMaterial: ByteArray) : Closeable {
        private var key: ByteArray? = keyMaterial.copyOf()

        @Synchronized
        internal fun copyKeyMaterial(): ByteArray =
            key?.copyOf() ?: throw IllegalStateException("Vault session is closed")

        @Synchronized
        override fun close() {
            key?.fill(0)
            key = null
        }

        @Synchronized
        fun isClosed(): Boolean = key == null
    }

    companion object {
        private const val PREFERENCES = "sentinel_vault_key_wrap"
        private const val KEY_VERSION = "version"
        private const val KEY_SALT = "salt"
        private const val KEY_NONCE = "nonce"
        private const val KEY_WRAPPED = "wrapped_key"
        private const val PREFIX = "vault_"
        private val FIELDS = listOf(KEY_VERSION, KEY_SALT, KEY_NONCE, KEY_WRAPPED)
        internal val combinedFields = FIELDS.map { PREFIX + it }
        private const val FORMAT_VERSION = 1
        private const val MIN_PIN_LENGTH = 6
        private const val MAX_PIN_LENGTH = 12
        private const val PBKDF2_ITERATIONS = 310_000
        private const val DERIVED_BITS = 256
        private const val SALT_BYTES = 16
        private const val NONCE_BYTES = 12
        private const val DATA_KEY_BYTES = 32
        private const val TAG_BITS = 128
        private const val TAG_BYTES = TAG_BITS / 8
        private const val AES = "AES"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private val AAD = "SENTINEL-VAULT-KEY-WRAP-V1".toByteArray(Charsets.US_ASCII)
    }
}
