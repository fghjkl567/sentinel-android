package dev.sentinel.android

/**
 * User-configurable retention and update-safety policy for provider API keys
 * (OpenCellID, Unwired Labs, optional map tile provider).
 *
 * Defaults guarantee that API keys survive normal in-place app updates, restarts,
 * and full settings resets while staying encrypted at rest (AES-256-GCM / Android Keystore)
 * and zeroed from RAM on screen lock.
 */
data class ApiKeyRetentionConfig(
    val persistAcrossUpdates: Boolean = true,
    val preserveOnSettingsReset: Boolean = true,
    val clearFromRamOnLock: Boolean = true,
    val lastEncryptedBackupEpochMs: Long? = null
) {
    companion object {
        val Defaults = ApiKeyRetentionConfig()
        const val MIN_BACKUP_PASSPHRASE_LENGTH = 6
    }
}
