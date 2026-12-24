package dev.sentinel.android.cell

enum class CellRadioType {
    GSM,
    WCDMA,
    LTE,
    NR,
    CDMA,
    UNKNOWN;

    fun isHigherThan2G(): Boolean = this == WCDMA || this == LTE || this == NR

    fun toBeaconDbRadio(): String? = when (this) {
        GSM -> "gsm"
        WCDMA -> "wcdma"
        LTE -> "lte"
        NR -> "nr"
        CDMA -> "cdma"
        UNKNOWN -> null
    }

    fun toUnwiredLabsRadio(): String? = when (this) {
        GSM -> "gsm"
        WCDMA -> "umts"
        LTE -> "lte"
        NR -> "nr"
        CDMA -> "cdma"
        UNKNOWN -> null
    }
}

data class CellTower(
    val mcc: Int,
    val mnc: Int,
    val lac: Int,
    val cid: Long,
    val radioType: CellRadioType,
    val dbm: Int
)

enum class CellVerificationSource {
    LOCAL_ROOM_CACHE,
    BEACON_DB,
    UNWIRED_LABS
}

sealed interface CellVerificationResult {
    data class Verified(
        val tower: CellTower,
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Int?,
        val source: CellVerificationSource
    ) : CellVerificationResult

    data class UnknownSuspicious(
        val tower: CellTower,
        val reason: String
    ) : CellVerificationResult

    data class Downgrade2GAlert(
        val tower: CellTower,
        val previousRadioType: CellRadioType,
        val underlyingResult: CellVerificationResult? = null
    ) : CellVerificationResult
}
