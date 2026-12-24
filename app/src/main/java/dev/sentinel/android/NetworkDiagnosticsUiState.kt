package dev.sentinel.android

internal data class NetworkDiagnosticsUiState(
    val snapshot: NetworkLinkSnapshot? = null,
    val isVpnInspectorActive: Boolean = false,
    val entries: List<NetworkMetadataEntry> = emptyList(),
    val maxEntries: Int? = NetworkMetadataLog.DEFAULT_MAX_ENTRIES,
    val status: String? = null
) {
    val uniqueDomainsCount: Int
        get() = entries.mapNotNull { it.dnsQueryName }.toSet().size
}
