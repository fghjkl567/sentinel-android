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
class RadioPerimeterViewModelTest {

    @Test
    fun initialRefreshLoadsRadioSnapshot() {
        val sample = RadioPerimeterSnapshot(
            airplaneModeOn = true,
            wifiEnabled = false,
            bluetoothEnabled = false,
            nfcEnabled = false,
            locationEnabled = false
        )
        val viewModel = RadioPerimeterViewModel { sample }
        idleMainLooper()

        assertEquals(sample, viewModel.uiState.value.snapshot)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    @Test
    fun refreshFailureKeepsLastKnownSnapshot() {
        val sample = RadioPerimeterSnapshot(
            airplaneModeOn = false,
            wifiEnabled = true,
            bluetoothEnabled = false,
            nfcEnabled = false,
            locationEnabled = false
        )
        var fail = false
        val viewModel = RadioPerimeterViewModel {
            if (fail) throw IllegalStateException("unavailable")
            sample
        }
        idleMainLooper()

        fail = true
        viewModel.refresh()
        idleMainLooper()

        assertEquals(sample, viewModel.uiState.value.snapshot)
        assertTrue(viewModel.uiState.value.refreshFailed)
        assertFalse(viewModel.uiState.value.isRefreshing)
    }

    @Test
    fun onLockedCancelsPendingRefreshAndClearsSnapshot() {
        val pending = CompletableDeferred<RadioPerimeterSnapshot>()
        val viewModel = RadioPerimeterViewModel { pending.await() }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isRefreshing)

        viewModel.onLocked()
        idleMainLooper()

        assertNull(viewModel.uiState.value.snapshot)
        assertFalse(viewModel.uiState.value.isRefreshing)

        pending.complete(
            RadioPerimeterSnapshot(
                airplaneModeOn = false,
                wifiEnabled = true,
                bluetoothEnabled = true,
                nfcEnabled = true,
                locationEnabled = true
            )
        )
        idleMainLooper()

        assertNull(viewModel.uiState.value.snapshot)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
