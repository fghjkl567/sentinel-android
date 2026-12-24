package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class NetworkDiagnosticsViewModel(
    private val inspectLink: suspend () -> NetworkLinkSnapshot,
    private val onStopVpnService: () -> Unit = {}
) : ViewModel() {
    private val state = MutableStateFlow(
        NetworkDiagnosticsUiState(
            isVpnInspectorActive = NetworkMetadataBus.vpnActive.value,
            entries = NetworkMetadataBus.entries.value
        )
    )
    val uiState: StateFlow<NetworkDiagnosticsUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            NetworkMetadataBus.entries.collect { list ->
                state.value = state.value.copy(entries = list)
            }
        }
        viewModelScope.launch {
            NetworkMetadataBus.vpnActive.collect { active ->
                state.value = state.value.copy(isVpnInspectorActive = active)
            }
        }
    }

    @MainThread
    fun refreshLink() {
        viewModelScope.launch {
            val snap = runCatching { inspectLink() }.getOrNull()
            state.value = state.value.copy(snapshot = snap)
        }
    }

    @MainThread
    fun cycleMaxEntries() {
        val options = NetworkMetadataLog.CAP_OPTIONS
        val idx = options.indexOf(state.value.maxEntries)
        val next = if (idx < 0) options.first() else options[(idx + 1) % options.size]
        NetworkMetadataBus.updateMaxEntries(next)
        state.value = state.value.copy(maxEntries = next)
    }

    @MainThread
    fun clearMetadataLog(isRussian: Boolean) {
        NetworkMetadataBus.clear()
        state.value = state.value.copy(
            status = UiText.get(isRussian, "Журнал сетевых метаданных очищен.", "Network metadata log cleared.")
        )
    }

    @MainThread
    fun onExportStatus(status: String) {
        state.value = state.value.copy(status = status)
    }

    @MainThread
    fun onLocked() {
        onStopVpnService()
        NetworkMetadataBus.clear()
        state.value = NetworkDiagnosticsUiState(maxEntries = state.value.maxEntries)
    }

    override fun onCleared() {
        onStopVpnService()
        super.onCleared()
    }
}
