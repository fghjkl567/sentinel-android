package dev.sentinel.android.cell

/**
 * Configurable per-base-station provider verification policy (Pure Kotlin).
 * Enabled by default in standard builds so every observed BS (serving + neighbors)
 * is checked automatically across enabled local and international providers.
 */
data class CellAutoVerifyConfig(
    val autoVerifyEachCell: Boolean = true,
    val verifyNeighborCells: Boolean = true,
    val maxCellsPerRefresh: Int? = DEFAULT_MAX_CELLS_PER_REFRESH,
    val useLocalRoomCache: Boolean = true,
    val useBeaconDb: Boolean = true,
    val useOpenCellId: Boolean = true,
    val useUnwiredLabs: Boolean = true,
    val minProviderIntervalMs: Long = DEFAULT_MIN_PROVIDER_INTERVAL_MS,
    val autoScanNearbyCells: Boolean = true,
    val autoScanIntervalSeconds: Int = DEFAULT_AUTO_SCAN_INTERVAL_SECONDS,
    val autoScanOnHandover: Boolean = true,
    val autoLoadNearbyAreaTowers: Boolean = true
) {
    val safeMaxCellsPerRefresh: Int?
        get() = maxCellsPerRefresh?.coerceIn(1, 64)

    val safeAutoScanIntervalSeconds: Int
        get() = autoScanIntervalSeconds.coerceIn(MIN_AUTO_SCAN_INTERVAL_SECONDS, MAX_AUTO_SCAN_INTERVAL_SECONDS)

    fun effectiveAllowNetwork(offlineOnly: Boolean): Boolean =
        !offlineOnly && (useBeaconDb || useOpenCellId || useUnwiredLabs)

    fun effectiveForOffline(offlineOnly: Boolean): CellAutoVerifyConfig =
        if (!offlineOnly) this else copy(
            useBeaconDb = false,
            useOpenCellId = false,
            useUnwiredLabs = false,
            autoLoadNearbyAreaTowers = false
        )

    fun activeProviderSummary(isRussian: Boolean, offlineOnly: Boolean = false): String {
        val eff = effectiveForOffline(offlineOnly)
        val names = buildList {
            if (eff.useLocalRoomCache) add("Room")
            if (eff.useBeaconDb) add("BeaconDB")
            if (eff.useOpenCellId) add("OpenCellID")
            if (eff.useUnwiredLabs) add("Unwired Labs")
        }
        return if (names.isEmpty()) {
            if (isRussian) "провайдеры отключены" else "no providers enabled"
        } else {
            names.joinToString(" → ")
        }
    }

    companion object {
        const val DEFAULT_MAX_CELLS_PER_REFRESH = 8
        const val DEFAULT_MIN_PROVIDER_INTERVAL_MS = 1_500L
        const val DEFAULT_AUTO_SCAN_INTERVAL_SECONDS = 30
        const val MIN_AUTO_SCAN_INTERVAL_SECONDS = 10
        const val MAX_AUTO_SCAN_INTERVAL_SECONDS = 300
        val Defaults = CellAutoVerifyConfig()
    }
}

/**
 * Configurable rules for flagging and adding suspicious base stations to the on-device Blacklist (ЧС).
 * Platform boundary: standard Android apps cannot block modem RF attachment to a tower;
 * blacklisting permanently flags the tower, elevates risk alerts, highlights it on the map,
 * and logs/notifies on repeat sightings.
 */
data class CellBlacklistRulesConfig(
    val blacklistEnabled: Boolean = true,
    val autoBlacklistEnabled: Boolean = true,
    val ruleNotFoundInProviders: Boolean = true,
    val minMissesBeforeBlacklist: Int = DEFAULT_MIN_MISSES_BEFORE_BLACKLIST,
    val ruleDowngrade2G: Boolean = true,
    val ruleUnusuallyStrong2G: Boolean = true,
    val strong2GThresholdDbm: Int = DEFAULT_STRONG_2G_THRESHOLD_DBM,
    val ruleSignalSpikeOrIsolation: Boolean = true,
    val ruleUnexpected2GInRegion: Boolean = true,
    val notifyOnBlacklistHit: Boolean = true
) {
    val safeMinMisses: Int
        get() = minMissesBeforeBlacklist.coerceIn(1, 10)

    val safeStrong2GThresholdDbm: Int
        get() = strong2GThresholdDbm.coerceIn(-75, -25)

    companion object {
        const val DEFAULT_MIN_MISSES_BEFORE_BLACKLIST = 2
        const val DEFAULT_STRONG_2G_THRESHOLD_DBM = -52
        val Defaults = CellBlacklistRulesConfig()
    }
}

