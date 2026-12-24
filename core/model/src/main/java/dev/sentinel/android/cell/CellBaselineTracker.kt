package dev.sentinel.android.cell

enum class CellFamiliarity {
    NEW_CELL,
    FAMILIAR_CELL
}

enum class ObservationConfidenceLevel {
    LOW,
    MEDIUM,
    HIGH
}

data class CellTowerKey(
    val technology: String,
    val mcc: String,
    val mnc: String,
    val areaCode: Long,
    val cellId: Long
) {
    fun compactId(): String = "${technology.uppercase()}|$mcc|$mnc|$areaCode|$cellId"

    companion object {
        fun parse(raw: String): CellTowerKey? {
            val parts = raw.split('|')
            if (parts.size != 5) return null
            val tech = parts[0].trim().takeIf { it.isNotEmpty() } ?: return null
            val mcc = parts[1].trim().takeIf { it.isNotEmpty() } ?: return null
            val mnc = parts[2].trim().takeIf { it.isNotEmpty() } ?: return null
            val area = parts[3].toLongOrNull() ?: return null
            val cid = parts[4].toLongOrNull() ?: return null
            return CellTowerKey(tech, mcc, mnc, area, cid)
        }
    }
}

data class FamiliarCellRecord(
    val key: CellTowerKey,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val seenCount: Int,
    val lastSignalDbm: Int
)

data class CellBaselineAssessment(
    val familiarity: CellFamiliarity,
    val seenCount: Int,
    val totalTrackedCells: Int,
    val confidence: ObservationConfidenceLevel,
    val isStaleSample: Boolean
) {
    fun summary(isRussian: Boolean): String {
        val status = when (familiarity) {
            CellFamiliarity.FAMILIAR_CELL -> if (isRussian) {
                "Знакомая сота (наблюдений: $seenCount)"
            } else {
                "Familiar cell (observations: $seenCount)"
            }
            CellFamiliarity.NEW_CELL -> if (isRussian) {
                "Новая сота (первое наблюдение)"
            } else {
                "New cell (first observation)"
            }
        }
        val conf = when (confidence) {
            ObservationConfidenceLevel.HIGH -> if (isRussian) "высокая" else "high"
            ObservationConfidenceLevel.MEDIUM -> if (isRussian) "средняя" else "medium"
            ObservationConfidenceLevel.LOW -> if (isRussian) "низкая" else "low"
        }
        val staleHint = if (isStaleSample) {
            if (isRussian) " · кэш Android >60 с" else " · Android cache >60 s"
        } else ""
        return if (isRussian) {
            "$status · достоверность: $conf$staleHint (в локальной базе: $totalTrackedCells)"
        } else {
            "$status · confidence: $conf$staleHint (local baseline: $totalTrackedCells)"
        }
    }
}

