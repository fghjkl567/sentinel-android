package dev.sentinel.android

internal data class PrivacyUiState(
    val permissions: List<PrivacyInspector.Entry> = emptyList(),
    val journalEvents: List<EventLogger.Event> = emptyList(),
    val journalStatus: String? = null
)
