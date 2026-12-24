package dev.sentinel.android

/**
 * Pure decision layer. Neither setup nor verification can open or erase a vault.
 * The caller owns authentication, persistent attempt accounting and key storage.
 */
internal object DuressPinPolicy {
    enum class Trial { PRIMARY, DURESS, INVALID, RATE_LIMITED, UNAVAILABLE }

    /** Read-only verifier. It must not update counters, change locks or consume its input. */
    fun interface Verifier {
        fun matches(pin: CharArray): Boolean
    }

    /** Consumes all four buffers. Success only validates the proposed pair. */
    fun validateSetup(
        primary: CharArray,
        primaryAgain: CharArray,
        duress: CharArray,
        duressAgain: CharArray,
        consequencesAccepted: Boolean
    ): Boolean = try {
        consequencesAccepted && valid(primary) && valid(duress) &&
            primary.contentEquals(primaryAgain) && duress.contentEquals(duressAgain) &&
            !primary.contentEquals(duress)
    } finally {
        primary.fill('\u0000')
        primaryAgain.fill('\u0000')
        duress.fill('\u0000')
        duressAgain.fill('\u0000')
    }

    /** Null means explicitly disabled. Missing or corrupt enabled records must fail closed. */
    fun trial(
        pin: CharArray,
        primary: Verifier,
        duress: Verifier?,
        retryAfterMs: Long
    ): Trial = try {
        when {
            retryAfterMs < 0 -> Trial.UNAVAILABLE
            retryAfterMs > 0 -> Trial.RATE_LIMITED
            !valid(pin) -> Trial.INVALID
            else -> {
                // Always evaluate both configured verifiers before selecting a route.
                val normal = primary.matches(pin)
                val emergency = duress?.matches(pin) ?: false
                when {
                    normal && emergency -> Trial.UNAVAILABLE
                    normal -> Trial.PRIMARY
                    emergency -> Trial.DURESS
                    else -> Trial.INVALID
                }
            }
        }
    } catch (_: java.security.GeneralSecurityException) {
        Trial.UNAVAILABLE
    } catch (_: IllegalStateException) {
        Trial.UNAVAILABLE
    } finally {
        pin.fill('\u0000')
    }

    private fun valid(pin: CharArray) =
        pin.size in AppLockStore.MIN_PIN_LENGTH..AppLockStore.MAX_PIN_LENGTH &&
            pin.all { it in '0'..'9' }
}
