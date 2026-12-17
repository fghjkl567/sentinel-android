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
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Crash-safe, isolated migration from the legacy Keystore-backed vault to the
 * PIN-session vault. This class is not wired into EventLogger.
 *
 * A durable intent marker is committed before the PIN vault is touched.
 * Thereafter a missing manifest is MIGRATION_PENDING, never LEGACY_ACTIVE.
 * The v3 state manifest is authenticated with a domain-separated key derived
 * from the PIN-unlocked DEK. Authenticated v2 manifests remain readable.
 *
 * This detects accidental corruption and unauthenticated file modification.
 * It cannot provide hardware-backed anti-rollback if an attacker can delete
 * both the intent marker and manifest; Android exposes no general monotonic
 * counter for this purpose.
 */
class VaultMigrationCoordinator internal constructor(
    context: Context,
    private val legacyStore: EncryptedVaultStore = EncryptedVaultStore(context.applicationContext),
    private val pinStore: PinEncryptedVaultStore = PinEncryptedVaultStore(context.applicationContext),
    private val checkpoint: (Checkpoint) -> Unit = {}
) {
    enum class State { LEGACY_ACTIVE, MIGRATION_PENDING, PIN_ACTIVE }

    internal enum class Checkpoint {
        AFTER_INTENT_COMMIT,
        AFTER_PIN_WRITE,
        AFTER_FIRST_PIN_VERIFICATION,
        AFTER_MANIFEST_COMMIT,
        AFTER_SECOND_PIN_VERIFICATION,
        AFTER_LEGACY_DESTRUCTION
    }

    private val directory = context.noBackupFilesDir
    private val manifest = AtomicFile(File(directory, MANIFEST_FILE))
    private val intent = AtomicFile(File(directory, INTENT_FILE))
    private val destructionMarker = File(directory, DESTROYED_MARKER)

    @Throws(GeneralSecurityException::class, IOException::class)
    fun migrateToPin(session: VaultKeyManager.VaultSession): State = synchronized(LOCK) {
        ensureNotDestroyed()
        when (readState(session)) {
            State.PIN_ACTIVE -> {
                finishPinActive(session)
                return@synchronized State.PIN_ACTIVE
            }
            State.LEGACY_ACTIVE, State.MIGRATION_PENDING -> Unit
        }

        // This durable marker distinguishes a first-ever legacy install from
        // a crash after migration has begun but before its state manifest exists.
        if (!intentExists()) writeIntent()
        checkpoint(Checkpoint.AFTER_INTENT_COMMIT)

        val legacyPayload = legacyStore.read()
            ?: throw IOException("Legacy vault has no encrypted payload; refusing migration")
        try {
            pinStore.write(legacyPayload, session)
            checkpoint(Checkpoint.AFTER_PIN_WRITE)

            verifyPinPayload(legacyPayload, session)
            checkpoint(Checkpoint.AFTER_FIRST_PIN_VERIFICATION)

            writePinActiveManifest(session)
            if (readState(session) != State.PIN_ACTIVE) {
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

    @Throws(GeneralSecurityException::class, IOException::class)
    fun recover(session: VaultKeyManager.VaultSession): State = synchronized(LOCK) {
        ensureNotDestroyed()
        when (readState(session)) {
            State.LEGACY_ACTIVE -> State.LEGACY_ACTIVE
            State.MIGRATION_PENDING ->
                throw IOException("Vault migration was started but not committed; explicitly resume migration")
            State.PIN_ACTIVE -> {
                finishPinActive(session)
                State.PIN_ACTIVE
            }
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun currentState(session: VaultKeyManager.VaultSession): State = synchronized(LOCK) {
        ensureNotDestroyed()
        readState(session)
    }

    private fun finishPinActive(session: VaultKeyManager.VaultSession) {
        val payload = pinStore.read(session)
            ?: throw IOException("PIN-active vault is missing its ciphertext")
        try {
            // A crash can occur after committing the manifest and before the second comparison.
            // If cleanup has already removed the key, do not require a legacy decryption.
            if (legacyStore.containsCiphertext() && legacyStore.hasKey()) {
                val legacy = legacyStore.read() ?: throw IOException("Legacy vault changed during recovery")
                try {
                    if (!legacy.contentEquals(payload)) throw IOException("Vault copies differ during recovery")
                } finally {
                    legacy.fill(0)
                }
            }
            destroyLegacyOrThrow()
        } finally {
            payload.fill(0)
        }
    }

    private fun verifyPinPayload(expected: ByteArray, session: VaultKeyManager.VaultSession) {
        val restored = pinStore.read(session)
            ?: throw IOException("PIN vault verification returned no data")
        try {
            if (!expected.contentEquals(restored)) throw IOException("PIN vault verification failed")
        } finally {
            restored.fill(0)
        }
    }

    private fun destroyLegacyOrThrow() {
        if (!legacyStore.destroy()) {
            throw IOException("PIN vault is active, but legacy key or ciphertext cleanup failed")
        }
    }

    private fun writeIntent() {
        var stream: java.io.FileOutputStream? = null
        try {
            stream = intent.startWrite()
            stream.write(INTENT_BYTES)
            intent.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(intent::failWrite)
            throw error
        }
    }

    private fun writePinActiveManifest(session: VaultKeyManager.VaultSession) {
        val body = manifestBody(STATE_PIN_ACTIVE)
        val mac = calculateManifestMac(body, session)
        var stream: java.io.FileOutputStream? = null
        try {
            stream = manifest.startWrite()
            stream.write(body)
            stream.write(mac)
            manifest.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(manifest::failWrite)
            throw error
        } finally {
            body.fill(0)
            mac.fill(0)
        }
    }

    private fun readState(session: VaultKeyManager.VaultSession): State {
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
            return if (intentExists()) State.MIGRATION_PENDING else State.LEGACY_ACTIVE
        }

        try {
            if (!intentExists()) throw IOException("Vault manifest exists without migration intent")
            if (bytes.size != MANIFEST_BODY_BYTES + MAC_BYTES) {
                throw IOException("Invalid vault migration manifest length")
            }
            val body = bytes.copyOfRange(0, MANIFEST_BODY_BYTES)
            val suppliedMac = bytes.copyOfRange(MANIFEST_BODY_BYTES, bytes.size)
            val expectedMac = calculateManifestMac(body, session)
            try {
                if (!MessageDigest.isEqual(suppliedMac, expectedMac)) {
                    throw GeneralSecurityException("Vault migration manifest authentication failed")
                }
                DataInputStream(ByteArrayInputStream(body)).use { input ->
                    val magic = ByteArray(MANIFEST_MAGIC.size)
                    try {
                        input.readFully(magic)
                        if (!magic.contentEquals(MANIFEST_MAGIC)) {
                            throw IOException("Invalid vault migration manifest")
                        }
                    } finally {
                        magic.fill(0)
                    }
                    if (input.readUnsignedByte() !in LEGACY_MANIFEST_VERSION..MANIFEST_VERSION) {
                        throw IOException("Unsupported vault migration manifest version")
                    }
                    return when (input.readUnsignedByte()) {
                        STATE_PIN_ACTIVE -> State.PIN_ACTIVE
                        else -> throw IOException("Unknown vault migration state")
                    }
                }
            } finally {
                body.fill(0)
                suppliedMac.fill(0)
                expectedMac.fill(0)
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun calculateManifestMac(body: ByteArray, session: VaultKeyManager.VaultSession): ByteArray {
        val key = session.copyKeyMaterial()
        try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            // Version 2 used the DEK directly. Preserve read compatibility only.
            // Version 3 derives a dedicated 256-bit authentication key.
            return when (body[MANIFEST_MAGIC.size].toInt() and 0xff) {
                LEGACY_MANIFEST_VERSION -> mac.doFinal(body)
                MANIFEST_VERSION -> {
                    val manifestKey = mac.doFinal(MANIFEST_KEY_LABEL)
                    try {
                        mac.init(SecretKeySpec(manifestKey, "HmacSHA256"))
                        mac.doFinal(body)
                    } finally {
                        manifestKey.fill(0)
                    }
                }
                else -> throw GeneralSecurityException("Unsupported vault manifest authentication version")
            }
        } finally {
            key.fill(0)
        }
    }

    private fun manifestBody(state: Int): ByteArray =
        MANIFEST_MAGIC + byteArrayOf(MANIFEST_VERSION.toByte(), state.toByte())

    private fun intentExists(): Boolean {
        val bytes = try {
            intent.openRead().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(32)
                try {
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > INTENT_BYTES.size) throw IOException("Vault migration intent is too large")
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } finally {
                    buffer.fill(0)
                    output.reset()
                }
            }
        } catch (_: FileNotFoundException) {
            return false
        } catch (error: IOException) {
            throw IOException("Vault migration intent is unreadable", error)
        }
        try {
            if (!bytes.contentEquals(INTENT_BYTES)) {
                throw IOException("Vault migration intent is invalid")
            }
            return true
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
        private const val INTENT_FILE = "sentinel-vault-migration-started.bin"
        private const val DESTROYED_MARKER = "sentinel-vault-destroyed"
        private const val LEGACY_MANIFEST_VERSION = 2
        private const val MANIFEST_VERSION = 3
        private val MANIFEST_KEY_LABEL = "Sentinel/vault/manifest-auth/v3".toByteArray(Charsets.US_ASCII)
        private const val STATE_PIN_ACTIVE = 1
        private const val MAC_BYTES = 32
        private const val MANIFEST_BODY_BYTES = 4 + 1 + 1
        private const val MAX_MANIFEST_BYTES = MANIFEST_BODY_BYTES + MAC_BYTES
        private val MANIFEST_MAGIC = "SVMG".toByteArray(Charsets.US_ASCII)
        private val INTENT_BYTES = "SVMI1".toByteArray(Charsets.US_ASCII)
    }
}
