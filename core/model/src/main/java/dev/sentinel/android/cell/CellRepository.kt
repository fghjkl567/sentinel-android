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

    suspend fun verifyTowerWithProviders(
        tower: CellTower,
        previousRadioType: CellRadioType? = null,
        unwiredLabsToken: String? = null,
        allowNetwork: Boolean = true,
        useLocalCache: Boolean = true,
        useBeaconDb: Boolean = true,
        useUnwiredLabs: Boolean = true
    ): CellVerificationResult = verifyTower(
        tower = tower,
        previousRadioType = previousRadioType,
        unwiredLabsToken = if (useUnwiredLabs) unwiredLabsToken else null,
        allowNetwork = allowNetwork && (useBeaconDb || useUnwiredLabs)
    )

    suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>)
}
