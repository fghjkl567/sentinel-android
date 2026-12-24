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

internal class RadioPerimeterViewModel(
    private val inspectPerimeter: suspend () -> RadioPerimeterSnapshot
) : ViewModel() {
    private val state = MutableStateFlow(RadioPerimeterUiState())
    val uiState: StateFlow<RadioPerimeterUiState> = state.asStateFlow()
    private var refreshJob: Job? = null

    init {
        refresh()
    }

    @MainThread
    fun refresh() {
        if (state.value.isRefreshing) return
        state.value = state.value.copy(isRefreshing = true, refreshFailed = false)
        refreshJob = viewModelScope.launch {
            try {
                val snapshot = inspectPerimeter()
                state.value = RadioPerimeterUiState(snapshot = snapshot)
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
        state.value = RadioPerimeterUiState()
    }
}