enum class CellTowerCheckState {
    VERIFIED,
    NOT_FOUND,
    DOWNGRADE_2G,
    SKIPPED_OFFLINE,
    INCOMPLETE_ID
}

data class CellTowerCheckStatus(
    val key: CellTowerKey,
    val state: CellTowerCheckState,
    val providerLabel: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Int? = null,
    val checkedProviders: List<String> = emptyList(),
    val checkedAtMs: Long = 0L,
    val detail: String = ""
) {
    fun badgeLabel(isRussian: Boolean): String = when (state) {
        CellTowerCheckState.VERIFIED -> "✓ ${providerLabel ?: if (isRussian) "Подтверждена" else "Verified"}"
        CellTowerCheckState.NOT_FOUND -> if (isRussian) "⚠ Не найдена в базах" else "⚠ Not in databases"
        CellTowerCheckState.DOWNGRADE_2G -> if (isRussian) "⚠ Сброс в 2G" else "⚠ 2G downgrade"
        CellTowerCheckState.SKIPPED_OFFLINE -> if (isRussian) "Офлайн" else "Offline"
        CellTowerCheckState.INCOMPLETE_ID -> if (isRussian) "Нет полного ID" else "Incomplete ID"
    }
}

data class BlacklistedCellEntry(
    val key: CellTowerKey,
    val reasonCodes: Set<String>,
    val reasonSummary: String,
    val addedAtMs: Long,
    val lastSeenAtMs: Long,
    val hitCount: Int = 1,
    val manual: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Int? = null,
    val locationSource: String? = null
) {
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()
}

data class BlacklistEvaluationInput(
    val key: CellTowerKey,
    val technology: String,
    val signalDbm: Int? = null,
    val isServing: Boolean = true,
    val notFoundInCheckedProviders: Boolean = false,
    val downgrade2GDetected: Boolean = false,
    val signalSpikeOrIsolationDetected: Boolean = false,
    val unexpected2GInRegionDetected: Boolean = false,
    val consecutiveProviderMisses: Int = 0
)

data class BlacklistDecision(
    val isBlacklistedNow: Boolean,
    val newlyBlacklisted: Boolean,
    val isTrusted: Boolean,
    val matchedRuleCodes: Set<String>,
    val reasonSummary: String
)

object CellBlacklistEvaluator {
    const val RULE_NOT_FOUND = "BL_NOT_FOUND_IN_PROVIDERS"
    const val RULE_DOWNGRADE_2G = "BL_DOWNGRADE_2G"
    const val RULE_STRONG_2G = "BL_STRONG_2G_SIGNAL"
    const val RULE_SIGNAL_SPIKE_OR_ISOLATION = "BL_SIGNAL_SPIKE_OR_ISOLATION"
    const val RULE_UNEXPECTED_2G_REGION = "BL_UNEXPECTED_2G_REGION"
    const val RULE_MANUAL = "BL_MANUAL"

