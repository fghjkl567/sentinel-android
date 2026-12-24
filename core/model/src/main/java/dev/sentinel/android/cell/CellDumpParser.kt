package dev.sentinel.android.cell

object CellDumpParser {
    const val MAX_IMPORT_ROWS = 50_000

    data class ParseResult(
        val records: List<CachedCellTowerRecord>,
        val skippedLines: Int,
        val truncated: Boolean
    )

    fun parseOpenCellIdCsv(
        lines: Sequence<String>,
        importedAtMs: Long,
        sourceTag: String = "OPENCELLID_MLS_CSV",
        maxRows: Int? = MAX_IMPORT_ROWS
    ): ParseResult {
        require(maxRows == null || maxRows > 0)
        val records = mutableListOf<CachedCellTowerRecord>()
        var skipped = 0
        var truncated = false
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val cols = line.split(',')
            if (cols.size < 8) {
                if (!line.lowercase().startsWith("radio,")) skipped++
                continue
            }
            if (cols[0].equals("radio", ignoreCase = true)) continue
            if (maxRows != null && records.size >= maxRows) {
                truncated = true
                break
            }
            val radio = parseRadio(cols[0])
            val mcc = cols[1].trim().toIntOrNull()?.takeIf { it in 0..999 }
            val mnc = cols[2].trim().toIntOrNull()?.takeIf { it in 0..999 }
            val lac = cols[3].trim().toIntOrNull()?.takeIf { it >= 0 }
            val cid = cols[4].trim().toLongOrNull()?.takeIf { it >= 0L }
            val lon = cols[6].trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in -180.0..180.0 }
            val lat = cols[7].trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 }
            val range = cols.getOrNull(8)?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
            if (radio == null || mcc == null || mnc == null || lac == null || cid == null || lat == null || lon == null) {
                skipped++
                continue
            }
            records += CachedCellTowerRecord(
                mcc = mcc,
                mnc = mnc,
                lac = lac,
                cid = cid,
                radioType = radio,
                latitude = lat,
                longitude = lon,
                accuracyMeters = range,
                source = sourceTag,
                updatedAtMs = importedAtMs
            )
        }
        return ParseResult(records = records, skippedLines = skipped, truncated = truncated)
    }

    private fun parseRadio(value: String): CellRadioType? = when (value.trim().uppercase()) {
        "GSM" -> CellRadioType.GSM
        "UMTS", "WCDMA" -> CellRadioType.WCDMA
        "LTE" -> CellRadioType.LTE
        "NR", "5G", "NR (5G)" -> CellRadioType.NR
        "CDMA" -> CellRadioType.CDMA
        else -> null
    }
}
