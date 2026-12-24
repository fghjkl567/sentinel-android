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
class WirelessAuditViewModelTest {

    @Test
    fun refreshLoadsPassiveSnapshotAndOnLockedClearsIt() {
        val sample = PassiveWirelessSnapshot(
            wifiNetworks = listOf(WifiApObservation("Guest", "00:11:22:33:44:55", "[ESS]", 2412, -62))
        )
        val viewModel = WirelessAuditViewModel { sample }
        assertNull(viewModel.uiState.value.snapshot)

        viewModel.refresh()
        idleMainLooper()
        assertEquals(sample, viewModel.uiState.value.snapshot)

        viewModel.onLocked()
        assertNull(viewModel.uiState.value.snapshot)
    }

    @Test
    fun onLockedCancelsPendingRefresh() {
        val pending = CompletableDeferred<PassiveWirelessSnapshot>()
        val viewModel = WirelessAuditViewModel { pending.await() }
        viewModel.refresh()
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isRefreshing)

        viewModel.onLocked()
        pending.complete(PassiveWirelessSnapshot())
        idleMainLooper()

        assertFalse(viewModel.uiState.value.isRefreshing)
        assertNull(viewModel.uiState.value.snapshot)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
