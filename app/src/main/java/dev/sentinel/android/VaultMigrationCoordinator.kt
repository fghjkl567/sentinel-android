package dev.sentinel.android

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Crash-safe, isolated migration from the legacy Keystore-backed vault to the
 * PIN-session vault. This class is not wired into EventLogger.
 *
 * An absent manifest means LEGACY_ACTIVE. Once PIN_ACTIVE is atomically
 * committed, recovery must verify the PIN vault and must never fall back to
 * the legacy vault automatically.
 */
class VaultMigrationCoordinator internal constructor(
    context: Context,
    private val legacyStore: EncryptedVaultStore = EncryptedVaultStore(context.applicationContext),
    private val pinStore: PinEncryptedVaultStore = PinEncryptedVaultStore(context.applicationContext),
    private val checkpoint: (Checkpoint) -> Unit = {}
) {
    enum class State { LEGACY_ACTIVE, PIN_ACTIVE }

    /** Test-only interruption points; production callers use the default no-op callback. */
    internal enum class Checkpoint {
        AFTER_PIN_WRITE,
        AFTER_FIRST_PIN_VERIFICATION,
        AFTER_MANIFEST_COMMIT,
        AFTER_SECOND_PIN_VERIFICATION,
        AFTER_LEGACY_DESTRUCTION
    }

    private val manifest = AtomicFile(File(context.noBackupFilesDir, MANIFEST_FILE))
    private val destructionMarker = File(context.noBackupFilesDir, DESTROYED_MARKER)

    /**
     * Copies the authenticated legacy plaintext into the PIN vault, commits
     * the authoritative format switch, verifies it again, then revokes the
     * old key and ciphertext. The caller retains ownership of [session].
     */
    @Throws(GeneralSecurityException::class, IOException::class)
    fun migrateToPin(session: VaultKeyManager.VaultSession): State = synchronized(LOCK) {
        ensureNotDestroyed()
        when (readState()) {
            State.PIN_ACTIVE -> {
                finishPinActive(session)
                return@synchronized State.PIN_ACTIVE
            }
            State.LEGACY_ACTIVE -> Unit
        }

        val legacyPayload = legacyStore.read()
            ?: throw IOException("Legacy vault has no encrypted payload; refusing migration")
        try {
            pinStore.write(legacyPayload, session)
            checkpoint(Checkpoint.AFTER_PIN_WRITE)

            verifyPinPayload(legacyPayload, session)
            checkpoint(Checkpoint.AFTER_FIRST_PIN_VERIFICATION)

            writePinActiveManifest()
            if (readState() != State.PIN_ACTIVE) {
                throw IOException("Vault migration manifest did not commit")
            }
            checkpoint(Checkpoint.AFTER_MANIFEST_COMMIT)

            verifyPinPayload(legacyPayload, session)
            checkpoint(Checkpoint.AFTER_SECOND_PIN_VERIFICATION)

            destroyLegacyOrThrow()
            checkpoint(Checkpoint.AFTER_LEGACY_DESTRUCTION)
            State.PIN_ACTIVE
        } finally {
            legacyPayload.fill(0)
        }
    }

    /**
     * Before the manifest switch the legacy vault remains authoritative.
     * After it, only the PIN vault may be used; authentication or integrity
     * failures are propagated and legacy artifacts are preserved.
     */
    @Throws(GeneralSecurityException::class, IOException::class)
    fun recover(session: VaultKeyManager.VaultSession): State = synchronized(LOCK) {
        ensureNotDestroyed()
        when (readState()) {
            State.LEGACY_ACTIVE -> State.LEGACY_ACTIVE
            State.PIN_ACTIVE -> {
                finishPinActive(session)
                State.PIN_ACTIVE
            }
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun currentState(): State = synchronized(LOCK) {
        ensureNotDestroyed()
        readState()
    }

    private fun finishPinActive(session: VaultKeyManager.VaultSession) {
        val payload = pinStore.read(session)
            ?: throw IOException("PIN-active vault is missing its ciphertext")
        payload.fill(0)
        // No fallback to legacy is permitted after PIN_ACTIVE is committed.
        destroyLegacyOrThrow()
    }

    private fun verifyPinPayload(expected: ByteArray, session: VaultKeyManager.VaultSession) {
        val restored = pinStore.read(session)
            ?: throw IOException("PIN vault verification returned no data")
        try {
            if (!expected.contentEquals(restored)) {
                throw IOException("PIN vault verification failed")
            }
        } finally {
            restored.fill(0)
        }
    }

    private fun destroyLegacyOrThrow() {
        if (!legacyStore.destroy()) {
            throw IOException("PIN vault is active, but legacy key or ciphertext cleanup failed")
        }
    }

    private fun writePinActiveManifest() {
        var stream: java.io.FileOutputStream? = null
        try {
            stream = manifest.startWrite()
            val output = DataOutputStream(stream)
            output.write(MANIFEST_MAGIC)
            output.writeByte(MANIFEST_VERSION)
            output.writeByte(STATE_PIN_ACTIVE)
            output.flush()
            manifest.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(manifest::failWrite)
            throw error
        }
    }

    private fun readState(): State {
        // AtomicFile.openRead() also restores its backup after an interrupted
        // write, so do not inspect baseFile.exists() before opening it.
        val bytes = try {
            manifest.openRead().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64)
                try {
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_MANIFEST_BYTES) throw IOException("Vault manifest is too large")
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } finally {
                    buffer.fill(0)
                    output.reset()
                }
            }
        } catch (_: FileNotFoundException) {
            return State.LEGACY_ACTIVE
        }

        try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                val magic = ByteArray(MANIFEST_MAGIC.size)
                try {
                    input.readFully(magic)
                    if (!magic.contentEquals(MANIFEST_MAGIC)) {
                        throw IOException("Invalid vault migration manifest")
                    }
                } finally {
                    magic.fill(0)
                }
                if (input.readUnsignedByte() != MANIFEST_VERSION) {
                    throw IOException("Unsupported vault migration manifest version")
                }
                val state = input.readUnsignedByte()
                if (input.available() != 0) throw IOException("Unexpected vault manifest data")
                return when (state) {
                    STATE_PIN_ACTIVE -> State.PIN_ACTIVE
                    else -> throw IOException("Unknown vault migration state")
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun ensureNotDestroyed() {
        if (destructionMarker.exists()) {
            throw GeneralSecurityException("Vault is permanently disabled on this installation")
        }
    }

    companion object {
        private val LOCK = Any()
        private const val MANIFEST_FILE = "sentinel-vault-migration.bin"
        private const val DESTROYED_MARKER = "sentinel-vault-destroyed"
        private const val MANIFEST_VERSION = 1
        private const val STATE_PIN_ACTIVE = 1
        private const val MAX_MANIFEST_BYTES = 32
        private val MANIFEST_MAGIC = "SVMG".toByteArray(Charsets.US_ASCII)
    }
}
