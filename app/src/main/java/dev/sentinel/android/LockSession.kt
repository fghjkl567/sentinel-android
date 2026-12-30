package dev.sentinel.android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/** Owned by the UI thread. Only verification and vault I/O run off-thread. */
internal class LockSession {
    val capture = CaptureOwner()
    var cellRead: Job? = null
    var externalLookup: Job? = null
    private var current = Any()
    private var journal: EventLogger? = null

    fun ticket(): Any = current

    fun accepts(ticket: Any): Boolean = ticket === current

    fun logger(base: EventLogger): EventLogger = journal ?: base

    fun closePinJournal() {
        journal?.close()
        journal = null
    }

    fun invalidate() {
        current = Any()
        capture.stop()
        cellRead?.cancel()
        cellRead = null
        externalLookup?.cancel()
        externalLookup = null
        journal?.close()
        journal = null
    }

    /** Normal unlock never enrolls a journal. Enrollment requires fresh app authentication. */
    suspend fun unlock(
        pin: CharArray,
        lock: AppLockStore,
        base: EventLogger,
        enrollJournal: Boolean = false
    ): AppLockStore.VerifyResult {
        val attempt = ticket()
        var opened: EventLogger? = null
        try {
            val result = withContext(Dispatchers.IO) {
                synchronized(EventLogger.LOCK) {
                    val verified = lock.verify(pin.copyOf())
                    if (verified == AppLockStore.VerifyResult.Success) {
                        opened = when {
                            base.requiresPin() -> base.openPinJournal(pin)
                            enrollJournal -> base.enrollPinJournal(pin)
                            else -> null
                        }
                    }
                    verified
                }
            }
            if (!accepts(attempt)) return AppLockStore.VerifyResult.StorageError
            if (result == AppLockStore.VerifyResult.Success) {
                journal?.close()
                journal = opened
                opened = null
            }
            return result
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return AppLockStore.VerifyResult.StorageError
        } finally {
            // A dispatcher switch can be cancelled after opening but before returning.
            pin.fill('\u0000')
            opened?.close()
        }
    }

    /**
     * Opens the session after [DuressAndGuestPinStore.authenticate] has already verified
     * the primary PIN via [AppLockStore.verify], avoiding a redundant 310k PBKDF2 pass.
     * For PIN-bound journals, [EventLogger.openPinJournal] still cryptographically verifies the PIN.
     */
    internal suspend fun openVerifiedPrimarySession(
        pin: CharArray,
        base: EventLogger
    ): AppLockStore.VerifyResult {
        val attempt = ticket()
        var opened: EventLogger? = null
        try {
            withContext(Dispatchers.IO) {
                synchronized(EventLogger.LOCK) {
                    if (base.requiresPin()) {
                        opened = base.openPinJournal(pin)
                    }
                }
            }
            if (!accepts(attempt)) return AppLockStore.VerifyResult.StorageError
            journal?.close()
            journal = opened
            opened = null
            return AppLockStore.VerifyResult.Success
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return AppLockStore.VerifyResult.StorageError
        } finally {
            pin.fill('\u0000')
            opened?.close()
        }
    }
}
