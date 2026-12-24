package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the device capability card across configuration changes. The injected inspector
 * performs local checks off the main thread and never requests a permission.
 * Permission callbacks can arrive while that snapshot is being collected.
 */
internal class ProfileViewModel(
    private val inspect: suspend () -> DeviceCapabilityProfile
) : ViewModel() {
    private val state = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = state.asStateFlow()
    private var pendingGrants: Grants? = null

    init {
        refresh()
    }

    @MainThread
    fun refresh() {
        if (state.value.isRefreshing) return
        pendingGrants = null
        state.value = state.value.copy(isRefreshing = true, refreshFailed = false)
        viewModelScope.launch {
            try {
                val snapshot = inspect()
                state.value = ProfileUiState(profile = pendingGrants?.applyTo(snapshot) ?: snapshot)
            } catch (cancelled: CancellationException) {
                state.value = state.value.copy(isRefreshing = false)
                throw cancelled
            } catch (_: Exception) {
                state.value = state.value.copy(isRefreshing = false, refreshFailed = true)
            }
        }
    }

    /** Update the displayed grants immediately and supersede an older in-flight snapshot. */
    @MainThread
    fun onPermissionsChanged(microphone: Boolean, fineLocation: Boolean) {
        val grants = Grants(microphone, fineLocation)
        if (state.value.isRefreshing) pendingGrants = grants
        val profile = state.value.profile ?: return
        state.value = state.value.copy(profile = grants.applyTo(profile))
    }

    private data class Grants(val microphone: Boolean, val fineLocation: Boolean) {
        fun applyTo(profile: DeviceCapabilityProfile) = profile.copy(
            microphonePermission = microphone,
            fineLocationPermission = fineLocation
        )
    }
}
