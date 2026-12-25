package dev.sentinel.android

import android.content.Context
import android.util.AtomicFile
import java.io.File

enum class StartupRecoveryState {
    NORMAL,
    AMBIGUOUS_MARKER_BLOCKED,
    CLEANUP_REQUIRED,
    READY_FOR_EXPLICIT_RESET
}

data class DestructionOutcome(
    val markerCommitted: Boolean,
    val keysRevoked: Boolean,
    val decryptBlockedVerified: Boolean,
    val filesCleaned: Boolean,
    val notificationResult: EmergencyNotificationResult? = null,
    val deviceWipeStatus: WipeAttemptStatus = WipeAttemptStatus.DISABLED
) {
    val fullyCleaned: Boolean
        get() = markerCommitted && keysRevoked && decryptBlockedVerified && filesCleaned
}

/**
 * Coordinates the fail-closed Duress cryptographic erasure flow, offline startup recovery,
 * and explicit post-cleanup reset per docs/DURESS_MODE_DESIGN.ru.md.
 *
 * Strict order of operations:
 * 1. Commit persistent VaultDestructionMarker and verify it is unambiguous before irreversible steps.
 * 2. Revoke wrapped key (VAULT_PEPPER) and all app data keys (JOURNAL, API_KEYS, CELL_CACHE),
 *    covering both legacy and PIN formats even across interrupted migrations.
 * 3. Verify keys are absent and decryption is no longer possible (never re-creating keys).
 * 4. ONLY after confirmed revocation, perform best-effort cleanup of ciphertexts, migration files
 *    and app-owned caches, keeping the destruction marker intact across retries/failures.
 * 5. Allow fresh installation reset ONLY after verified cleanup AND explicit user confirmation.
 */
