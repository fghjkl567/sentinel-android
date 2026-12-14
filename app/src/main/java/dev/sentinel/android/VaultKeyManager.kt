package dev.sentinel.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.Closeable
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * PIN-bound wrapping for a randomly generated vault data-encryption key.
 *
 * This primitive is deliberately not wired into EventLogger yet. The current
 * journal format uses its legacy Android Keystore AES key until the complete,
 * crash-safe migration and session lifecycle are integrated.
 */
class VaultKeyManager(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val random = SecureRandom()

    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun initialize(pin: CharArray): Boolean {
        if (!validPin(pin)) {
            pin.fill('\u0000')
            return false
        }
        if (prefs.contains(KEY_SALT) || prefs.contains(KEY_NONCE) || prefs.contains(KEY_WRAPPED)) {
            pin.fill('\u0000')
            throw GeneralSecurityException("Vault key wrapping is already initialized")
        }

        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val dataKey = ByteArray(DATA_KEY_BYTES).also(random::nextBytes)
        var wrappingKey: ByteArray? = null
        var nonce: ByteArray? = null
        var wrapped: ByteArray? = null
        return try {
            wrappingKey = deriveWrappingKey(pin, salt, createPepper = true)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(wrappingKey, AES), random)
            nonce = cipher.iv
            if (nonce?.size != NONCE_BYTES) throw GeneralSecurityException("Unexpected wrapping nonce size")
            cipher.updateAAD(AAD)
            wrapped = cipher.doFinal(dataKey)
            prefs.edit()
                .putInt(KEY_VERSION, FORMAT_VERSION)
                .putString(KEY_SALT, salt.toHex())
                .putString(KEY_NONCE, nonce.toHex())
                .putString(KEY_WRAPPED, wrapped.toHex())
                .commit()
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
        if (!validPin(pin)) {
            pin.fill('\u0000')
            throw GeneralSecurityException("Invalid PIN format")
        }
        val version = prefs.getInt(KEY_VERSION, -1)
        val salt = prefs.getString(KEY_SALT, null)?.hexToBytes(SALT_BYTES)
        val nonce = prefs.getString(KEY_NONCE, null)?.hexToBytes(NONCE_BYTES)
        val wrapped = prefs.getString(KEY_WRAPPED, null)?.hexToBytes(DATA_KEY_BYTES + TAG_BYTES)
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
     * Removes the wrapped key and its independent Keystore pepper.
     * Call only after a persistent destruction latch has been committed.
     */
    @Synchronized
    @Throws(GeneralSecurityException::class)
    fun destroy(): Boolean {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(PEPPER_ALIAS)) keyStore.deleteEntry(PEPPER_ALIAS)
        val preferencesRemoved = prefs.edit()
            .remove(KEY_VERSION)
            .remove(KEY_SALT)
            .remove(KEY_NONCE)
            .remove(KEY_WRAPPED)
            .commit()
        return preferencesRemoved && !keyStore.containsAlias(PEPPER_ALIAS) &&
            !prefs.contains(KEY_SALT) && !prefs.contains(KEY_WRAPPED)
    }

    private fun deriveWrappingKey(pin: CharArray, salt: ByteArray, createPepper: Boolean): ByteArray {
        val spec = PBEKeySpec(pin, salt, PBKDF2_ITERATIONS, DERIVED_BITS)
        val derived = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(if (createPepper) getOrCreatePepper() else getExistingPepper())
            mac.doFinal(derived)
        } finally {
            derived.fill(0)
        }
    }

    private fun getExistingPepper(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        return keyStore.getKey(PEPPER_ALIAS, null) as? SecretKey
            ?: throw GeneralSecurityException("Vault PIN pepper is unavailable")
    }

    private fun getOrCreatePepper(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(PEPPER_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                PEPPER_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            ).setDigests(KeyProperties.DIGEST_SHA256).build()
        )
        return generator.generateKey()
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
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val PEPPER_ALIAS = "sentinel.vault.pin-pepper.v1"
        private const val KEY_VERSION = "version"
        private const val KEY_SALT = "salt"
        private const val KEY_NONCE = "nonce"
        private const val KEY_WRAPPED = "wrapped_key"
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
