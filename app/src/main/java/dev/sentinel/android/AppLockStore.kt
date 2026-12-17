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

class AppLockStore(context: Context) {
    private val prefs = context.getSharedPreferences("sentinel_lock", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)
    val autoLockEnabled: Boolean get() = prefs.getBoolean(KEY_AUTO_LOCK, true)
    val autoLockTimeoutMs: Long get() = prefs.getLong(KEY_AUTO_LOCK_TIMEOUT, 60_000L)
    val stopMicOnBackground: Boolean get() = prefs.getBoolean(KEY_STOP_MIC, true)
    val backgroundedAtMs: Long get() = prefs.getLong(KEY_BACKGROUND_AT, 0L)

    
    val shouldLockOnLaunch: Boolean
        get() {
            if (!isEnabled) return false
            if (prefs.getBoolean(KEY_MANUAL_LOCKED, false)) return true
            if (!autoLockEnabled) return false
            val wall = backgroundedAtMs
            val monotonic = prefs.getLong(KEY_BACKGROUND_ELAPSED, 0L)
            // A reversed clock or missing monotonic timestamp cannot extend an unlocked session.
            return graceExpired(wall, System.currentTimeMillis(), autoLockTimeoutMs) ||
                graceExpired(monotonic, android.os.SystemClock.elapsedRealtime(), autoLockTimeoutMs)
        }

    fun setAutoLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOCK, enabled).apply()
    }

    fun setAutoLockTimeoutMs(timeoutMs: Long) {
        require(timeoutMs in AUTO_LOCK_TIMEOUTS_MS)
        prefs.edit().putLong(KEY_AUTO_LOCK_TIMEOUT, timeoutMs).apply()
    }

    fun setStopMicOnBackground(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STOP_MIC, enabled).apply()
    }

    // Explicit locking is independent of the automatic-lock timeout.
    fun markManuallyLocked(): Boolean =
        prefs.edit().putBoolean(KEY_MANUAL_LOCKED, true).commit()

    fun markBackgrounded() {
        prefs.edit().putLong(KEY_BACKGROUND_AT, System.currentTimeMillis())
            .putLong(KEY_BACKGROUND_ELAPSED, android.os.SystemClock.elapsedRealtime()).commit()
    }

    fun clearBackgroundTimestamp() {
        prefs.edit().remove(KEY_BACKGROUND_AT).remove(KEY_BACKGROUND_ELAPSED).commit()
    }

    fun configure(pin: CharArray): Boolean = withPin(pin, false) { configureChecked(pin) }

    fun verify(pin: CharArray): VerifyResult =
        withPin<VerifyResult>(pin, VerifyResult.StorageError) { verifyChecked(pin) }

    // Preference type errors and unavailable Keystore providers must leave the gate closed.
    // Include metadata reads and random generation in the cleanup boundary.
    private inline fun <T> withPin(pin: CharArray, failure: T, operation: () -> T): T = try {
        operation()
    } catch (_: java.security.GeneralSecurityException) {
        failure
    } catch (_: java.io.IOException) {
        failure
    } catch (_: java.security.ProviderException) {
        failure
    } catch (_: ClassCastException) {
        failure
    } finally {
        pin.fill('\u0000')
    }

    private fun configureChecked(pin: CharArray): Boolean {
        if (pin.size < MIN_PIN_LENGTH || pin.size > MAX_PIN_LENGTH || pin.any { !it.isDigit() }) {
            return false
        }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        var verifier: ByteArray? = null
        return try {
            val computedVerifier = deriveVerifier(pin, salt, createKey = true)
            verifier = computedVerifier
            prefs.edit()
                .putString(KEY_SALT, salt.toHex())
                .putString(KEY_VERIFIER, computedVerifier.toHex())
                .putBoolean(KEY_ENABLED, true)
                .putLong(KEY_NEXT_ALLOWED, 0L)
                .putInt(KEY_FAILURES, 0)
                .commit()
        } finally {
            salt.fill(0)
            verifier?.fill(0)
        }
    }

    private fun verifyChecked(pin: CharArray): VerifyResult {
        if (!isEnabled) {
            return VerifyResult.NotConfigured
        }
        val now = System.currentTimeMillis()
        val nextAllowed = prefs.getLong(KEY_NEXT_ALLOWED, 0L)
        if (now < nextAllowed) {
            return VerifyResult.RateLimited(nextAllowed - now)
        }
        val salt = prefs.getString(KEY_SALT, null)?.hexToBytes(SALT_BYTES)
        val expected = prefs.getString(KEY_VERIFIER, null)?.hexToBytes(DERIVED_BITS / 8)
        if (salt == null || expected == null ||
            salt.size != SALT_BYTES || expected.size != DERIVED_BITS / 8
        ) {
            salt?.fill(0)
            expected?.fill(0)
            return VerifyResult.StorageError
        }
        var actual: ByteArray? = null
        try {
            actual = deriveVerifier(pin, salt, createKey = false)
            val matches = MessageDigest.isEqual(expected, actual)
            if (matches) {
                val editor = prefs.edit().putInt(KEY_FAILURES, 0).putLong(KEY_NEXT_ALLOWED, 0L)
                if (prefs.getBoolean(KEY_MANUAL_LOCKED, false)) {
                    // Do not report unlock if the persistent latch could not be cleared.
                    if (!editor.putBoolean(KEY_MANUAL_LOCKED, false).commit()) {
                        prefs.edit().putBoolean(KEY_MANUAL_LOCKED, true).apply()
                        return VerifyResult.StorageError
                    }
                } else {
                    editor.apply()
                }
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
        } finally {
            salt.fill(0)
            expected.fill(0)
            actual?.fill(0)
        }
    }

    private fun deriveVerifier(pin: CharArray, salt: ByteArray, createKey: Boolean): ByteArray {
        val key = hmacKey(createKey)
        val derived = Pbkdf2HmacSha256.derive(pin, salt, PBKDF2_ITERATIONS, DERIVED_BITS / 8)
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(key)
            mac.doFinal(derived)
        } finally {
            derived.fill(0)
        }
    }

    private fun hmacKey(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) throw java.security.GeneralSecurityException("PIN key unavailable")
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
    private fun String.hexToBytes(maxBytes: Int): ByteArray? = runCatching {
        require(length % 2 == 0 && length <= maxBytes * 2)
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }.getOrNull()

    companion object {
        val AUTO_LOCK_TIMEOUTS_MS = listOf(0L, 60_000L, 300_000L, 900_000L, 1_800_000L, 3_600_000L)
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
        private const val KEY_AUTO_LOCK = "auto_lock_enabled"
        private const val KEY_AUTO_LOCK_TIMEOUT = "auto_lock_timeout_ms"
        private const val KEY_STOP_MIC = "stop_mic_on_background"
        internal fun graceExpired(start: Long, now: Long, timeout: Long): Boolean =
            start <= 0L || now < start || now - start >= timeout

        private const val KEY_BACKGROUND_ELAPSED = "backgrounded_elapsed_ms"
        private const val KEY_BACKGROUND_AT = "backgrounded_at_ms"
        private const val KEY_MANUAL_LOCKED = "manual_locked"
    }
}
