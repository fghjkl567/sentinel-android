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

    @Test
    fun singleFixExceptionAndEmptyOrFailingRoomLoadRecoverGracefully() {
        val failingVm = MapLayerViewModel(
            fetchSingleFix = { throw IllegalStateException("Location provider crashed") },
            loadRoomTowers = { throw RuntimeException("Room DB corrupted") }
        )
        failingVm.requestSingleLocationFix(unlocked = true, isRussian = false) { _, _ -> }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, failingVm.uiState.value.isRequestingFix)
        assertNull(failingVm.uiState.value.currentLocationPin)
        assertTrue(failingVm.uiState.value.status?.contains("Could not read location") == true)

        val statusBeforeSilent = failingVm.uiState.value.status
        failingVm.loadCachedTowersFromRoom(unlocked = true, isRussian = false, silent = true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(statusBeforeSilent, failingVm.uiState.value.status)

        failingVm.loadCachedTowersFromRoom(unlocked = true, isRussian = false, silent = false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(failingVm.uiState.value.status?.contains("No cached tower coordinates") == true)
    }

    @Test
    fun malformedAndEmptyGeoJsonPreservesExistingPins() {
        val vm = MapLayerViewModel(fetchSingleFix = { null })
        vm.attachCellObservationPin(
            latitude = 55.75,
            longitude = 37.62,
            accuracyMeters = 250,
            label = "Fake BS #1",
            risk = MapTowerRisk.SUSPICIOUS_DANGEROUS,
            pinId = "bl_1"
        )
        vm.importGeoJson("", isRussian = false)
        vm.importGeoJson("{not valid json", isRussian = false)
        vm.importGeoJson("""{"type":"FeatureCollection","features":[]}""", isRussian = false)

        assertEquals(1, vm.uiState.value.pins.size)
        assertEquals("bl_1", vm.uiState.value.pins.single().id)
        assertTrue(vm.uiState.value.status?.contains("No valid GeoJSON") == true)
    }

    @Test
    fun attachCellObservationPinUpgradesRiskAndRetainsAllDistinctFakeTowers() {
        val vm = MapLayerViewModel(fetchSingleFix = { null })
        vm.attachCellObservationPin(55.75, 37.62, 300, "BS 1", MapTowerRisk.SAFE_VERIFIED, pinId = "room_1")
        vm.attachCellObservationPin(55.75, 37.62, 200, "BS 1 [ЧС]", MapTowerRisk.SUSPICIOUS_DANGEROUS, pinId = "room_1")
        vm.attachCellObservationPin(55.75, 37.62, 200, "BS 2 [ЧС]", MapTowerRisk.SUSPICIOUS_DANGEROUS, pinId = "bl_2")
        vm.attachCellObservationPin(55.76, 37.63, 250, "BS 3 [ЧС]", MapTowerRisk.SUSPICIOUS_DANGEROUS, pinId = "bl_3")

        assertEquals(3, vm.uiState.value.pins.size)
        assertEquals(3, vm.uiState.value.dangerousTowerCount)
        assertEquals(0, vm.uiState.value.safeTowerCount)
    }

    @Test
    fun replaceEstimatedNeighborPinsPreservesRealRoomPinsAndTracksSeparateCount() {
        val vm = MapLayerViewModel(fetchSingleFix = { null })
        vm.attachCellObservationPin(
            latitude = 55.7558,
            longitude = 37.6173,
            accuracyMeters = 400,
            label = "LTE 250/1 CID=100",
            risk = MapTowerRisk.SAFE_VERIFIED,
            pinId = "room_250_1_10_100"
        )
        val estimated = CellNeighborRadar.buildEstimatedPins(
            anchorLat = 55.7558,
            anchorLon = 37.6173,
            neighbors = listOf(
                CellNeighborRadar.NeighborSignalSample("LTE", 10, 1300, -80),
                CellNeighborRadar.NeighborSignalSample("LTE", 20, 1300, -95)
            ),
            timestampMs = 1_000L,
            isRussian = true
        )
        vm.replaceEstimatedNeighborPins(estimated)
        assertEquals(1, vm.uiState.value.safeTowerCount)
        assertEquals(2, vm.uiState.value.estimatedNeighborCount)
        assertEquals(3, vm.uiState.value.pins.size)

        // Replacing with empty clears ONLY estimated PCI pins, keeping the real Room pin
        vm.replaceEstimatedNeighborPins(emptyList())
        assertEquals(1, vm.uiState.value.safeTowerCount)
        assertEquals(0, vm.uiState.value.estimatedNeighborCount)
        assertEquals("room_250_1_10_100", vm.uiState.value.pins.single().id)
    }
}
