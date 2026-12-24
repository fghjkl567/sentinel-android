package dev.sentinel.android

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKey

class AppLockStore internal constructor(
    private val context: Context,
    private val keys: KeyStoreBridge,
    private val attemptTimeMs: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val destructionMarker = VaultDestructionMarker(context)
    private val random = SecureRandom()

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)
    val autoLockEnabled: Boolean get() = prefs.getBoolean(KEY_AUTO_LOCK, true)
    val autoLockTimeoutMs: Long get() = prefs.getLong(KEY_AUTO_LOCK_TIMEOUT, 60_000L)
    val stopMicOnBackground: Boolean get() = prefs.getBoolean(KEY_STOP_MIC, true)
    val backgroundedAtMs: Long get() = prefs.getLong(KEY_BACKGROUND_AT, 0L)

    
    val shouldLockOnLaunch: Boolean
        get() {
            if (destructionMarker.present) return true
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

    fun configure(pin: CharArray): Boolean = synchronized(EventLogger.LOCK) {
        withPin(pin, false) { !isEnabled && configureChecked(pin) }
    }

    fun verify(pin: CharArray): VerifyResult =
        synchronized(EventLogger.LOCK) {
            withPin<VerifyResult>(pin, VerifyResult.StorageError) { verifyChecked(pin) }
        }

    internal fun canDisable(): Boolean = !destructionMarker.present && isEnabled &&
        !VaultKeyManager(context, keys).hasWrappingMetadata() && !EventLogger(context, keys).requiresPin()

    internal fun disablePin(current: CharArray): VerifyResult = synchronized(EventLogger.LOCK) {
        withPin<VerifyResult>(current, VerifyResult.StorageError) {
            val authenticated = verifyChecked(current, unlock = false)
            if (authenticated != VerifyResult.Success) return@withPin authenticated
            if (!canDisable()) return@withPin VerifyResult.StorageError
            val fields = listOf(KEY_ENABLED, KEY_SALT, KEY_VERIFIER, KEY_MANUAL_LOCKED)
            val editor = prefs.edit()
            fields.forEach { editor.remove(it) }
            if (prefs.commitCredentials(editor, fields)) VerifyResult.Success else VerifyResult.StorageError
        }
    }

    internal enum class ChangePoint { COPIED, RETIRED, PREPARED, COMMITTED }

    internal fun changePin(
        current: CharArray,
        replacement: CharArray,
        confirmation: CharArray,
        checkpoint: (ChangePoint) -> Unit = {}
    ): VerifyResult = synchronized(EventLogger.LOCK) {
        try {
            if (replacement.size !in MIN_PIN_LENGTH..MAX_PIN_LENGTH ||
                replacement.any { it !in '0'..'9' } || !replacement.contentEquals(confirmation) ||
                current.contentEquals(replacement)
            ) return@synchronized VerifyResult.Invalid
            withPin<VerifyResult>(current, VerifyResult.StorageError) {
                val authenticated = verifyChecked(current, unlock = false)
                if (authenticated != VerifyResult.Success) return@withPin authenticated
                val manager = VaultKeyManager(context, keys)
                val editor = prefs.edit()
                if (manager.hasWrappingMetadata() || EventLogger(context, keys).requiresPin()) {
                    manager.stagePinChange(current, replacement.copyOf(), editor, checkpoint)
                }
                stageVerifier(replacement, editor, createKey = false)
                editor.putBoolean(KEY_MANUAL_LOCKED, true)
                checkpoint(ChangePoint.PREPARED)
                val fields = VaultKeyManager.combinedFields + listOf(KEY_SALT, KEY_VERIFIER, KEY_MANUAL_LOCKED)
                if (!prefs.commitCredentials(editor, fields)) return@withPin VerifyResult.StorageError
                checkpoint(ChangePoint.COMMITTED)
                VerifyResult.Success
            }
        } finally {
            current.fill('\u0000')
            replacement.fill('\u0000')
            confirmation.fill('\u0000')
        }
    }

    // Preference type errors and unavailable Keystore providers must leave the gate closed.
    // Include metadata reads and random generation in the cleanup boundary.
    private inline fun <T> withPin(pin: CharArray, failure: T, operation: () -> T): T = try {
        if (destructionMarker.present) failure else operation()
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
        val editor = prefs.edit()
        stageVerifier(pin, editor, createKey = true)
        editor.putBoolean(KEY_ENABLED, true)
        editor.putLong(KEY_NEXT_ALLOWED, 0L)
        editor.putInt(KEY_FAILURES, 0)
        return prefs.commitCredentials(
            editor, listOf(KEY_ENABLED, KEY_SALT, KEY_VERIFIER, KEY_NEXT_ALLOWED, KEY_FAILURES)
        )
    }

    private fun stageVerifier(pin: CharArray, editor: android.content.SharedPreferences.Editor, createKey: Boolean) {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        var verifier: ByteArray? = null
        try {
            verifier = deriveVerifier(pin, salt, createKey)
            editor.putString(KEY_SALT, salt.toHex())
            editor.putString(KEY_VERIFIER, verifier.toHex())
        } finally {
            salt.fill(0)
            verifier?.fill(0)
        }
    }

    private fun verifyChecked(pin: CharArray, unlock: Boolean = true): VerifyResult {
        if (!isEnabled) {
            return VerifyResult.NotConfigured
        }
        val now = attemptTimeMs()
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
                if (unlock && prefs.getBoolean(KEY_MANUAL_LOCKED, false)) {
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
                .putLong(KEY_NEXT_ALLOWED, attemptTimeMs() + delaySeconds * 1000L)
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
        keys.read(KeySlot.LOCK_VERIFIER)?.let { return it }
        if (!create) throw java.security.GeneralSecurityException("PIN key unavailable")
        return keys.create(KeySlot.LOCK_VERIFIER)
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
        internal const val FILE = "sentinel_lock"
        val AUTO_LOCK_TIMEOUTS_MS = listOf(0L, 60_000L, 300_000L, 900_000L, 1_800_000L, 3_600_000L)
        const val MIN_PIN_LENGTH = 6
        const val MAX_PIN_LENGTH = 12
        private const val PBKDF2_ITERATIONS = 310_000
        private const val DERIVED_BITS = 256
        private const val SALT_BYTES = 16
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
