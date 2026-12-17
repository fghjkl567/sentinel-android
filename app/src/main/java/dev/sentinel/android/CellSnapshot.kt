package dev.sentinel.android

/** A lookup belongs to one explicit local read, even when two reads return equal cells. */
internal class CellSnapshot(
    val cells: List<CellularDiagnostics.CellObservation> = emptyList(),
    val result: OpenCellIdLookup.Result? = null
) {
    val serving = cells.firstOrNull {
        it.registered && it.mcc != null && it.mnc != null && it.areaCode != null &&
            it.cellId != null && it.databaseRadio != null
    }

    fun complete(request: CellSnapshot, answer: OpenCellIdLookup.Result): CellSnapshot =
        if (this === request) CellSnapshot(cells, answer) else this
}