    fun evaluate(
        input: BlacklistEvaluationInput,
        rules: CellBlacklistRulesConfig,
        alreadyBlacklisted: Boolean,
        isTrusted: Boolean,
        isRussian: Boolean
    ): BlacklistDecision {
        if (!rules.blacklistEnabled) {
            return BlacklistDecision(
                isBlacklistedNow = false,
                newlyBlacklisted = false,
                isTrusted = isTrusted,
                matchedRuleCodes = emptySet(),
                reasonSummary = ""
            )
        }
        if (isTrusted) {
            return BlacklistDecision(
                isBlacklistedNow = false,
                newlyBlacklisted = false,
                isTrusted = true,
                matchedRuleCodes = emptySet(),
                reasonSummary = ""
            )
        }

        val matched = linkedSetOf<String>()
        val reasons = mutableListOf<String>()

        if (rules.ruleDowngrade2G && input.downgrade2GDetected) {
            matched += RULE_DOWNGRADE_2G
            reasons += if (isRussian) "сброс сети в 2G" else "2G downgrade"
        }
        val isGsm = input.technology.equals("GSM", ignoreCase = true)
        if (rules.ruleUnusuallyStrong2G && isGsm && input.signalDbm != null &&
            input.signalDbm in rules.safeStrong2GThresholdDbm..-10
        ) {
            matched += RULE_STRONG_2G
            reasons += if (isRussian) {
                "аномально сильный 2G (${input.signalDbm} dBm)"
            } else {
                "abnormally strong 2G (${input.signalDbm} dBm)"
            }
        }
        if (rules.ruleSignalSpikeOrIsolation && input.signalSpikeOrIsolationDetected) {
            matched += RULE_SIGNAL_SPIKE_OR_ISOLATION
            reasons += if (isRussian) {
                "резкий скачок сигнала / обнуление соседей"
            } else {
                "signal jump / neighbor wipeout"
            }
        }
        if (rules.ruleUnexpected2GInRegion && input.unexpected2GInRegionDetected) {
            matched += RULE_UNEXPECTED_2G_REGION
            reasons += if (isRussian) "2G в регионе с отключённым 2G" else "2G in 2G-sunset region"
        }
        if (rules.ruleNotFoundInProviders && input.notFoundInCheckedProviders &&
            input.consecutiveProviderMisses >= rules.safeMinMisses
        ) {
            matched += RULE_NOT_FOUND
            reasons += if (isRussian) {
                "не найдена в базах провайдеров (${input.consecutiveProviderMisses}×)"
            } else {
                "not found in provider databases (${input.consecutiveProviderMisses}×)"
            }
        }

        if (alreadyBlacklisted) {
            return BlacklistDecision(
                isBlacklistedNow = true,
                newlyBlacklisted = false,
                isTrusted = false,
                matchedRuleCodes = matched,
                reasonSummary = reasons.joinToString("; ")
            )
        }

        val shouldAutoAdd = rules.autoBlacklistEnabled && matched.isNotEmpty()
        return BlacklistDecision(
            isBlacklistedNow = shouldAutoAdd,
            newlyBlacklisted = shouldAutoAdd,
            isTrusted = false,
            matchedRuleCodes = matched,
            reasonSummary = reasons.joinToString("; ")
        )
    }

    fun platformBoundaryNotice(isRussian: Boolean): String = if (isRussian) {
        "Граница Android: обычное приложение не может аппаратно заблокировать подключение модема к базовой станции. ЧС постоянно помечает сомнительную БС, мгновенно повышает уровень тревоги, выделяет её красным на карте и уведомляет при повторном появлении."
    } else {
        "Android boundary: a standard app cannot block modem RF attachment to a base station. The blacklist permanently marks suspicious towers, raises immediate risk alerts, highlights them in red on the map, and notifies on repeat sightings."
    }
}

/**
 * Pure-Kotlin registry holding blacklisted base stations, user-trusted (allowlisted) base stations,
 * and per-tower consecutive provider miss counts.
 */
