package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class WirelessAuditViewModel(
    private val inspectWireless: suspend () -> PassiveWirelessSnapshot
) : ViewModel() {
    private val state = MutableStateFlow(WirelessAuditUiState())
    val uiState: StateFlow<WirelessAuditUiState> = state.asStateFlow()
    private var refreshJob: Job? = null

    @MainThread
    fun refresh() {
        if (state.value.isRefreshing) return
        state.value = state.value.copy(isRefreshing = true, refreshFailed = false)
        refreshJob = viewModelScope.launch {
            try {
                val snapshot = inspectWireless()
                state.value = WirelessAuditUiState(snapshot = snapshot)
            } catch (cancelled: CancellationException) {
                state.value = state.value.copy(isRefreshing = false)
                throw cancelled
            } catch (_: Exception) {
                state.value = state.value.copy(isRefreshing = false, refreshFailed = true)
            }
        }
    }

    @MainThread
    fun onLocked() {
        refreshJob?.cancel()
        refreshJob = null
        state.value = WirelessAuditUiState()
    }
}
