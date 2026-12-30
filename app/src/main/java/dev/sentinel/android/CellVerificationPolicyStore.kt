package dev.sentinel.android

import android.content.Context
import android.util.AtomicFile
import dev.sentinel.android.cell.CellAutoVerifyConfig
import dev.sentinel.android.cell.CellBlacklistRegistry
import dev.sentinel.android.cell.CellBlacklistRulesConfig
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

internal class CellVerificationPolicyStore(
    context: Context,
    private val offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY
) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun loadAutoVerify(): CellAutoVerifyConfig {
        val rawCap = prefs.getInt(KEY_MAX_CELLS, CellAutoVerifyConfig.DEFAULT_MAX_CELLS_PER_REFRESH)
        val cap = if (rawCap <= 0) null else rawCap.coerceIn(1, 64)
        return CellAutoVerifyConfig(
            autoVerifyEachCell = prefs.getBoolean(KEY_AUTO_VERIFY, true),
            verifyNeighborCells = prefs.getBoolean(KEY_VERIFY_NEIGHBORS, true),
            maxCellsPerRefresh = cap,
            useLocalRoomCache = prefs.getBoolean(KEY_USE_ROOM, true),
            useBeaconDb = !offlineOnly && prefs.getBoolean(KEY_USE_BEACON_DB, true),
            useOpenCellId = !offlineOnly && prefs.getBoolean(KEY_USE_OPENCELLID, true),
            useUnwiredLabs = !offlineOnly && prefs.getBoolean(KEY_USE_UNWIRED, true),
            minProviderIntervalMs = prefs.getLong(KEY_MIN_INTERVAL_MS, CellAutoVerifyConfig.DEFAULT_MIN_PROVIDER_INTERVAL_MS)
                .coerceIn(0L, 10_000L),
            autoScanNearbyCells = prefs.getBoolean(KEY_AUTO_SCAN_NEARBY, true),
            autoScanIntervalSeconds = prefs.getInt(KEY_AUTO_SCAN_INTERVAL_SEC, CellAutoVerifyConfig.DEFAULT_AUTO_SCAN_INTERVAL_SECONDS)
                .coerceIn(CellAutoVerifyConfig.MIN_AUTO_SCAN_INTERVAL_SECONDS, CellAutoVerifyConfig.MAX_AUTO_SCAN_INTERVAL_SECONDS),
            autoScanOnHandover = prefs.getBoolean(KEY_AUTO_SCAN_ON_HANDOVER, true),
            autoLoadNearbyAreaTowers = !offlineOnly && prefs.getBoolean(KEY_AUTO_LOAD_AREA, true)
        )
    }

    fun saveAutoVerify(config: CellAutoVerifyConfig) {
        val eff = config.effectiveForOffline(offlineOnly)
        prefs.edit()
            .putBoolean(KEY_AUTO_VERIFY, eff.autoVerifyEachCell)
            .putBoolean(KEY_VERIFY_NEIGHBORS, eff.verifyNeighborCells)
            .putInt(KEY_MAX_CELLS, eff.safeMaxCellsPerRefresh ?: UNLIMITED_SENTINEL)
            .putBoolean(KEY_USE_ROOM, eff.useLocalRoomCache)
            .putBoolean(KEY_USE_BEACON_DB, eff.useBeaconDb)
            .putBoolean(KEY_USE_OPENCELLID, eff.useOpenCellId)
            .putBoolean(KEY_USE_UNWIRED, eff.useUnwiredLabs)
            .putLong(KEY_MIN_INTERVAL_MS, eff.minProviderIntervalMs.coerceIn(0L, 10_000L))
            .putBoolean(KEY_AUTO_SCAN_NEARBY, eff.autoScanNearbyCells)
            .putInt(KEY_AUTO_SCAN_INTERVAL_SEC, eff.safeAutoScanIntervalSeconds)
            .putBoolean(KEY_AUTO_SCAN_ON_HANDOVER, eff.autoScanOnHandover)
            .putBoolean(KEY_AUTO_LOAD_AREA, eff.autoLoadNearbyAreaTowers)
            .apply()
    }

    fun loadBlacklistRules(): CellBlacklistRulesConfig = CellBlacklistRulesConfig(
        blacklistEnabled = prefs.getBoolean(KEY_BL_ENABLED, true),
        autoBlacklistEnabled = prefs.getBoolean(KEY_BL_AUTO, true),
        ruleNotFoundInProviders = prefs.getBoolean(KEY_BL_RULE_NOT_FOUND, true),
        minMissesBeforeBlacklist = prefs.getInt(KEY_BL_MIN_MISSES, CellBlacklistRulesConfig.DEFAULT_MIN_MISSES_BEFORE_BLACKLIST)
            .coerceIn(1, 10),
        ruleDowngrade2G = prefs.getBoolean(KEY_BL_RULE_DOWNGRADE_2G, true),
        ruleUnusuallyStrong2G = prefs.getBoolean(KEY_BL_RULE_STRONG_2G, true),
        strong2GThresholdDbm = prefs.getInt(KEY_BL_STRONG_2G_DBM, CellBlacklistRulesConfig.DEFAULT_STRONG_2G_THRESHOLD_DBM)
            .coerceIn(-75, -25),
        ruleSignalSpikeOrIsolation = prefs.getBoolean(KEY_BL_RULE_SPIKE_ISOLATION, true),
        ruleUnexpected2GInRegion = prefs.getBoolean(KEY_BL_RULE_UNEXPECTED_2G, true),
        notifyOnBlacklistHit = prefs.getBoolean(KEY_BL_NOTIFY, true)
    )

    fun saveBlacklistRules(rules: CellBlacklistRulesConfig) {
        prefs.edit()
            .putBoolean(KEY_BL_ENABLED, rules.blacklistEnabled)
            .putBoolean(KEY_BL_AUTO, rules.autoBlacklistEnabled)
            .putBoolean(KEY_BL_RULE_NOT_FOUND, rules.ruleNotFoundInProviders)
            .putInt(KEY_BL_MIN_MISSES, rules.safeMinMisses)
            .putBoolean(KEY_BL_RULE_DOWNGRADE_2G, rules.ruleDowngrade2G)
            .putBoolean(KEY_BL_RULE_STRONG_2G, rules.ruleUnusuallyStrong2G)
            .putInt(KEY_BL_STRONG_2G_DBM, rules.safeStrong2GThresholdDbm)
            .putBoolean(KEY_BL_RULE_SPIKE_ISOLATION, rules.ruleSignalSpikeOrIsolation)
            .putBoolean(KEY_BL_RULE_UNEXPECTED_2G, rules.ruleUnexpected2GInRegion)
            .putBoolean(KEY_BL_NOTIFY, rules.notifyOnBlacklistHit)
            .apply()
    }

    fun resetDefaults(): Pair<CellAutoVerifyConfig, CellBlacklistRulesConfig> {
        val auto = CellAutoVerifyConfig.Defaults.effectiveForOffline(offlineOnly)
        val bl = CellBlacklistRulesConfig.Defaults
        saveAutoVerify(auto)
        saveBlacklistRules(bl)
        return auto to bl
    }

    companion object {
        internal const val FILE = "sentinel_cell_policy"
        private const val UNLIMITED_SENTINEL = -1
        private const val KEY_AUTO_VERIFY = "auto_verify_each_cell"
        private const val KEY_VERIFY_NEIGHBORS = "verify_neighbor_cells"
        private const val KEY_MAX_CELLS = "max_cells_per_refresh"
        private const val KEY_USE_ROOM = "use_local_room_cache"
        private const val KEY_USE_BEACON_DB = "use_beacon_db"
        private const val KEY_USE_OPENCELLID = "use_opencellid"
        private const val KEY_USE_UNWIRED = "use_unwired_labs"
        private const val KEY_MIN_INTERVAL_MS = "min_provider_interval_ms"
        private const val KEY_AUTO_SCAN_NEARBY = "auto_scan_nearby_cells"
        private const val KEY_AUTO_SCAN_INTERVAL_SEC = "auto_scan_interval_sec"
        private const val KEY_AUTO_SCAN_ON_HANDOVER = "auto_scan_on_handover"
        private const val KEY_AUTO_LOAD_AREA = "auto_load_nearby_area_towers"
        private const val KEY_BL_ENABLED = "bl_enabled"
        private const val KEY_BL_AUTO = "bl_auto"
        private const val KEY_BL_RULE_NOT_FOUND = "bl_rule_not_found"
        private const val KEY_BL_MIN_MISSES = "bl_min_misses"
        private const val KEY_BL_RULE_DOWNGRADE_2G = "bl_rule_downgrade_2g"
        private const val KEY_BL_RULE_STRONG_2G = "bl_rule_strong_2g"
        private const val KEY_BL_STRONG_2G_DBM = "bl_strong_2g_dbm"
        private const val KEY_BL_RULE_SPIKE_ISOLATION = "bl_rule_spike_isolation"
        private const val KEY_BL_RULE_UNEXPECTED_2G = "bl_rule_unexpected_2g"
        private const val KEY_BL_NOTIFY = "bl_notify"
    }
}

