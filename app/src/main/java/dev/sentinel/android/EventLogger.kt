package dev.sentinel.android

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.FileOutputStream
import android.util.AtomicFile

class EventLogger(context: Context) {
    private val vault = EncryptedVaultStore(context.applicationContext)
    private val legacyFile = File(context.filesDir, LEGACY_FILE)
    private val destructionMarker = AtomicFile(File(context.noBackupFilesDir, DESTROYED_MARKER))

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

    @Throws(Exception::class)
    fun destroyAllStoredData(): Boolean = synchronized(LOCK) {
        writeDestructionMarker()
        val vaultRemoved = runCatching { vault.destroy() }.getOrDefault(false)
        val legacyRemoved = runCatching {
            !legacyFile.exists() || legacyFile.delete() || !legacyFile.exists()
        }.getOrDefault(false)
        vaultRemoved && legacyRemoved
    }

    private fun ensureNotDestroyed() {
        if (destructionMarker.baseFile.exists()) {
            throw IOException("Vault is permanently disabled on this installation")
        }
    }

    private fun writeDestructionMarker() {
        if (destructionMarker.baseFile.exists()) return
        var stream: FileOutputStream? = null
        try {
            stream = destructionMarker.startWrite()
            stream.write(DESTROYED_MARKER_CONTENT)
            destructionMarker.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(destructionMarker::failWrite)
            throw error
        }
    }

    private fun loadEvents(): List<Event> {
        val encrypted = vault.read()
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
            vault.write(encoded)
            val restored = vault.read() ?: throw IOException("Vault verification returned no data")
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
                events.forEach { event ->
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
        private val LOCK = Any()
        private val CONTROL_CHARS = Regex("[\\r\\n\\t]")
        private val MAGIC = "SEVT".toByteArray(Charsets.US_ASCII)
        private const val SCHEMA_VERSION = 1
        private const val LEGACY_FILE = "sentinel-events.log"
        private const val DESTROYED_MARKER = "sentinel-vault-destroyed"
        private val DESTROYED_MARKER_CONTENT = "SENTINEL_DESTROYED_V1".toByteArray(Charsets.US_ASCII)
        private const val MAX_EVENTS = 1_000
        private const val MAX_CATEGORY_CHARS = 48
        private const val MAX_MESSAGE_CHARS = 500
        private const val MAX_CATEGORY_BYTES = 192
        private const val MAX_MESSAGE_BYTES = 2_000
        private const val MAX_SERIALIZED_BYTES = 2 * 1024 * 1024
        private const val MAX_LEGACY_BYTES = 2 * 1024 * 1024
    }
}
