package dev.sentinel.android

internal data class DeviceHygieneUiState(
    val snapshot: DeviceHygieneSnapshot? = null,
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false
)