/**
 * AES-256-GCM encrypted on-device storage for blacklisted & trusted cell tower IDs.
 * Stored inside noBackupFilesDir (never backed up to cloud) using KeySlot.CELL_CACHE,
 * honoring VaultDestructionMarker fail-closed semantics.
 */
internal class EncryptedCellBlacklistStore internal constructor(
    context: Context,
    private val keys: KeyStoreBridge
) {
    constructor(context: Context) : this(context, AndroidKeyStoreBridge)

    private val atomicFile = AtomicFile(File(context.noBackupFilesDir, BLACKLIST_FILE))
    private val destructionMarker = VaultDestructionMarker(context)

    fun load(): CellBlacklistRegistry = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized CellBlacklistRegistry()
        val raw = readDecryptedLocked() ?: return@synchronized CellBlacklistRegistry()
        CellBlacklistRegistry.deserialize(raw)
    }

    fun save(registry: CellBlacklistRegistry): Boolean = synchronized(LOCK) {
        if (destructionMarker.present) return@synchronized false
        val serialized = registry.serialize()
        if (serialized.isBlank()) {
            atomicFile.delete()
            return@synchronized true
        }
        writeEncryptedLocked(serialized)
    }

    fun clear() = synchronized(LOCK) {
        atomicFile.delete()
    }

    private fun readDecryptedLocked(): String? {
        val raw = try {
            atomicFile.readFully()
        } catch (_: FileNotFoundException) {
            return null
        } catch (_: IOException) {
            return null
        }
        if (raw.isEmpty()) return null
        val key: SecretKey = try {
            keys.read(KeySlot.CELL_CACHE) ?: return null
        } catch (_: Exception) {
            return null
        }
        return try {
            val input = DataInputStream(ByteArrayInputStream(raw))
            val version = input.readByte().toInt()
            if (version != FORMAT_VERSION) return null
            val ivLen = input.readInt()
            if (ivLen !in 12..32) return null
            val iv = ByteArray(ivLen)
            input.readFully(iv)
            val cipherLen = input.readInt()
            if (cipherLen <= 0 || cipherLen > MAX_BLOB_BYTES) return null
            val ciphertext = ByteArray(cipherLen)
            input.readFully(ciphertext)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD)
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    private fun writeEncryptedLocked(payload: String): Boolean {
        val key: SecretKey = try {
            keys.read(KeySlot.CELL_CACHE) ?: keys.create(KeySlot.CELL_CACHE)
        } catch (_: Exception) {
            return false
        }
        return try {
            val plaintext = payload.toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(AAD)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext)
            val out = ByteArrayOutputStream(1 + 4 + iv.size + 4 + ciphertext.size)
            DataOutputStream(out).use { data ->
                data.writeByte(FORMAT_VERSION)
                data.writeInt(iv.size)
                data.write(iv)
                data.writeInt(ciphertext.size)
                data.write(ciphertext)
            }
            val stream = atomicFile.startWrite()
            try {
                stream.write(out.toByteArray())
                atomicFile.finishWrite(stream)
            } catch (e: IOException) {
                atomicFile.failWrite(stream)
                throw e
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        internal const val BLACKLIST_FILE = "sentinel-cell-blacklist.v1"
        private const val FORMAT_VERSION = 1
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val MAX_BLOB_BYTES = 512 * 1024
        private val AAD = "sentinel-cell-blacklist-v1".toByteArray(Charsets.UTF_8)
        private val LOCK = Any()
    }
}
