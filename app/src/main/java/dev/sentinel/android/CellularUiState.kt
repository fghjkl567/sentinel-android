package dev.sentinel.android

import dev.sentinel.android.cell.BlacklistedCellEntry
import dev.sentinel.android.cell.CellAutoVerifyConfig
import dev.sentinel.android.cell.CellBaselineAssessment
import dev.sentinel.android.cell.CellBlacklistRulesConfig
import dev.sentinel.android.cell.CellTimelineEntry
import dev.sentinel.android.cell.CellTowerCheckStatus
import dev.sentinel.android.cell.CellTowerKey
import dev.sentinel.android.cell.CellVerificationResult

internal data class CellularUiState(
    val permissionGranted: Boolean = false,
    val cellStatus: String? = null,
    val snapshot: CellSnapshot = CellSnapshot(),
    val isReadingCells: Boolean = false,
    val findings: List<CellularRiskAnalyzer.Finding> = emptyList(),
    val cipherAssessment: CellularCipherAssessment.Assessment = CellularCipherAssessment.unknown(),
    val activeRegion: CountryRadioProfile? = null,
    val baselineAssessment: CellBaselineAssessment? = null,
    val trackedBaselineCount: Int = 0,
    val timeline: List<CellTimelineEntry> = emptyList(),
    val openCellIdKey: String = "",
    val openCellIdStatus: String? = null,
    val isLookingUpOpenCellId: Boolean = false,
    val hybridResult: CellVerificationResult? = null,
    val hybridStatus: String? = null,
    val isVerifyingHybrid: Boolean = false,
    val unwiredLabsToken: String = "",
    val cachedTowerCount: Int = 0,
    val importStatus: String? = null,
    val isImportingDump: Boolean = false,
    val autoVerifyConfig: CellAutoVerifyConfig = CellAutoVerifyConfig.Defaults,
    val blacklistRules: CellBlacklistRulesConfig = CellBlacklistRulesConfig.Defaults,
    val cellCheckStatuses: Map<CellTowerKey, CellTowerCheckStatus> = emptyMap(),
    val isBatchVerifyingCells: Boolean = false,
    val batchVerifySummary: String? = null,
    val blacklistedCells: List<BlacklistedCellEntry> = emptyList(),
    val trustedCells: Set<CellTowerKey> = emptySet(),
    val isLoadingNearbyAreaTowers: Boolean = false,
    val nearbyAreaStatus: String? = null
)
