package dev.sentinel.android

import java.util.Locale

data class JournalEventGeoPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int? = null,
    val source: String = "LOCAL"
) {
    fun formatCoordinates(): String =
        String.format(Locale.US, "%.5f, %.5f", latitude, longitude)

    fun sourceLabel(isRussian: Boolean): String = when (source.uppercase(Locale.US)) {
        "GPS" -> if (isRussian) "GPS / GNSS" else "GPS / GNSS"
        "TRIANGULATION" -> if (isRussian) "Триангуляция БС (офлайн)" else "Cell triangulation (offline)"
        "CELL_DB", "ROOM" -> if (isRussian) "Локальная база БС (Room)" else "Local cell DB (Room)"
        "OS_NETWORK" -> if (isRussian) "Сетевой провайдер ОС" else "OS network provider"
        else -> if (isRussian) "Локальная привязка" else "Local fix"
    }
}

data class JournalEventCellRef(
    val radioType: String,
    val mcc: String,
    val mnc: String,
    val areaCode: Long,
    val cellId: Long
) {
    fun shortLabel(): String = "$radioType $mcc/$mnc LAC=$areaCode CID=$cellId"
}

data class JournalEventAcousticMetrics(
    val frequencyHz: Double? = null,
    val levelDbfs: Double? = null
)

data class ParsedJournalEvent(
    val cleanMessage: String,
    val geoPoint: JournalEventGeoPoint? = null,
    val cellRef: JournalEventCellRef? = null,
    val acoustic: JournalEventAcousticMetrics? = null
) {
    val hasLocation: Boolean get() = geoPoint != null
    val hasCellContext: Boolean get() = cellRef != null
}

/**
 * Backward-compatible codec & parser for structured local spatial/cellular/acoustic context
 * embedded inside encrypted EventLogger messages without altering the binary SEVT vault schema.
 */
