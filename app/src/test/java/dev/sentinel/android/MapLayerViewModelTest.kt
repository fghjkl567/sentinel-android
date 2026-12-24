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
class MapLayerViewModelTest {

    @Test
    fun explicitSingleFixAnnotationsProviderSwitchAndLockCleanupWork() {
        val sampleFix = MapPin("fix", 48.8566, 2.3522, 18, MapPinKind.CURRENT_LOCATION, "Fix", 1_000L)
        val events = mutableListOf<Pair<String, String>>()
        val vm = MapLayerViewModel(fetchSingleFix = { sampleFix }, clockMs = { 2_000L })

        vm.cycleProvider()
        assertEquals(MapProvider.GOOGLE_MAPS, vm.uiState.value.provider)
        vm.onUserProviderApiKeyChanged("session-only-key")
        assertEquals("session-only-key", vm.uiState.value.userProviderApiKey)

        vm.requestSingleLocationFix(unlocked = true, isRussian = false) { c, m -> events += c to m }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(sampleFix, vm.uiState.value.currentLocationPin)
        assertEquals(1, events.size)

        vm.addAnnotationAtCurrentFix("Checkpoint", isRussian = false)
        assertEquals(1, vm.uiState.value.pins.size)

        vm.onLocked()
        assertNull(vm.uiState.value.currentLocationPin)
        assertEquals("", vm.uiState.value.userProviderApiKey)

        vm.clearPins(isRussian = false)
        assertTrue(vm.uiState.value.allPins.isEmpty())
    }

    @Test
    fun towerRiskFiltersToggleSafeAndDangerousTowersAndLoadFromRoom() {
        val roomPins = listOf(
            MapPin("r1", 52.52, 13.40, 150, MapPinKind.CELL_OBSERVATION, "LTE Room", 1L, towerRisk = MapTowerRisk.SAFE_VERIFIED),
            MapPin("r2", 52.53, 13.41, 300, MapPinKind.CELL_OBSERVATION, "GSM 2G", 2L, towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS)
        )
        val vm = MapLayerViewModel(fetchSingleFix = { null }, loadRoomTowers = { roomPins })
        vm.loadCachedTowersFromRoom(unlocked = true, isRussian = false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, vm.uiState.value.safeTowerCount)
        assertEquals(1, vm.uiState.value.dangerousTowerCount)
        assertEquals(2, vm.uiState.value.visiblePins.size)

        vm.setShowSafeTowers(false)
        assertEquals(1, vm.uiState.value.visiblePins.size)
        assertEquals("r2", vm.uiState.value.visiblePins.first().id)

        vm.setShowDangerousTowers(false)
        assertTrue(vm.uiState.value.visiblePins.isEmpty())

        vm.setShowSafeTowers(true)
        assertEquals(1, vm.uiState.value.visiblePins.size)
        assertEquals("r1", vm.uiState.value.visiblePins.first().id)
    }
}
