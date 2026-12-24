package dev.sentinel.android

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkDiagnosticsViewModelTest {

    @Test
    fun refreshesLinkCyclesCapAndClearsBusOnLock() {
        NetworkMetadataBus.clear()
        var vpnStopped = 0
        val vm = NetworkDiagnosticsViewModel(
            inspectLink = { NetworkLinkSnapshot("Wi-Fi", listOf("9.9.9.9"), "Off", false, false) },
            onStopVpnService = { vpnStopped++ }
        )
        vm.refreshLink()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Wi-Fi", vm.uiState.value.snapshot?.activeTransport)

        NetworkMetadataBus.record(
            NetworkMetadataEntry(1_000L, NetworkTransportProtocol.DNS_UDP, 53, "test.example", "A", 64)
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, vm.uiState.value.entries.size)
        assertEquals(1, vm.uiState.value.uniqueDomainsCount)

        vm.cycleMaxEntries()
        assertEquals(2_000, vm.uiState.value.maxEntries)
        vm.cycleMaxEntries()
        assertNull(vm.uiState.value.maxEntries)

        vm.onLocked()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, vpnStopped)
        assertTrue(vm.uiState.value.entries.isEmpty())
    }
}
