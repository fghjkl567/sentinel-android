package dev.sentinel.android

import android.content.Context
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Restricted read-only allowlist for Guest PIN mode (0.4 / 0.45).
 * Guest access never duplicates the encrypted vault or imported files; it strictly restricts
 * which non-sensitive diagnostic views are visible in memory.
 */
data class GuestAccessScope(
    val allowedSections: Set<String> = DEFAULT_ALLOWED_SECTIONS,
    val vaultReadable: Boolean = false,
    val apiKeysReadable: Boolean = false,
    val cellDatabaseReadable: Boolean = false,
    val exportsAllowed: Boolean = false
) {
    fun isSectionAllowed(sectionId: String): Boolean = sectionId in allowedSections

    companion object {
        val DEFAULT_ALLOWED_SECTIONS: Set<String> = setOf(
            "profile",
            "hygiene",
            "radio",
            "appearance"
        )
        val DEFAULT = GuestAccessScope()
    }
}

internal sealed interface AuthRoute {
    data object Primary : AuthRoute
    data object Duress : AuthRoute
    data class Guest(val scope: GuestAccessScope) : AuthRoute
    data object Invalid : AuthRoute
    data class RateLimited(val retryAfterMs: Long) : AuthRoute
    data object Unavailable : AuthRoute
}

/**
 * Manages optional Duress PIN and Guest PIN verifiers alongside AppLockStore without weakening
 * AppLockStore or creating duplicate vaults.
 *
 * Invariants:
 * - Disabled by default.
 * - Setup and verification NEVER erase keys or data.
 * - Duress PIN cannot equal Primary PIN (or Guest PIN) and requires explicit acknowledgement of
 *   irreversible consequences.
 * - Guest PIN grants only a restricted allowlisted view without duplicating any storage.
 */
