package dev.sentinel.android

import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceHygieneViewModelTest {

    @Test
    fun initialRefreshLoadsSnapshot() {
        val sample = DeviceHygieneSnapshot(
            deviceSecure = true,
            adbEnabled = false,
            developerOptionsEnabled = false,
            securityPatch = "2026-12-01",
            activeRecordingCount = 0
        )
        val viewModel = DeviceHygieneViewModel { sample }
        idleMainLooper()

        assertEquals(sample, viewModel.uiState.value.snapshot)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    @Test
    fun refreshFailurePreservesPreviousSnapshot() {
        val sample = DeviceHygieneSnapshot(
            deviceSecure = true,
            adbEnabled = false,
            developerOptionsEnabled = false,
            securityPatch = "2026-12-01",
            activeRecordingCount = 0
        )
        var shouldFail = false
        val viewModel = DeviceHygieneViewModel {
            if (shouldFail) throw IllegalStateException("failure")
            sample
        }
        idleMainLooper()
        assertEquals(sample, viewModel.uiState.value.snapshot)

        shouldFail = true
        viewModel.refresh()
        idleMainLooper()

        assertEquals(sample, viewModel.uiState.value.snapshot)
        assertTrue(viewModel.uiState.value.refreshFailed)
        assertFalse(viewModel.uiState.value.isRefreshing)
    }

    @Test
    fun onLockedCancelsInFlightRefreshAndClearsSnapshot() {
        val pending = CompletableDeferred<DeviceHygieneSnapshot>()
        val viewModel = DeviceHygieneViewModel { pending.await() }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isRefreshing)

        viewModel.onLocked()
        idleMainLooper()

        assertNull(viewModel.uiState.value.snapshot)
        assertFalse(viewModel.uiState.value.isRefreshing)

        pending.complete(
            DeviceHygieneSnapshot(
                deviceSecure = true,
                adbEnabled = true,
                developerOptionsEnabled = true,
                securityPatch = "2026-12-01",
                activeRecordingCount = 1
            )
        )
        idleMainLooper()

        assertNull(viewModel.uiState.value.snapshot)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
