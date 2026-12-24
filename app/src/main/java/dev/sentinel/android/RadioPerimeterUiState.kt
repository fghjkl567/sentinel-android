package dev.sentinel.android

internal data class RadioPerimeterUiState(
    val snapshot: RadioPerimeterSnapshot? = null,
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false
)