object JournalEventContextCodec {
    private const val PREFIX = " [ctx:"
    private const val SUFFIX = "]"
    private val CTX_REGEX = Regex("""\s*\[ctx:([^\]\r\n]+)\]\s*$""")
    private val FREQ_KHZ_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(?:кГц|kHz)""", RegexOption.IGNORE_CASE)
    private val FREQ_HZ_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(?:Гц|Hz)""", RegexOption.IGNORE_CASE)
    private val DBFS_REGEX = Regex("""(-\d+(?:[.,]\d+)?)\s*dBFS""", RegexOption.IGNORE_CASE)
    private val LEGACY_CELL_REGEX = Regex("""(GSM|UMTS|LTE|NR|5G|WCDMA)\s+(\d{3})/(\d{2,3})\s+(?:LAC|TAC)=(\d+)\s+CID=(\d+)""", RegexOption.IGNORE_CASE)

    fun attach(
        message: String,
        geoPoint: JournalEventGeoPoint? = null,
        cellRef: JournalEventCellRef? = null,
        maxTotalChars: Int = 490
    ): String {
        val base = stripContext(message).trim()
        if (geoPoint == null && cellRef == null) return base.take(maxTotalChars)

        val parts = ArrayList<String>(5)
        if (geoPoint != null && geoPoint.latitude in -90.0..90.0 && geoPoint.longitude in -180.0..180.0) {
            parts += String.format(Locale.US, "lat=%.5f", geoPoint.latitude)
            parts += String.format(Locale.US, "lon=%.5f", geoPoint.longitude)
            geoPoint.accuracyMeters?.takeIf { it > 0 }?.let { parts += "acc=$it" }
            val cleanSrc = geoPoint.source.replace(Regex("[^A-Za-z0-9_-]"), "").take(16)
            if (cleanSrc.isNotEmpty()) parts += "src=$cleanSrc"
        }
        if (cellRef != null) {
            val radio = cellRef.radioType.replace(Regex("[^A-Za-z0-9]"), "").take(8).ifEmpty { "CELL" }
            val mcc = cellRef.mcc.filter { it.isDigit() }.take(3)
            val mnc = cellRef.mnc.filter { it.isDigit() }.take(3)
            if (mcc.isNotEmpty() && mnc.isNotEmpty() && cellRef.areaCode >= 0L && cellRef.cellId >= 0L) {
                parts += "cell=$radio:$mcc/$mnc/${cellRef.areaCode}/${cellRef.cellId}"
            }
        }
        if (parts.isEmpty()) return base.take(maxTotalChars)

        val tag = PREFIX + parts.joinToString(";") + SUFFIX
        val budgetForBase = (maxTotalChars - tag.length).coerceAtLeast(32)
        val trimmedBase = if (base.length > budgetForBase) base.take(budgetForBase - 1) + "…" else base
        return trimmedBase + tag
    }

    fun stripContext(rawMessage: String): String =
        CTX_REGEX.replace(rawMessage, "").trim()

    fun parse(rawMessage: String): ParsedJournalEvent {
        val match = CTX_REGEX.find(rawMessage)
        val clean = if (match != null) rawMessage.substring(0, match.range.first).trim() else rawMessage.trim()
        var lat: Double? = null
        var lon: Double? = null
        var acc: Int? = null
        var src = "LOCAL"
        var cellRef: JournalEventCellRef? = null

        if (match != null) {
            val fields = match.groupValues[1].split(';')
            for (field in fields) {
                val eq = field.indexOf('=')
                if (eq <= 0) continue
                val key = field.substring(0, eq).trim()
                val value = field.substring(eq + 1).trim()
                when (key) {
                    "lat" -> lat = value.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                    "lon" -> lon = value.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                    "acc" -> acc = value.toIntOrNull()?.takeIf { it > 0 }
                    "src" -> if (value.isNotEmpty()) src = value
                    "cell" -> cellRef = parseCellToken(value)
                }
            }
        }

        if (cellRef == null) {
            val legacyCell = LEGACY_CELL_REGEX.find(clean)
            if (legacyCell != null) {
                val area = legacyCell.groupValues[4].toLongOrNull()
                val cid = legacyCell.groupValues[5].toLongOrNull()
                if (area != null && cid != null) {
                    cellRef = JournalEventCellRef(
                        radioType = legacyCell.groupValues[1].uppercase(Locale.US),
                        mcc = legacyCell.groupValues[2],
                        mnc = legacyCell.groupValues[3],
                        areaCode = area,
                        cellId = cid
                    )
                }
            }
        }

        val freqHz = FREQ_KHZ_REGEX.find(clean)?.groupValues?.getOrNull(1)
            ?.replace(',', '.')?.toDoubleOrNull()?.times(1000.0)
            ?: FREQ_HZ_REGEX.find(clean)?.groupValues?.getOrNull(1)
                ?.replace(',', '.')?.toDoubleOrNull()
        val levelDbfs = DBFS_REGEX.find(clean)?.groupValues?.getOrNull(1)
            ?.replace(',', '.')?.toDoubleOrNull()
        val acoustic = if (freqHz != null || levelDbfs != null) {
            JournalEventAcousticMetrics(frequencyHz = freqHz, levelDbfs = levelDbfs)
        } else null

        val geo = if (lat != null && lon != null) {
            JournalEventGeoPoint(latitude = lat, longitude = lon, accuracyMeters = acc, source = src)
        } else null

        return ParsedJournalEvent(
            cleanMessage = clean,
            geoPoint = geo,
            cellRef = cellRef,
            acoustic = acoustic
        )
    }

    private fun parseCellToken(token: String): JournalEventCellRef? {
        val colon = token.indexOf(':')
        if (colon <= 0) return null
        val radio = token.substring(0, colon)
        val nums = token.substring(colon + 1).split('/')
        if (nums.size != 4) return null
        val area = nums[2].toLongOrNull() ?: return null
        val cid = nums[3].toLongOrNull() ?: return null
        return JournalEventCellRef(
            radioType = radio,
            mcc = nums[0],
            mnc = nums[1],
            areaCode = area,
            cellId = cid
        )
    }
}
