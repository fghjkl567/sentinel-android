package dev.sentinel.android

import android.content.Context
import android.util.AtomicFile
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

internal data class CachedCellLookupEntry(
    val key: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int?,
    val provider: String,
    val storedAtMs: Long
)

/**
 * AES-256-GCM encrypted persistent cache for external cell-tower lookups (0.25).
 * Stored inside noBackupFilesDir with an independent Keystore key slot (KeySlot.CELL_CACHE),
 * user-configurable TTL and entry cap, fail-closed destruction marker check, and zero plaintext fallback.
 */
internal class EncryptedCellCacheStore internal constructor(
    context: Context,
    private val keys: KeyStoreBridge,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, CACHE_FILE))
    private val destructionMarker = VaultDestructionMarker(context)

    fun put(
        tower: CellTower,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Int?,
        provider: String,
        maxEntries: Int? = DEFAULT_MAX_ENTRIES,
        ttlMs: Long? = DEFAULT_TTL_MS
    ): Boolean = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized false
        if (!latitude.isFinite() || !longitude.isFinite() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
            return@synchronized false
        }
        val now = clockMs()
        val existing = readEntriesLocked(now, ttlMs).toMutableMap()
        val key = towerKey(tower)
        existing[key] = CachedCellLookupEntry(
            key = key,
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters?.takeIf { it >= 0 },
            provider = provider.trim().take(48).ifEmpty { "external" },
            storedAtMs = now
        )
        val trimmed = if (maxEntries != null && maxEntries > 0 && existing.size > maxEntries) {
            existing.values.sortedByDescending { it.storedAtMs }.take(maxEntries)
        } else {
            existing.values.sortedByDescending { it.storedAtMs }
        }
        writeEntriesLocked(trimmed)
    }

    fun get(
        tower: CellTower,
        ttlMs: Long? = DEFAULT_TTL_MS
    ): CachedCellLookupEntry? = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized null
        val now = clockMs()
        val entries = readEntriesLocked(now, ttlMs)
        entries[towerKey(tower)]
    }

    fun getVerified(
        tower: CellTower,
        ttlMs: Long? = DEFAULT_TTL_MS
    ): CellVerificationResult.Verified? {
        val entry = get(tower, ttlMs) ?: return null
        return CellVerificationResult.Verified(
            tower = tower,
            latitude = entry.latitude,
            longitude = entry.longitude,
            accuracyMeters = entry.accuracyMeters,
            source = CellVerificationSource.LOCAL_ROOM_CACHE
        )
    }

    fun size(ttlMs: Long? = DEFAULT_TTL_MS): Int = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized 0
        readEntriesLocked(clockMs(), ttlMs).size
    }

    fun clear(): Boolean = synchronized(LOCK) {
        atomicFile.delete()
        !atomicFile.baseFile.hasAtomicFiles()
    }

    fun destroy(): Boolean = synchronized(LOCK) {
        val revoked = runCatching { keys.revoke(KeySlot.CELL_CACHE) }.getOrDefault(false)
        atomicFile.delete()
        revoked && !atomicFile.baseFile.hasAtomicFiles()
    }

    fun hasStoredCiphertext(): Boolean = synchronized(LOCK) {
        atomicFile.baseFile.exists() || File(atomicFile.baseFile.path + ".bak").exists()
    }

    private fun towerKey(tower: CellTower): String =
        "${tower.mcc}:${tower.mnc}:${tower.lac}:${tower.cid}:${tower.radioType.name}"

    private fun readEntriesLocked(nowMs: Long, ttlMs: Long?): Map<String, CachedCellLookupEntry> {
        val plaintext = runCatching { readPlaintext() }.getOrNull() ?: return emptyMap()
        return try {
            val array = runCatching { JSONArray(String(plaintext, Charsets.UTF_8)) }.getOrNull()
                ?: return emptyMap()
            val result = LinkedHashMap<String, CachedCellLookupEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val key = obj.optString("k", "").takeIf { it.isNotBlank() } ?: continue
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                val ts = obj.optLong("ts", 0L)
                if (!lat.isFinite() || !lon.isFinite() || ts <= 0L) continue
                if (ttlMs != null && ttlMs > 0L && (nowMs - ts > ttlMs || nowMs < ts - CLOCK_SKEW_TOLERANCE_MS)) {
                    continue
                }
                val acc = if (obj.has("acc") && !obj.isNull("acc")) obj.optInt("acc", -1).takeIf { it >= 0 } else null
                val provider = obj.optString("p", "external")
                result[key] = CachedCellLookupEntry(key, lat, lon, acc, provider, ts)
            }
            result
        } finally {
            plaintext.fill(0)
        }
    }

    private fun writeEntriesLocked(entries: List<CachedCellLookupEntry>): Boolean {
        if (entries.isEmpty()) {
            atomicFile.delete()
            return true
        }
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject().apply {
                    put("k", entry.key)
                    put("lat", entry.latitude)
                    put("lon", entry.longitude)
                    if (entry.accuracyMeters != null) put("acc", entry.accuracyMeters)
                    put("p", entry.provider)
                    put("ts", entry.storedAtMs)
                }
            )
        }
        val bytes = array.toString().toByteArray(Charsets.UTF_8)
        return try {
            writePlaintext(bytes)
            true
        } catch (_: Exception) {
            false
        } finally {
            bytes.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    private fun writePlaintext(plaintext: ByteArray) {
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Encrypted cell cache payload exceeds limit" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val aad = authenticatedHeader()
        var encrypted: ByteArray? = null
        var envelope: ByteArray? = null
        var stream: java.io.FileOutputStream? = null
        try {
            require(iv.size == GCM_NONCE_BYTES) { "Unexpected AES-GCM nonce size" }
            cipher.updateAAD(aad)
            encrypted = cipher.doFinal(plaintext)
            val bytes = ByteArrayOutputStream(HEADER_BYTES + iv.size + encrypted.size)
            DataOutputStream(bytes).use { output ->
                output.write(aad)
                output.writeByte(iv.size)
                output.write(iv)
                output.writeInt(encrypted.size)
                output.write(encrypted)
            }
            envelope = bytes.toByteArray()
            stream = atomicFile.startWrite()
            stream.write(envelope)
            atomicFile.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(atomicFile::failWrite)
            throw error
        } finally {
            iv?.fill(0)
            encrypted?.fill(0)
            envelope?.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    private fun readPlaintext(): ByteArray? {
        val raw = try {
            atomicFile.openRead().use { it.readBytes() }
        } catch (_: FileNotFoundException) {
            return null
        }
        var nonce: ByteArray? = null
        var encrypted: ByteArray? = null
        try {
            if (raw.size > MAX_ENVELOPE_BYTES) throw IOException("Encrypted cell cache envelope too large")
            DataInputStream(ByteArrayInputStream(raw)).use { input ->
                val magic = ByteArray(MAGIC.size).also(input::readFully)
                if (!magic.contentEquals(MAGIC)) throw IOException("Invalid cell cache magic")
                val version = input.readByte().toInt()
                if (version != FORMAT_VERSION) throw IOException("Unsupported cell cache version: $version")
                val nonceLength = input.readUnsignedByte()
                if (nonceLength != GCM_NONCE_BYTES) throw IOException("Invalid cell cache nonce size")
                nonce = ByteArray(nonceLength).also(input::readFully)
                val ciphertextLength = input.readInt()
                if (ciphertextLength < GCM_TAG_BYTES || ciphertextLength > MAX_ENVELOPE_BYTES ||
                    ciphertextLength != input.available()
                ) throw IOException("Invalid cell cache ciphertext length")
                encrypted = ByteArray(ciphertextLength).also(input::readFully)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getExistingKey(), GCMParameterSpec(GCM_TAG_BITS, nonce))
                cipher.updateAAD(authenticatedHeader())
                return cipher.doFinal(encrypted)
            }
        } finally {
            raw.fill(0)
            nonce?.fill(0)
            encrypted?.fill(0)
        }
    }

    private fun getExistingKey(): SecretKey =
        keys.read(KeySlot.CELL_CACHE) ?: throw GeneralSecurityException("Cell cache key is unavailable")

    private fun getOrCreateKey(): SecretKey =
        keys.read(KeySlot.CELL_CACHE) ?: keys.create(KeySlot.CELL_CACHE)

    private fun authenticatedHeader(): ByteArray = MAGIC + byteArrayOf(FORMAT_VERSION.toByte())

    companion object {
        private val LOCK = Any()
        private const val CACHE_FILE = "sentinel_cell_cache.enc"
        private val MAGIC = byteArrayOf('S'.code.toByte(), 'C'.code.toByte(), 'C'.code.toByte(), '1'.code.toByte())
        private const val FORMAT_VERSION = 1
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_NONCE_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val HEADER_BYTES = 10
        private const val MAX_PLAINTEXT_BYTES = 512 * 1024
        private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + 256
        private const val CLOCK_SKEW_TOLERANCE_MS = 60_000L
        const val DEFAULT_MAX_ENTRIES = 256
        const val DEFAULT_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
