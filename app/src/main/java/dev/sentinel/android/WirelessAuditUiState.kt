package dev.sentinel.android

internal data class WirelessAuditUiState(
    val snapshot: PassiveWirelessSnapshot? = null,
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false
)
