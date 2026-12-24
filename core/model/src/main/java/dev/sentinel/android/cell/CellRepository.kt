package dev.sentinel.android.cell

data class CachedCellTowerRecord(
    val mcc: Int,
    val mnc: Int,
    val lac: Int,
    val cid: Long,
    val radioType: CellRadioType,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int?,
    val source: String,
    val updatedAtMs: Long
)

interface CellRepository {
    suspend fun verifyTower(
        tower: CellTower,
        previousRadioType: CellRadioType? = null,
        unwiredLabsToken: String? = null,
        allowNetwork: Boolean = true
    ): CellVerificationResult

    suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>)
}
