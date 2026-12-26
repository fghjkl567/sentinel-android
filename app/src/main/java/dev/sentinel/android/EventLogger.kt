package dev.sentinel.android

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

class EventLogger private constructor(
    private val context: Context,
    private val keys: KeyStoreBridge,
    private val session: VaultKeyManager.VaultSession?
) : java.io.Closeable {
    internal constructor(context: Context, keys: KeyStoreBridge) : this(context.applicationContext, keys, null)
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val vault = EncryptedVaultStore(context, keys)
    private val pinStore = PinEncryptedVaultStore(context)
    private val migration = VaultMigrationCoordinator(context, vault, pinStore)
    private val legacyFile = File(context.filesDir, LEGACY_FILE)
    private val destructionMarker = VaultDestructionMarker(context)

    internal fun requiresPin(): Boolean = migration.hasMigrationArtifacts()

    /** Only after explicit consent and verification of the current app PIN. */
    internal fun enrollPinJournal(pin: CharArray): EventLogger = synchronized(LOCK) {
        try {
            check(session == null)
            ensureNotDestroyed()
            requireLegacyMode()
            val manager = VaultKeyManager(context, keys)
            // A crash after writing the wrapper but before the migration intent is recoverable.
            // Do not replace an existing wrapper, even if incomplete or unreadable.
            if (!manager.hasWrappingMetadata() && !manager.initialize(pin.copyOf())) {
                throw IOException("Could not persist journal key wrapping")
            }
            openPinJournal(pin)
        } finally {
            pin.fill('\u0000')
        }
    }

    /** Explicit opt-in after enrollment. Never initialize a replacement key on a read. */
    internal fun openPinJournal(pin: CharArray): EventLogger = synchronized(LOCK) {
        try {
            check(session == null)
            ensureNotDestroyed()
            val active = VaultKeyManager(context, keys).unlock(pin)
            try {
                migrateOrResume(active)
                EventLogger(context, keys, active)
            } catch (failure: Throwable) {
                active.close()
                throw failure
            }
        } finally {
            pin.fill('\u0000')
        }
    }

    /**
     * Crash-safe reverse migration used when the user explicitly disables PIN protection:
     * re-encrypts the PIN-bound journal back to Android Keystore [EncryptedVaultStore] with
     * read-back verification before removing PIN-vault files and key-wrapping metadata.
     */
    @Throws(Exception::class)
    internal fun unbindPinJournalToKeystore(pin: CharArray) = synchronized(LOCK) {
        var payload: ByteArray? = null
        var restored: ByteArray? = null
        try {
            check(session == null)
            ensureNotDestroyed()
            val manager = VaultKeyManager(context, keys)
            if (!requiresPin() && !manager.hasWrappingMetadata()) return@synchronized

            val decodedPayload = manager.unlock(pin.copyOf()).use { active ->
                val raw = pinStore.read(active)
                if (raw != null) {
                    decode(raw)
                    raw
                } else {
                    encode(emptyList())
                }
            }
            payload = decodedPayload
            vault.write(decodedPayload)
            restored = vault.read() ?: throw IOException("Keystore vault verification returned no data")
            if (!decodedPayload.contentEquals(restored)) {
                throw IOException("Keystore vault verification failed")
            }
            if (!migration.clearPinArtifactsAfterVerifiedLegacyWrite()) {
                throw IOException("Could not clear PIN migration files after Keystore re-encryption")
            }
            if (!manager.destroy()) {
                throw IOException("Could not clear PIN key-wrapping metadata after Keystore re-encryption")
            }
        } finally {
            pin.fill('\u0000')
            payload?.fill(0)
            restored?.fill(0)
        }
    }

    override fun close() {
        synchronized(LOCK) { session?.close() }
    }

    private fun migrateOrResume(active: VaultKeyManager.VaultSession) {
        when (migration.currentState(active)) {
            VaultMigrationCoordinator.State.LEGACY_ACTIVE -> {
                requireLegacyMode()
                val events = loadEvents()
                if (!vault.containsCiphertext()) {
                    if (vault.hasKey()) throw IOException("Missing legacy journal")
                    persistAndVerify(events)
                }
            }
            VaultMigrationCoordinator.State.MIGRATION_PENDING -> {
                // Never replace an uncommitted copy with a divergent legacy payload.
                val source = vault.read() ?: throw IOException("Missing migration source")
                try {
                    decode(source)
                    val staged = pinStore.read(active)
                    try {
                        if (staged != null && !source.contentEquals(staged)) {
                            throw IOException("Journal copies differ during migration")
                        }
                    } finally {
                        staged?.fill(0)
                    }
                } finally {
                    source.fill(0)
                }
            }
            VaultMigrationCoordinator.State.PIN_ACTIVE -> Unit
        }
        migration.migrateToPin(active)
    }

    private fun requireLegacyMode() {
        if (migration.hasMigrationArtifacts()) throw IOException("Journal requires an authenticated PIN session")
    }

    private fun readPayload(): ByteArray? {
        if (session == null) {
            requireLegacyMode()
            return vault.read()
        }
        check(!session.isClosed())
        if (migration.currentState(session) != VaultMigrationCoordinator.State.PIN_ACTIVE) {
            throw IOException("PIN journal is not active")
        }
        return pinStore.read(session) ?: throw IOException("PIN journal is missing")
    }

    data class Event(
        val timestampMs: Long,
        val category: String,
        val message: String
    )

    @Throws(Exception::class)
    fun append(category: String, message: String) = synchronized(LOCK) {
        ensureNotDestroyed()
        val events = loadEvents()
        val safeCategory = sanitize(category, MAX_CATEGORY_CHARS)
        val safeMessage = sanitize(message, MAX_MESSAGE_CHARS)
        val updated = (events + Event(System.currentTimeMillis(), safeCategory, safeMessage))
            .takeLast(MAX_EVENTS)
        persistAndVerify(updated)
        removeLegacyAfterVerification()
    }

    
    @Throws(Exception::class)
    fun snapshot(): List<Event> = synchronized(LOCK) {
        ensureNotDestroyed()
        loadEvents().toList()
    }

    /** Clears stored journal entries while preserving encryption keys and PIN protection. */
    @Throws(Exception::class)
    fun clearEntries() = synchronized(LOCK) {
        ensureNotDestroyed()
        persistAndVerify(emptyList())
        removeLegacyAfterVerification()
    }

    /**
     * Applies user-configured entry count and age retention bounds to the encrypted journal (0.45).
     * Returns the number of expired/pruned entries removed.
     */
    @Throws(Exception::class)
    fun pruneRetention(
        maxEvents: Int? = MAX_EVENTS,
        maxAgeMs: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Int = synchronized(LOCK) {
        ensureNotDestroyed()
        val current = loadEvents()
        if (current.isEmpty()) return@synchronized 0
        val afterAge = if (maxAgeMs != null && maxAgeMs > 0L) {
            val cutoff = nowMs - maxAgeMs
            current.filter { it.timestampMs >= cutoff }
        } else {
            current
        }
        val effectiveCap = (maxEvents ?: MAX_EVENTS).coerceIn(1, MAX_EVENTS)
        val trimmed = afterAge.takeLast(effectiveCap)
        val removed = current.size - trimmed.size
        if (removed > 0) {
            persistAndVerify(trimmed)
            removeLegacyAfterVerification()
        }
        removed
    }

    @Throws(Exception::class)
    fun destroyAllStoredData(): Boolean = synchronized(LOCK) {
        requireLegacyMode()
        destructionMarker.writeIfAbsent()
        if (!destructionMarker.isCommitted()) return@synchronized false
        if (!runCatching { vault.destroy() }.getOrDefault(false)) return@synchronized false
        runCatching { EncryptedApiKeyStore(context, keys).destroy() }
        runCatching {
            !legacyFile.exists() || legacyFile.delete() || !legacyFile.exists()
        }.getOrDefault(false)
    }

    private fun ensureNotDestroyed() {
        if (destructionMarker.present) {
            throw IOException("Vault is permanently disabled on this installation")
        }
    }

    private fun loadEvents(): List<Event> {
        val encrypted = readPayload()
        if (encrypted != null) {
            try {
                val events = decode(encrypted)
                removeLegacyAfterVerification()
                return events
            } finally {
                encrypted.fill(0)
            }
        }

        if (!legacyFile.exists()) return emptyList()
        if (legacyFile.length() > MAX_LEGACY_BYTES) throw IOException("Legacy journal is too large to migrate safely")
        val legacyText = legacyFile.readText(Charsets.UTF_8)
        val migrated = parseLegacy(legacyText)
        persistAndVerify(migrated)
        removeLegacyAfterVerification()
        return migrated
    }

    private fun persistAndVerify(events: List<Event>) {
        val encoded = encode(events)
        try {
            if (session == null) {
                requireLegacyMode()
                vault.write(encoded)
            } else {
                pinStore.write(encoded, session)
            }
            val restored = readPayload() ?: throw IOException("Vault verification returned no data")
            try {
                if (!encoded.contentEquals(restored)) {
                    throw IOException("Vault verification failed")
                }
            } finally {
                restored.fill(0)
            }
        } finally {
            encoded.fill(0)
        }
    }

    private fun removeLegacyAfterVerification() {
        if (legacyFile.exists() && !legacyFile.delete() && legacyFile.exists()) {
            throw IOException("Encrypted journal is verified, but the legacy plaintext file could not be deleted")
        }
    }

    private fun parseLegacy(contents: String): List<Event> {
        val pattern = Regex("""^(\d+) \[([^\]]*)\] (.*)$""")
        // Retain the newest events across the whole bounded legacy file,
        // rather than discarding every line after the first MAX_EVENTS * 4.
        val latest = ArrayDeque<Event>(MAX_EVENTS)
        contents.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val match = pattern.matchEntire(line)
            val event = if (match == null) {
                Event(0L, "legacy", sanitize(line, MAX_MESSAGE_CHARS))
            } else {
                Event(
                    timestampMs = match.groupValues[1].toLongOrNull() ?: 0L,
                    category = sanitize(match.groupValues[2], MAX_CATEGORY_CHARS),
                    message = sanitize(match.groupValues[3], MAX_MESSAGE_CHARS)
                )
            }
            if (latest.size == MAX_EVENTS) latest.removeFirst()
            latest.addLast(event)
        }
        return latest.toList()
    }

    private fun encode(events: List<Event>): ByteArray {
        require(events.size <= MAX_EVENTS) { "Too many journal events" }
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.write(MAGIC)
                output.writeInt(SCHEMA_VERSION)
                output.writeInt(events.size)
                for (event in events) {
                    output.writeLong(event.timestampMs)
                    writeString(output, event.category, MAX_CATEGORY_BYTES)
                    writeString(output, event.message, MAX_MESSAGE_BYTES)
                }
            }
            val result = bytes.toByteArray()
            if (result.size > MAX_SERIALIZED_BYTES) {
                result.fill(0)
                throw IOException("Journal payload is too large")
            }
            result
        }
    }

    private fun decode(payload: ByteArray): List<Event> {
        if (payload.size > MAX_SERIALIZED_BYTES) throw IOException("Journal payload is too large")
        DataInputStream(ByteArrayInputStream(payload)).use { input ->
            val magic = ByteArray(MAGIC.size)
            input.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw IOException("Invalid journal format marker")
            if (input.readInt() != SCHEMA_VERSION) throw IOException("Unsupported journal schema")
            val count = input.readInt()
            if (count < 0 || count > MAX_EVENTS) throw IOException("Invalid journal event count")
            val events = ArrayList<Event>(count)
            repeat(count) {
                val timestamp = input.readLong()
                val category = readString(input, MAX_CATEGORY_BYTES)
                val message = readString(input, MAX_MESSAGE_BYTES)
                events += Event(timestamp, category, message)
            }
            if (input.available() != 0) throw IOException("Unexpected trailing journal data")
            return events
        }
    }

    private fun writeString(output: DataOutputStream, value: String, maxBytes: Int) {
        val encoded = value.toByteArray(Charsets.UTF_8)
        try {
            if (encoded.size > maxBytes) throw IOException("Journal field is too large")
            output.writeInt(encoded.size)
            output.write(encoded)
        } finally {
            encoded.fill(0)
        }
    }

    private fun readString(input: DataInputStream, maxBytes: Int): String {
        val length = input.readInt()
        if (length < 0 || length > maxBytes || length > input.available()) {
            throw IOException("Invalid journal field length")
        }
        val encoded = ByteArray(length)
        input.readFully(encoded)
        return try {
            String(encoded, Charsets.UTF_8)
        } finally {
            encoded.fill(0)
        }
    }

    private fun sanitize(value: String, maxChars: Int): String {
        // Keep the existing UTF-16 budget without encoding a dangling surrogate as '?'.
        val end = if (value.length > maxChars && value[maxChars - 1].isHighSurrogate() &&
            value[maxChars].isLowSurrogate()
        ) maxChars - 1 else minOf(maxChars, value.length)
        return value.substring(0, end).replace(CONTROL_CHARS, " ")
    }

    companion object {
        internal val LOCK = Any()
        private val CONTROL_CHARS = Regex("[\\r\\n\\t]")
        private val MAGIC = "SEVT".toByteArray(Charsets.US_ASCII)
        private const val SCHEMA_VERSION = 1
        private const val LEGACY_FILE = "sentinel-events.log"
        private const val MAX_EVENTS = 1_000
        private const val MAX_CATEGORY_CHARS = 48
        private const val MAX_MESSAGE_CHARS = 500
        private const val MAX_CATEGORY_BYTES = 192
        private const val MAX_MESSAGE_BYTES = 2_000
        private const val MAX_SERIALIZED_BYTES = 2 * 1024 * 1024
        private const val MAX_LEGACY_BYTES = 2 * 1024 * 1024
    }
}
