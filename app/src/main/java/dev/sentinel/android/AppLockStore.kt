package dev.sentinel.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Local app-lock verifier. The PIN is never persisted.
 *
 * PBKDF2 slows offline guessing; the derived value is additionally keyed with
 * a non-exportable Android Keystore HMAC key. This is an app gate, not a
 * substitute for Android's device lock or a complete encrypted-vault design.
 */
class AppLockStore(context: Context) {
    private val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)

    fun configure(pin: CharArray): Boolean {
        if (pin.size < MIN_PIN_LENGTH || pin.size > MAX_PIN_LENGTH || pin.any { !it.isDigit() }) {
            pin.fill('\u0000')
            return false
        }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val verifier = deriveVerifier(pin, salt)
        pin.fill('\u0000')
        prefs.edit()
            .putString(KEY_SALT, salt.toHex())
            .putString(KEY_VERIFIER, verifier.toHex())
            .putBoolean(KEY_ENABLED, true)
            .putLong(KEY_NEXT_ALLOWED, 0L)
            .putInt(KEY_FAILURES, 0)
            .commit()
        return true
    }

    fun verify(pin: CharArray): VerifyResult {
        if (!isEnabled) {
            pin.fill('\u0000')
            return VerifyResult.NotConfigured
        }
        val now = System.currentTimeMillis()
        val nextAllowed = prefs.getLong(KEY_NEXT_ALLOWED, 0L)
        if (now < nextAllowed) {
            pin.fill('\u0000')
            return VerifyResult.RateLimited(nextAllowed - now)
        }
        val salt = prefs.getString(KEY_SALT, null)?.hexToBytes()
        val expected = prefs.getString(KEY_VERIFIER, null)?.hexToBytes()
        if (salt == null || expected == null) {
            pin.fill('\u0000')
            return VerifyResult.StorageError
        }
        val actual = deriveVerifier(pin, salt)
        pin.fill('\u0000')
        val matches = MessageDigest.isEqual(expected, actual)
        if (matches) {
            prefs.edit().putInt(KEY_FAILURES, 0).putLong(KEY_NEXT_ALLOWED, 0L).apply()
            return VerifyResult.Success
        }
        val failures = prefs.getInt(KEY_FAILURES, 0) + 1
        val delaySeconds = when {
            failures < 3 -> 0L
            failures < 5 -> 2L
            failures < 8 -> 10L
            failures < 12 -> 30L
            else -> 60L
        }
        prefs.edit()
            .putInt(KEY_FAILURES, failures)
            .putLong(KEY_NEXT_ALLOWED, now + delaySeconds * 1000L)
            .apply()
        return VerifyResult.Invalid
    }

    private fun deriveVerifier(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, PBKDF2_ITERATIONS, DERIVED_BITS)
        val derived = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(getOrCreateHmacKey())
            mac.doFinal(derived)
        } finally {
            derived.fill(0)
        }
    }

    private fun getOrCreateHmacKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        )
        return generator.generateKey()
    }

    sealed interface VerifyResult {
        data object Success : VerifyResult
        data object Invalid : VerifyResult
        data object NotConfigured : VerifyResult
        data object StorageError : VerifyResult
        data class RateLimited(val retryAfterMs: Long) : VerifyResult
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes(): ByteArray? = runCatching {
        require(length % 2 == 0)
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }.getOrNull()

    companion object {
        const val MIN_PIN_LENGTH = 6
        const val MAX_PIN_LENGTH = 12
        private const val PBKDF2_ITERATIONS = 310_000
        private const val DERIVED_BITS = 256
        private const val SALT_BYTES = 16
        private const val KEY_ALIAS = "sentinel.app-lock.hmac.v1"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SALT = "salt"
        private const val KEY_VERIFIER = "verifier"
        private const val KEY_FAILURES = "failures"
        private const val KEY_NEXT_ALLOWED = "next_allowed"
    }
}
