package dev.sentinel.android

/** Last successful local device inspection, retained while refreshing or after a failed retry. */
internal data class ProfileUiState(
    val profile: DeviceCapabilityProfile? = null,
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false
)