class CellBlacklistRegistry(
    initialBlacklisted: List<BlacklistedCellEntry> = emptyList(),
    initialTrusted: Set<CellTowerKey> = emptySet(),
    initialMissCounts: Map<CellTowerKey, Int> = emptyMap(),
    private val maxEntries: Int = MAX_ENTRIES
) {
    private val blacklisted = LinkedHashMap<CellTowerKey, BlacklistedCellEntry>()
    private val trusted = LinkedHashSet<CellTowerKey>()
    private val missCounts = LinkedHashMap<CellTowerKey, Int>()

    init {
        initialBlacklisted.forEach { blacklisted[it.key] = it }
        trusted.addAll(initialTrusted)
        initialMissCounts.forEach { (k, v) -> if (v > 0) missCounts[k] = v }
        trimToCap()
    }

    val blacklistedEntries: List<BlacklistedCellEntry>
        get() = blacklisted.values.sortedByDescending { it.lastSeenAtMs }

    val trustedKeys: Set<CellTowerKey>
        get() = trusted.toSet()

    val size: Int get() = blacklisted.size

    fun isBlacklisted(key: CellTowerKey): Boolean = key in blacklisted

    fun isTrusted(key: CellTowerKey): Boolean = key in trusted

    fun getEntry(key: CellTowerKey): BlacklistedCellEntry? = blacklisted[key]

    fun recordProviderMiss(key: CellTowerKey): Int {
        val next = (missCounts[key] ?: 0) + 1
        missCounts[key] = next
        return next
    }

    fun clearProviderMisses(key: CellTowerKey) {
        missCounts.remove(key)
    }

    fun missCount(key: CellTowerKey): Int = missCounts[key] ?: 0

    fun recordHit(
        key: CellTowerKey,
        nowMs: Long,
        extraReasons: Set<String> = emptySet(),
        extraSummary: String = "",
        latitude: Double? = null,
        longitude: Double? = null,
        accuracyMeters: Int? = null,
        locationSource: String? = null
    ): BlacklistedCellEntry? {
        val existing = blacklisted[key] ?: return null
        val mergedSummary = when {
            extraSummary.isBlank() -> existing.reasonSummary
            existing.reasonSummary.contains(extraSummary, ignoreCase = true) -> existing.reasonSummary
            existing.reasonSummary.isBlank() -> extraSummary
            else -> "${existing.reasonSummary}; $extraSummary"
        }
        val hasNewCoords = latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()
        val acceptCoords = hasNewCoords && (!existing.hasCoordinates || locationSourceRank(locationSource) >= locationSourceRank(existing.locationSource))
        val updated = existing.copy(
            reasonCodes = existing.reasonCodes + extraReasons,
            reasonSummary = mergedSummary,
            lastSeenAtMs = nowMs,
            hitCount = existing.hitCount + 1,
            latitude = if (acceptCoords) latitude else existing.latitude,
            longitude = if (acceptCoords) longitude else existing.longitude,
            accuracyMeters = if (acceptCoords) accuracyMeters else existing.accuracyMeters,
            locationSource = if (acceptCoords) locationSource else existing.locationSource
        )
        blacklisted[key] = updated
        return updated
    }

    fun addOrUpdate(
        key: CellTowerKey,
        reasonCodes: Set<String>,
        reasonSummary: String,
        nowMs: Long,
        manual: Boolean,
        latitude: Double? = null,
        longitude: Double? = null,
        accuracyMeters: Int? = null,
        locationSource: String? = null
    ): BlacklistedCellEntry {
        trusted.remove(key)
        val existing = blacklisted[key]
        val hasNewCoords = latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()
        val entry = if (existing != null) {
            val acceptCoords = hasNewCoords && (!existing.hasCoordinates || locationSourceRank(locationSource) >= locationSourceRank(existing.locationSource))
            existing.copy(
                reasonCodes = existing.reasonCodes + reasonCodes,
                reasonSummary = reasonSummary.ifBlank { existing.reasonSummary },
                lastSeenAtMs = nowMs,
                hitCount = existing.hitCount + 1,
                manual = existing.manual || manual,
                latitude = if (acceptCoords) latitude else existing.latitude,
                longitude = if (acceptCoords) longitude else existing.longitude,
                accuracyMeters = if (acceptCoords) accuracyMeters else existing.accuracyMeters,
                locationSource = if (acceptCoords) locationSource else existing.locationSource
            )
        } else {
            BlacklistedCellEntry(
                key = key,
                reasonCodes = reasonCodes,
                reasonSummary = reasonSummary,
                addedAtMs = nowMs,
                lastSeenAtMs = nowMs,
                hitCount = 1,
                manual = manual,
                latitude = if (hasNewCoords) latitude else null,
                longitude = if (hasNewCoords) longitude else null,
                accuracyMeters = if (hasNewCoords) accuracyMeters else null,
                locationSource = if (hasNewCoords) locationSource else null
            )
        }
        blacklisted[key] = entry
        trimToCap()
        return entry
    }

    fun updateCoordinatesIfMissing(
        key: CellTowerKey,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Int?,
        locationSource: String?
    ): Boolean {
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        val existing = blacklisted[key] ?: return false
        if (existing.hasCoordinates) return false
        blacklisted[key] = existing.copy(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters,
            locationSource = locationSource
        )
        return true
    }

    fun updateCoordinatesIfBetter(
        key: CellTowerKey,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Int?,
        locationSource: String?
    ): Boolean {
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        val existing = blacklisted[key] ?: return false
        val shouldReplace = !existing.hasCoordinates ||
            locationSourceRank(locationSource) >= locationSourceRank(existing.locationSource)
        if (!shouldReplace) return false
        blacklisted[key] = existing.copy(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters,
            locationSource = locationSource
        )
        return true
    }

    private fun locationSourceRank(source: String?): Int = when (source?.uppercase()) {
        null, "" -> 0
        "ROOM_AREA", "NEIGHBOR_BS" -> 1
        "NET" -> 2
        "TRIANGULATION" -> 3
        "GPS", "BS", "ROOM", "BEACONDB", "OPENCELLID", "UNWIRED LABS" -> 4
        else -> 2
    }

    fun removeFromBlacklist(key: CellTowerKey): Boolean {
        missCounts.remove(key)
        return blacklisted.remove(key) != null
    }

    /**
     * Auto-heals a non-manual blacklist entry when the tower was auto-blacklisted SOLELY
     * due to a temporary provider lookup miss (NOT_FOUND_IN_PROVIDERS) and has now been
     * verified in Room / OpenCellID / BeaconDB / Unwired Labs.
     * Manual entries and entries with RF anomaly reasons (2G downgrade, strong 2G, spike)
     * are strictly preserved.
     */
    fun clearAutoBlacklistIfOnlyProviderMiss(key: CellTowerKey): Boolean {
        missCounts.remove(key)
        val existing = blacklisted[key] ?: return false
        if (existing.manual) return false
        if (existing.reasonCodes.isEmpty()) return false
        if (!existing.reasonCodes.all { it == CellBlacklistEvaluator.RULE_NOT_FOUND }) return false
        return blacklisted.remove(key) != null
    }

    fun markTrusted(key: CellTowerKey) {
        blacklisted.remove(key)
        missCounts.remove(key)
        trusted.add(key)
    }

    fun removeTrusted(key: CellTowerKey): Boolean = trusted.remove(key)

    fun clearBlacklist() {
        blacklisted.clear()
        missCounts.clear()
    }

    fun clearAll() {
        blacklisted.clear()
        trusted.clear()
        missCounts.clear()
    }

    private fun trimToCap() {
        val cap = maxEntries.coerceAtLeast(16)
        while (blacklisted.size > cap) {
            val oldest = blacklisted.values.minByOrNull { it.lastSeenAtMs } ?: break
            blacklisted.remove(oldest.key)
        }
    }

    fun serialize(): String {
        val lines = mutableListOf<String>()
        for (entry in blacklisted.values) {
            val safeSummary = entry.reasonSummary.replace("\n", " ").replace("|", "/")
            val codes = entry.reasonCodes.joinToString(",")
            if (entry.hasCoordinates) {
                val safeSrc = entry.locationSource.orEmpty().replace("\n", " ").replace("|", "/")
                lines += listOf(
                    "B2",
                    entry.key.technology,
                    entry.key.mcc,
                    entry.key.mnc,
                    entry.key.areaCode.toString(),
                    entry.key.cellId.toString(),
                    codes,
                    entry.addedAtMs.toString(),
                    entry.lastSeenAtMs.toString(),
                    entry.hitCount.toString(),
                    if (entry.manual) "1" else "0",
                    entry.latitude.toString(),
                    entry.longitude.toString(),
                    entry.accuracyMeters?.toString().orEmpty(),
                    safeSrc,
                    safeSummary
                ).joinToString("|")
            } else {
                lines += listOf(
                    "B",
                    entry.key.technology,
                    entry.key.mcc,
                    entry.key.mnc,
                    entry.key.areaCode.toString(),
                    entry.key.cellId.toString(),
                    codes,
                    entry.addedAtMs.toString(),
                    entry.lastSeenAtMs.toString(),
                    entry.hitCount.toString(),
                    if (entry.manual) "1" else "0",
                    safeSummary
                ).joinToString("|")
            }
        }
        for (key in trusted) {
            lines += listOf("T", key.technology, key.mcc, key.mnc, key.areaCode.toString(), key.cellId.toString())
                .joinToString("|")
        }
        for ((key, count) in missCounts) {
            if (count > 0 && key !in blacklisted && key !in trusted) {
                lines += listOf("M", key.technology, key.mcc, key.mnc, key.areaCode.toString(), key.cellId.toString(), count.toString())
                    .joinToString("|")
            }
        }
        return lines.joinToString("\n")
    }

    companion object {
        const val MAX_ENTRIES = 512

        fun deserialize(raw: String?): CellBlacklistRegistry {
            if (raw.isNullOrBlank()) return CellBlacklistRegistry()
            val bl = mutableListOf<BlacklistedCellEntry>()
            val tr = linkedSetOf<CellTowerKey>()
            val misses = linkedMapOf<CellTowerKey, Int>()
            raw.lineSequence().forEach { line ->
                val parts = line.split("|")
                if (parts.isEmpty()) return@forEach
                when (parts[0]) {
                    "B" -> if (parts.size >= 12) {
                        val area = parts[4].toLongOrNull() ?: return@forEach
                        val cid = parts[5].toLongOrNull() ?: return@forEach
                        val added = parts[7].toLongOrNull() ?: 0L
                        val seen = parts[8].toLongOrNull() ?: added
                        val hits = parts[9].toIntOrNull()?.coerceAtLeast(1) ?: 1
                        val manual = parts[10] == "1"
                        val codes = parts[6].split(",").filter { it.isNotBlank() }.toSet()
                        val summary = parts.drop(11).joinToString("|")
                        bl += BlacklistedCellEntry(
                            key = CellTowerKey(parts[1], parts[2], parts[3], area, cid),
                            reasonCodes = codes,
                            reasonSummary = summary,
                            addedAtMs = added,
                            lastSeenAtMs = seen,
                            hitCount = hits,
                            manual = manual
                        )
                    }
                    "B2" -> if (parts.size >= 16) {
                        val area = parts[4].toLongOrNull() ?: return@forEach
                        val cid = parts[5].toLongOrNull() ?: return@forEach
                        val added = parts[7].toLongOrNull() ?: 0L
                        val seen = parts[8].toLongOrNull() ?: added
                        val hits = parts[9].toIntOrNull()?.coerceAtLeast(1) ?: 1
                        val manual = parts[10] == "1"
                        val lat = parts[11].toDoubleOrNull()?.takeIf { it.isFinite() }
                        val lon = parts[12].toDoubleOrNull()?.takeIf { it.isFinite() }
                        val acc = parts[13].toIntOrNull()?.takeIf { it > 0 }
                        val locSrc = parts[14].takeIf { it.isNotBlank() }
                        val codes = parts[6].split(",").filter { it.isNotBlank() }.toSet()
                        val summary = parts.drop(15).joinToString("|")
                        bl += BlacklistedCellEntry(
                            key = CellTowerKey(parts[1], parts[2], parts[3], area, cid),
                            reasonCodes = codes,
                            reasonSummary = summary,
                            addedAtMs = added,
                            lastSeenAtMs = seen,
                            hitCount = hits,
                            manual = manual,
                            latitude = lat,
                            longitude = lon,
                            accuracyMeters = acc,
                            locationSource = locSrc
                        )
                    }
                    "T" -> if (parts.size >= 6) {
                        val area = parts[4].toLongOrNull() ?: return@forEach
                        val cid = parts[5].toLongOrNull() ?: return@forEach
                        tr += CellTowerKey(parts[1], parts[2], parts[3], area, cid)
                    }
                    "M" -> if (parts.size >= 7) {
                        val area = parts[4].toLongOrNull() ?: return@forEach
                        val cid = parts[5].toLongOrNull() ?: return@forEach
                        val count = parts[6].toIntOrNull()?.coerceAtLeast(1) ?: return@forEach
                        misses[CellTowerKey(parts[1], parts[2], parts[3], area, cid)] = count
                    }
                }
            }
            return CellBlacklistRegistry(
                initialBlacklisted = bl,
                initialTrusted = tr,
                initialMissCounts = misses
            )
        }
    }
}