internal class DuressDestructionCoordinator internal constructor(
    private val context: Context,
    private val keys: KeyStoreBridge,
    private val extraCleanup: () -> Boolean = { true }
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val app = context.applicationContext
    private val marker = VaultDestructionMarker(app)
    private val vaultKeyManager = VaultKeyManager(app, keys)
    private val legacyStore = EncryptedVaultStore(app, keys)
    private val pinStore = PinEncryptedVaultStore(app)
    private val apiKeyStore = EncryptedApiKeyStore(app, keys)
    private val cellCacheStore = EncryptedCellCacheStore(app, keys)
    private val cellBlacklistFile = File(app.noBackupFilesDir, EncryptedCellBlacklistStore.BLACKLIST_FILE)
    private val noBackupDir = app.noBackupFilesDir
    private val legacyPlainFile = File(app.filesDir, "sentinel-events.log")
    private val pinVaultFile = File(noBackupDir, PinEncryptedVaultStore.VAULT_FILE)
    private val migrationIntentFile = File(noBackupDir, "sentinel-vault-migration-started.bin")
    private val migrationManifestFile = File(noBackupDir, "sentinel-vault-migration.bin")

    fun inspectStartupRecovery(): StartupRecoveryState = synchronized(EventLogger.LOCK) {
        if (!marker.present) return@synchronized StartupRecoveryState.NORMAL
        if (!marker.isCommitted()) return@synchronized StartupRecoveryState.AMBIGUOUS_MARKER_BLOCKED
        if (hasAnyRevocableKeyOrData()) {
            StartupRecoveryState.CLEANUP_REQUIRED
        } else {
            StartupRecoveryState.READY_FOR_EXPLICIT_RESET
        }
    }

    /**
     * Executes or idempotently resumes Duress cryptographic erasure.
     * Safe to invoke repeatedly across crashes, storage-full conditions, or notification failures.
     */
    fun executeDestruction(
        emergencyNotifier: EmergencyContactNotifier? = null,
        isRussian: Boolean = true,
        deviceWipeCoordinator: DeviceWipeCoordinator? = null
    ): DestructionOutcome = synchronized(EventLogger.LOCK) {
        // Step 1: Write and verify durable destruction marker before irreversible actions.
        val markerOk = try {
            if (!marker.present) {
                marker.writeIfAbsent()
            }
            marker.isCommitted()
        } catch (_: Throwable) {
            false
        }
        if (!markerOk) {
            return@synchronized DestructionOutcome(
                markerCommitted = false,
                keysRevoked = false,
                decryptBlockedVerified = false,
                filesCleaned = false,
                notificationResult = null
            )
        }

        // Step 2: Revoke wrapped vault key & all data keys first (covering both legacy & PIN formats).
        val pepperRevoked = runCatching { vaultKeyManager.destroy() }.getOrDefault(false) &&
            !keys.contains(KeySlot.VAULT_PEPPER) && keys.read(KeySlot.VAULT_PEPPER) == null
        val journalKeyRevoked = runCatching { keys.revoke(KeySlot.JOURNAL) }.getOrDefault(false)
        val apiKeyRevoked = runCatching { keys.revoke(KeySlot.API_KEYS) }.getOrDefault(false)
        val cellCacheKeyRevoked = runCatching { keys.revoke(KeySlot.CELL_CACHE) }.getOrDefault(false)
        val allKeysRevoked = pepperRevoked && journalKeyRevoked && apiKeyRevoked && cellCacheKeyRevoked

        // Step 3: Verify decryption is impossible without provisioning replacement keys.
        val decryptBlocked = allKeysRevoked && verifyDecryptionImpossible()

        // Step 4: ONLY after confirmed key revocation, delete remaining ciphertexts & caches best-effort.
        val filesCleaned = if (decryptBlocked) {
            cleanupFilesAfterRevocation()
        } else {
            false
        }

        // Optional user-consented notification never blocks or rolls back cryptographic erasure.
        val notification = emergencyNotifier?.let { notifier ->
            runCatching { notifier.notifyIfEnabled(isRussian) }.getOrNull()
        }

        // Optional user-consented full-device factory reset via Android Device Admin (ONLY after Sentinel key revocation).
        val wipeStatus = if (decryptBlocked && deviceWipeCoordinator != null) {
            runCatching { deviceWipeCoordinator.triggerFactoryResetIfAuthorized() }
                .getOrDefault(WipeAttemptStatus.BLOCKED_BY_OS)
        } else {
            WipeAttemptStatus.DISABLED
        }

        DestructionOutcome(
            markerCommitted = true,
            keysRevoked = allKeysRevoked,
            decryptBlockedVerified = decryptBlocked,
            filesCleaned = filesCleaned,
            notificationResult = notification,
            deviceWipeStatus = wipeStatus
        )
    }

    /** Offline startup cleanup resumption when inspectStartupRecovery() == CLEANUP_REQUIRED. */
    fun resumeCleanupOffline(): DestructionOutcome = executeDestruction(emergencyNotifier = null)

    /**
     * Explicit reset allowed ONLY after verified key revocation and file cleanup.
     * Normal PIN, restart or repeated Duress activation must never call this automatically.
     */
    fun confirmExplicitReset(userConfirmed: Boolean): Boolean = synchronized(EventLogger.LOCK) {
        if (!userConfirmed) return@synchronized false
        if (inspectStartupRecovery() != StartupRecoveryState.READY_FOR_EXPLICIT_RESET) {
            return@synchronized false
        }
        // Revoke old PIN verifier key & clear old lock preferences so fresh setup uses fresh keys.
        runCatching { keys.revoke(KeySlot.LOCK_VERIFIER) }
        app.getSharedPreferences(AppLockStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        DuressAndGuestPinStore(app, keys).clearAllSecondaryPins()
        EmergencyContactNotifier(app).clear()
        marker.clearAfterVerifiedCleanup()
    }

    private fun verifyDecryptionImpossible(): Boolean {
        val noDataKeys = !keys.contains(KeySlot.VAULT_PEPPER) && keys.read(KeySlot.VAULT_PEPPER) == null &&
            !keys.contains(KeySlot.JOURNAL) && keys.read(KeySlot.JOURNAL) == null &&
            !keys.contains(KeySlot.API_KEYS) && keys.read(KeySlot.API_KEYS) == null &&
            !keys.contains(KeySlot.CELL_CACHE) && keys.read(KeySlot.CELL_CACHE) == null
        if (!noDataKeys) return false
        val legacyBlocked = !legacyStore.containsCiphertext() || runCatching { legacyStore.read() }.isFailure
        val wrapperGone = !vaultKeyManager.hasWrappingMetadata()
        return legacyBlocked && wrapperGone
    }

    private fun cleanupFilesAfterRevocation(): Boolean {
        val legacyCleared = runCatching { legacyStore.destroy() }.getOrDefault(false)
        val pinMigrationCleared = runCatching { VaultMigrationCoordinator.resumePinCleanup(app, keys) }.getOrDefault(false)
        val pinCleared = deleteAtomicFile(pinVaultFile)
        val apiCleared = runCatching { apiKeyStore.destroy() }.getOrDefault(false)
        val cacheCleared = runCatching { cellCacheStore.destroy() }.getOrDefault(false)
        val blacklistCleared = deleteAtomicFile(cellBlacklistFile)
        val intentCleared = deleteAtomicFile(migrationIntentFile)
        val manifestCleared = deleteAtomicFile(migrationManifestFile)
        val plainCleared = !legacyPlainFile.exists() || legacyPlainFile.delete() || !legacyPlainFile.exists()
        val extraOk = runCatching { extraCleanup() }.getOrDefault(false)
        return legacyCleared && pinMigrationCleared && pinCleared && apiCleared && cacheCleared && blacklistCleared &&
            intentCleared && manifestCleared && plainCleared && extraOk
    }

    private fun hasAnyRevocableKeyOrData(): Boolean {
        if (keys.contains(KeySlot.VAULT_PEPPER) || keys.contains(KeySlot.JOURNAL) ||
            keys.contains(KeySlot.API_KEYS) || keys.contains(KeySlot.CELL_CACHE)
        ) return true
        if (vaultKeyManager.hasWrappingMetadata()) return true
        if (legacyStore.containsCiphertext() || pinStore.containsCiphertext()) return true
        if (apiKeyStore.hasStoredCiphertext() || cellCacheStore.hasStoredCiphertext() || cellBlacklistFile.hasAtomicFiles()) return true
        if (migrationIntentFile.hasAtomicFiles() || migrationManifestFile.hasAtomicFiles()) return true
        if (legacyPlainFile.exists()) return true
        return false
    }

    private fun deleteAtomicFile(base: File): Boolean {
        val overwrite = DeviceWipeCoordinator(app).loadConfig().overwriteSentinelFilesBeforeDelete
        if (overwrite) {
            DeviceWipeCoordinator.overwriteFileBestEffort(base)
            DeviceWipeCoordinator.overwriteFileBestEffort(File(base.path + ".new"))
            DeviceWipeCoordinator.overwriteFileBestEffort(File(base.path + ".bak"))
        }
        runCatching { AtomicFile(base).delete() }
        runCatching { File(base.path + ".new").delete() }
        runCatching { File(base.path + ".bak").delete() }
        runCatching { base.delete() }
        return !base.hasAtomicFiles()
    }
}