internal class DuressAndGuestPinStore internal constructor(
    private val context: Context,
    private val keys: KeyStoreBridge,
    private val appLock: AppLockStore = AppLockStore(context, keys),
    private val attemptTimeMs: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    private val destructionMarker = VaultDestructionMarker(context)
    private val random = SecureRandom()

    val isDuressConfigured: Boolean get() = prefs.getBoolean(KEY_DURESS_ENABLED, false)
    val isGuestConfigured: Boolean get() = prefs.getBoolean(KEY_GUEST_ENABLED, false)

    fun configureDuressPin(
        currentPrimary: CharArray,
        duress: CharArray,
        duressConfirm: CharArray,
        consequencesAccepted: Boolean
    ): Boolean = synchronized(EventLogger.LOCK) {
        val primaryForCheck = currentPrimary.copyOf()
        val primaryForPolicy = currentPrimary.copyOf()
        val primaryForPolicyAgain = currentPrimary.copyOf()
        val duressForPolicy = duress.copyOf()
        val duressConfirmForPolicy = duressConfirm.copyOf()
        try {
            if (destructionMarker.present || !appLock.isEnabled) return@synchronized false
            if (!DuressPinPolicy.validateSetup(
                    primaryForPolicy,
                    primaryForPolicyAgain,
                    duressForPolicy,
                    duressConfirmForPolicy,
                    consequencesAccepted
                )
            ) return@synchronized false
            if (appLock.verify(primaryForCheck) != AppLockStore.VerifyResult.Success) {
                return@synchronized false
            }
            if (isGuestConfigured && matchesStored(KEY_GUEST_SALT, KEY_GUEST_VERIFIER, duress)) {
                return@synchronized false
            }
            storeVerifier(KEY_DURESS_ENABLED, KEY_DURESS_SALT, KEY_DURESS_VERIFIER, duress)
        } catch (_: Exception) {
            false
        } finally {
            currentPrimary.fill('\u0000')
            duress.fill('\u0000')
            duressConfirm.fill('\u0000')
            primaryForCheck.fill('\u0000')
            primaryForPolicy.fill('\u0000')
            primaryForPolicyAgain.fill('\u0000')
            duressForPolicy.fill('\u0000')
            duressConfirmForPolicy.fill('\u0000')
        }
    }

    fun disableDuressPin(currentPrimary: CharArray): Boolean = synchronized(EventLogger.LOCK) {
        try {
            if (destructionMarker.present) return@synchronized false
            if (appLock.verify(currentPrimary) != AppLockStore.VerifyResult.Success) return@synchronized false
            prefs.edit()
                .remove(KEY_DURESS_ENABLED)
                .remove(KEY_DURESS_SALT)
                .remove(KEY_DURESS_VERIFIER)
                .commit()
        } catch (_: Exception) {
            false
        } finally {
            currentPrimary.fill('\u0000')
        }
    }

    fun configureGuestPin(
        currentPrimary: CharArray,
        guest: CharArray,
        guestConfirm: CharArray
    ): Boolean = synchronized(EventLogger.LOCK) {
        val primaryForCheck = currentPrimary.copyOf()
        val primaryForPolicy = currentPrimary.copyOf()
        val primaryForPolicyAgain = currentPrimary.copyOf()
        val guestForPolicy = guest.copyOf()
        val guestConfirmForPolicy = guestConfirm.copyOf()
        try {
            if (destructionMarker.present || !appLock.isEnabled) return@synchronized false
            if (!DuressPinPolicy.validateSetup(
                    primaryForPolicy,
                    primaryForPolicyAgain,
                    guestForPolicy,
                    guestConfirmForPolicy,
                    consequencesAccepted = true
                )
            ) return@synchronized false
            if (appLock.verify(primaryForCheck) != AppLockStore.VerifyResult.Success) {
                return@synchronized false
            }
            if (isDuressConfigured && matchesStored(KEY_DURESS_SALT, KEY_DURESS_VERIFIER, guest)) {
                return@synchronized false
            }
            storeVerifier(KEY_GUEST_ENABLED, KEY_GUEST_SALT, KEY_GUEST_VERIFIER, guest)
        } catch (_: Exception) {
            false
        } finally {
            currentPrimary.fill('\u0000')
            guest.fill('\u0000')
            guestConfirm.fill('\u0000')
            primaryForCheck.fill('\u0000')
            primaryForPolicy.fill('\u0000')
            primaryForPolicyAgain.fill('\u0000')
            guestForPolicy.fill('\u0000')
            guestConfirmForPolicy.fill('\u0000')
        }
    }

    fun disableGuestPin(currentPrimary: CharArray): Boolean = synchronized(EventLogger.LOCK) {
        try {
            if (destructionMarker.present) return@synchronized false
            if (appLock.verify(currentPrimary) != AppLockStore.VerifyResult.Success) return@synchronized false
            prefs.edit()
                .remove(KEY_GUEST_ENABLED)
                .remove(KEY_GUEST_SALT)
                .remove(KEY_GUEST_VERIFIER)
                .commit()
        } catch (_: Exception) {
            false
        } finally {
            currentPrimary.fill('\u0000')
        }
    }

    /** Clears secondary Duress & Guest PIN verifiers when the primary PIN itself is disabled. */
    internal fun clearSecondaryPinsAfterPrimaryRemoved(): Boolean = synchronized(EventLogger.LOCK) {
        if (destructionMarker.present || appLock.isEnabled) return@synchronized false
        prefs.edit()
            .remove(KEY_DURESS_ENABLED)
            .remove(KEY_DURESS_SALT)
            .remove(KEY_DURESS_VERIFIER)
            .remove(KEY_GUEST_ENABLED)
            .remove(KEY_GUEST_SALT)
            .remove(KEY_GUEST_VERIFIER)
            .commit()
    }

    /**
     * Routes an unlock attempt without ever triggering destruction directly.
     * Caller decides whether to unlock primary, enter Guest restricted view, or invoke
     * DuressDestructionCoordinator.
     */
    fun authenticate(pin: CharArray): AuthRoute = synchronized(EventLogger.LOCK) {
        val candidate = pin.copyOf()
        try {
            if (destructionMarker.present || !appLock.isEnabled) return@synchronized AuthRoute.Unavailable
            val retryAfter = currentRateLimitRemainingMs()
            if (retryAfter > 0L) return@synchronized AuthRoute.RateLimited(retryAfter)

            val duressVerifier = if (isDuressConfigured) {
                DuressPinPolicy.Verifier { matchesStored(KEY_DURESS_SALT, KEY_DURESS_VERIFIER, it) }
            } else null
            val primaryVerifier = DuressPinPolicy.Verifier { matchesPrimaryReadOnly(it) }

            val trial = DuressPinPolicy.trial(
                pin = candidate.copyOf(),
                primary = primaryVerifier,
                duress = duressVerifier,
                retryAfterMs = 0L
            )
            val guestMatches = isGuestConfigured && runCatching {
                matchesStored(KEY_GUEST_SALT, KEY_GUEST_VERIFIER, candidate)
            }.getOrDefault(false)

            when (trial) {
                DuressPinPolicy.Trial.PRIMARY -> {
                    if (guestMatches) return@synchronized AuthRoute.Unavailable
                    when (val res = appLock.verify(candidate.copyOf())) {
                        AppLockStore.VerifyResult.Success -> AuthRoute.Primary
                        is AppLockStore.VerifyResult.RateLimited -> AuthRoute.RateLimited(res.retryAfterMs)
                        AppLockStore.VerifyResult.Invalid -> AuthRoute.Invalid
                        else -> AuthRoute.Unavailable
                    }
                }
                DuressPinPolicy.Trial.DURESS -> {
                    if (guestMatches) AuthRoute.Unavailable else AuthRoute.Duress
                }
                DuressPinPolicy.Trial.RATE_LIMITED -> AuthRoute.RateLimited(currentRateLimitRemainingMs())
                DuressPinPolicy.Trial.UNAVAILABLE -> AuthRoute.Unavailable
                DuressPinPolicy.Trial.INVALID -> {
                    if (guestMatches) {
                        AuthRoute.Guest(GuestAccessScope.DEFAULT)
                    } else {
                        // Record failed attempt through AppLockStore so rate limiting stays unified.
                        when (val res = appLock.verify(candidate.copyOf())) {
                            is AppLockStore.VerifyResult.RateLimited -> AuthRoute.RateLimited(res.retryAfterMs)
                            AppLockStore.VerifyResult.Invalid -> AuthRoute.Invalid
                            else -> AuthRoute.Unavailable
                        }
                    }
                }
            }
        } catch (_: Exception) {
            AuthRoute.Unavailable
        } finally {
            pin.fill('\u0000')
            candidate.fill('\u0000')
        }
    }

    internal fun clearAllSecondaryPins(): Boolean = synchronized(EventLogger.LOCK) {
        prefs.edit().clear().commit()
    }

    private fun currentRateLimitRemainingMs(): Long {
        val lockPrefs = context.applicationContext.getSharedPreferences(AppLockStore.FILE, Context.MODE_PRIVATE)
        val nextAllowed = lockPrefs.getLong("next_allowed", 0L)
        val now = attemptTimeMs()
        return (nextAllowed - now).coerceAtLeast(0L)
    }

    private fun matchesPrimaryReadOnly(pin: CharArray): Boolean {
        val lockPrefs = context.applicationContext.getSharedPreferences(AppLockStore.FILE, Context.MODE_PRIVATE)
        val salt = lockPrefs.getString("salt", null)?.hexToBytes(SALT_BYTES)
            ?: throw IllegalStateException("Primary salt missing")
        val expected = lockPrefs.getString("verifier", null)?.hexToBytes(DERIVED_BYTES)
            ?: throw IllegalStateException("Primary verifier missing")
        var actual: ByteArray? = null
        return try {
            actual = deriveVerifier(pin, salt, PRIMARY_PBKDF2_ITERATIONS)
            MessageDigest.isEqual(expected, actual)
        } finally {
            salt.fill(0)
            expected.fill(0)
            actual?.fill(0)
        }
    }

    private fun storeVerifier(enabledKey: String, saltKey: String, verifierKey: String, pin: CharArray): Boolean {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        var verifier: ByteArray? = null
        return try {
            verifier = deriveVerifier(pin, salt)
            prefs.edit()
                .putBoolean(enabledKey, true)
                .putString(saltKey, salt.toHex())
                .putString(verifierKey, verifier.toHex())
                .commit()
        } finally {
            salt.fill(0)
            verifier?.fill(0)
        }
    }

    private fun matchesStored(saltKey: String, verifierKey: String, pin: CharArray): Boolean {
        val salt = prefs.getString(saltKey, null)?.hexToBytes(SALT_BYTES)
            ?: throw IllegalStateException("Secondary salt missing")
        val expected = prefs.getString(verifierKey, null)?.hexToBytes(DERIVED_BYTES)
            ?: throw IllegalStateException("Secondary verifier missing")
        var actual: ByteArray? = null
        return try {
            actual = deriveVerifier(pin, salt)
            MessageDigest.isEqual(expected, actual)
        } finally {
            salt.fill(0)
            expected.fill(0)
            actual?.fill(0)
        }
    }

    private fun deriveVerifier(
        pin: CharArray,
        salt: ByteArray,
        iterations: Int = SECONDARY_PBKDF2_ITERATIONS
    ): ByteArray {
        val key: SecretKey = keys.read(KeySlot.LOCK_VERIFIER)
            ?: throw GeneralSecurityException("PIN HMAC key unavailable")
        val derived = Pbkdf2HmacSha256.derive(pin, salt, iterations, DERIVED_BYTES)
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(key)
            mac.doFinal(derived)
        } finally {
            derived.fill(0)
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(expectedBytes: Int): ByteArray? = runCatching {
        require(length == expectedBytes * 2)
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }.getOrNull()

    companion object {
        private const val PREFS_FILE = "sentinel_duress_guest_lock"
        private const val KEY_DURESS_ENABLED = "duress_enabled"
        private const val KEY_DURESS_SALT = "duress_salt_v1"
        private const val KEY_DURESS_VERIFIER = "duress_verifier_v1"
        private const val KEY_GUEST_ENABLED = "guest_enabled"
        private const val KEY_GUEST_SALT = "guest_salt_v1"
        private const val KEY_GUEST_VERIFIER = "guest_verifier_v1"
        private const val SALT_BYTES = 16
        private const val DERIVED_BYTES = 32
        private const val PRIMARY_PBKDF2_ITERATIONS = 310_000
        private const val SECONDARY_PBKDF2_ITERATIONS = 120_000
    }
}