class CellBaselineTracker(
    initialRecords: List<FamiliarCellRecord> = emptyList(),
    maxEntries: Int? = MAX_ENTRIES,
    retentionMs: Long? = DEFAULT_RETENTION_MS
) {
    private var maxEntriesLimit: Int? = maxEntries?.coerceAtLeast(1)
    private var retentionMsLimit: Long? = retentionMs?.coerceAtLeast(1L)
    private val records = LinkedHashMap<CellTowerKey, FamiliarCellRecord>()

    init {
        val capped = maxEntriesLimit?.let { initialRecords.takeLast(it) } ?: initialRecords
        for (record in capped) {
            records[record.key] = record
        }
    }

    val size: Int get() = records.size
    val maxEntries: Int? get() = maxEntriesLimit
    val retentionMs: Long? get() = retentionMsLimit

    fun snapshot(): List<FamiliarCellRecord> = records.values.toList()

    fun updateLimits(maxEntries: Int?, retentionMs: Long?, nowMs: Long): Boolean {
        maxEntriesLimit = maxEntries?.coerceAtLeast(1)
        retentionMsLimit = retentionMs?.coerceAtLeast(1L)
        var changed = pruneExpired(nowMs)
        val cap = maxEntriesLimit
        if (cap != null) {
            while (records.size > cap) {
                val oldestKey = records.entries.minByOrNull { it.value.lastSeenMs }?.key ?: break
                records.remove(oldestKey)
                changed = true
            }
        }
        return changed
    }

    fun pruneExpired(nowMs: Long): Boolean {
        val ttl = retentionMsLimit ?: return false
        val cutoff = nowMs - ttl
        val before = records.size
        val iterator = records.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.lastSeenMs < cutoff) {
                iterator.remove()
            }
        }
        return records.size != before
    }

    fun observe(
        key: CellTowerKey,
        signalDbm: Int,
        nowMs: Long,
        ageSeconds: Long? = null
    ): CellBaselineAssessment {
        pruneExpired(nowMs)
        val existing = records.remove(key)
        val updated = if (existing == null) {
            FamiliarCellRecord(
                key = key,
                firstSeenMs = nowMs,
                lastSeenMs = nowMs,
                seenCount = 1,
                lastSignalDbm = signalDbm
            )
        } else {
            existing.copy(
                lastSeenMs = maxOf(existing.lastSeenMs, nowMs),
                seenCount = (existing.seenCount + 1).coerceAtMost(MAX_SEEN_COUNT),
                lastSignalDbm = signalDbm
            )
        }
        records[key] = updated
        val cap = maxEntriesLimit
        if (cap != null) {
            while (records.size > cap) {
                val oldestKey = records.entries.minByOrNull { it.value.lastSeenMs }?.key ?: break
                records.remove(oldestKey)
            }
        }

        val isStale = ageSeconds != null && ageSeconds >= STALE_AGE_SECONDS
        val familiarity = if (updated.seenCount >= 2) {
            CellFamiliarity.FAMILIAR_CELL
        } else {
            CellFamiliarity.NEW_CELL
        }
        val confidence = when {
            isStale -> ObservationConfidenceLevel.LOW
            updated.seenCount >= HIGH_CONFIDENCE_SAMPLES -> ObservationConfidenceLevel.HIGH
            updated.seenCount >= 2 -> ObservationConfidenceLevel.MEDIUM
            else -> ObservationConfidenceLevel.LOW
        }
        return CellBaselineAssessment(
            familiarity = familiarity,
            seenCount = updated.seenCount,
            totalTrackedCells = records.size,
            confidence = confidence,
            isStaleSample = isStale
        )
    }

    fun clear() {
        records.clear()
    }

    fun serialize(): String = records.values.joinToString("\n") { r ->
        "${r.key.compactId()},${r.firstSeenMs},${r.lastSeenMs},${r.seenCount},${r.lastSignalDbm}"
    }

    companion object {
        const val MAX_ENTRIES = 256
        const val DEFAULT_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
        const val HIGH_CONFIDENCE_SAMPLES = 5
        const val STALE_AGE_SECONDS = 60L
        private const val MAX_SEEN_COUNT = 1_000_000

        fun deserialize(raw: String?, maxEntries: Int? = null): List<FamiliarCellRecord> {
            if (raw.isNullOrBlank()) return emptyList()
            val result = mutableListOf<FamiliarCellRecord>()
            for (line in raw.lineSequence()) {
                val parts = line.trim().split(',')
                if (parts.size != 5) continue
                val key = CellTowerKey.parse(parts[0]) ?: continue
                val firstSeen = parts[1].toLongOrNull() ?: continue
                val lastSeen = parts[2].toLongOrNull() ?: continue
                val count = parts[3].toIntOrNull()?.coerceIn(1, MAX_SEEN_COUNT) ?: continue
                val dbm = parts[4].toIntOrNull() ?: continue
                result += FamiliarCellRecord(key, firstSeen, lastSeen, count, dbm)
                if (maxEntries != null && result.size >= maxEntries) break
            }
            return result
        }
    }
}
