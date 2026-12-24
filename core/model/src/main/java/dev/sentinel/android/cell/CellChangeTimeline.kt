package dev.sentinel.android.cell

import kotlin.math.abs

enum class CellChangeField {
    INITIAL,
    CELL_ID,
    AREA_CODE,
    OPERATOR,
    RADIO_TECH,
    CHANNEL_BAND,
    SIGNAL_STEP
}

data class CellTimelineEntry(
    val timestampMs: Long,
    val technology: String,
    val mcc: String?,
    val mnc: String?,
    val areaCode: Long?,
    val cellId: Long?,
    val channelNumber: Int?,
    val bandLabel: String?,
    val signalDbm: Int,
    val signalDeltaDb: Int?,
    val changedFields: List<CellChangeField>
) {
    fun formatSummary(isRussian: Boolean): String {
        val techBand = if (bandLabel != null) "$technology ($bandLabel)" else technology
        val idPart = "CID=${cellId ?: "?"} TAC/LAC=${areaCode ?: "?"}"
        val deltaPart = signalDeltaDb?.let { d ->
            val sign = if (d >= 0) "+" else ""
            " ($sign$d dB)"
        } ?: ""
        val sigPart = if (signalDbm == Int.MAX_VALUE) "N/A" else "$signalDbm dBm$deltaPart"
        val tags = changedFields.joinToString(", ") { field ->
            when (field) {
                CellChangeField.INITIAL -> if (isRussian) "первый снимок" else "initial"
                CellChangeField.CELL_ID -> "Cell ID"
                CellChangeField.AREA_CODE -> "TAC/LAC"
                CellChangeField.OPERATOR -> "MCC/MNC"
                CellChangeField.RADIO_TECH -> "RAT"
                CellChangeField.CHANNEL_BAND -> if (isRussian) "канал/диапазон" else "channel/band"
                CellChangeField.SIGNAL_STEP -> if (isRussian) "скачок сигнала" else "signal step"
            }
        }
        return "$techBand · $idPart · $sigPart · [$tags]"
    }
}

class CellChangeTimeline(
    maxEntries: Int? = DEFAULT_MAX_ENTRIES
) {
    private var maxEntriesLimit: Int? = maxEntries?.coerceAtLeast(1)
    private val entries = ArrayDeque<CellTimelineEntry>()

    val size: Int get() = entries.size

    fun snapshot(): List<CellTimelineEntry> = entries.toList()

    fun updateMaxEntries(maxEntries: Int?) {
        maxEntriesLimit = maxEntries?.coerceAtLeast(1)
        val cap = maxEntriesLimit ?: return
        while (entries.size > cap) {
            entries.removeFirst()
        }
    }

    fun record(
        timestampMs: Long,
        technology: String,
        mcc: String?,
        mnc: String?,
        areaCode: Long?,
        cellId: Long?,
        channelNumber: Int?,
        bandLabel: String?,
        signalDbm: Int
    ): CellTimelineEntry {
        val prev = entries.lastOrNull()
        val changes = mutableListOf<CellChangeField>()
        var signalDelta: Int? = null
        if (prev == null) {
            changes += CellChangeField.INITIAL
        } else {
            if (!prev.technology.equals(technology, ignoreCase = true)) {
                changes += CellChangeField.RADIO_TECH
            }
            if (prev.mcc != mcc || prev.mnc != mnc) {
                changes += CellChangeField.OPERATOR
            }
            if (prev.areaCode != areaCode) {
                changes += CellChangeField.AREA_CODE
            }
            if (prev.cellId != cellId) {
                changes += CellChangeField.CELL_ID
            }
            if (prev.channelNumber != channelNumber || prev.bandLabel != bandLabel) {
                changes += CellChangeField.CHANNEL_BAND
            }
            if (prev.technology.equals(technology, ignoreCase = true) &&
                prev.signalDbm != Int.MAX_VALUE &&
                signalDbm != Int.MAX_VALUE
            ) {
                val delta = signalDbm - prev.signalDbm
                signalDelta = delta
                if (abs(delta) >= SIGNAL_STEP_THRESHOLD_DB) {
                    changes += CellChangeField.SIGNAL_STEP
                }
            }
        }
        val entry = CellTimelineEntry(
            timestampMs = timestampMs,
            technology = technology,
            mcc = mcc,
            mnc = mnc,
            areaCode = areaCode,
            cellId = cellId,
            channelNumber = channelNumber,
            bandLabel = bandLabel,
            signalDbm = signalDbm,
            signalDeltaDb = signalDelta,
            changedFields = changes
        )
        entries.addLast(entry)
        val cap = maxEntriesLimit
        if (cap != null) {
            while (entries.size > cap) {
                entries.removeFirst()
            }
        }
        return entry
    }

    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 64
        const val SIGNAL_STEP_THRESHOLD_DB = 15
    }
}
