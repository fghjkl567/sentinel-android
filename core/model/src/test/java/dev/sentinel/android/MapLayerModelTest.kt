package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapLayerModelTest {

    @Test
    fun providersSupportOsmGoogleYandexWithAttributionAndSafeUrls() {
        assertTrue(MapProvider.OPEN_STREET_MAP.supportsOfflineOsm)
        assertFalse(MapProvider.OPEN_STREET_MAP.requiresUserApiKey)
        assertTrue(MapProvider.GOOGLE_MAPS.requiresUserApiKey)
        assertTrue(MapProvider.YANDEX_MAPS.requiresUserApiKey)

        assertTrue(MapProvider.OPEN_STREET_MAP.externalUrl(52.52, 13.405).contains("openstreetmap.org"))
        assertTrue(MapProvider.GOOGLE_MAPS.externalUrl(52.52, 13.405).contains("maps.google.com"))
        assertTrue(MapProvider.YANDEX_MAPS.externalUrl(52.52, 13.405).contains("yandex.com/maps"))
        assertEquals(MapProvider.OPEN_STREET_MAP, MapProvider.OPEN_STREET_MAP.next().next().next())
    }

    @Test
    fun projectionAndGeoJsonCodecRoundtripCleanly() {
        val pins = listOf(
            MapPin("1", 52.5200, 13.4050, 50, MapPinKind.CURRENT_LOCATION, "Point A", 1_000L),
            MapPin("2", 52.5300, 13.4200, 200, MapPinKind.CELL_OBSERVATION, "Tower B", 2_000L)
        )
        val bounds = MapProjection.computeBounds(pins)
        assertNotNull(bounds)
        val pt = MapProjection.project(52.52, 13.405, bounds!!)
        assertTrue(pt.xFraction in 0.05f..0.95f)
        assertTrue(pt.yFraction in 0.05f..0.95f)

        val geoJson = MapGeoJsonCodec.exportGeoJson(pins)
        assertTrue(geoJson.contains("FeatureCollection"))
        val imported = MapGeoJsonCodec.importGeoJsonPoints(geoJson, importedAtMs = 5_000L, maxPoints = null)
        assertEquals(2, imported.size)
        assertEquals(52.52, imported[0].latitude, 0.001)
        assertEquals("Point A", imported[0].label)
    }

    @Test
    fun filterStateSeparatesSafeTowersDangerousTowersAndAnnotations() {
        val safeTower = MapPin("s1", 52.52, 13.40, 100, MapPinKind.CELL_OBSERVATION, "LTE OK", 1L, towerRisk = MapTowerRisk.SAFE_VERIFIED)
        val dangerTower = MapPin("d1", 52.53, 13.41, 200, MapPinKind.CELL_OBSERVATION, "2G Alert", 2L, towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS)
        val note = MapPin("n1", 52.54, 13.42, null, MapPinKind.USER_ANNOTATION, "Note", 3L)

        val onlyDangerous = MapFilterState(showSafeTowers = false, showDangerousTowers = true, showUserAnnotations = false)
        assertFalse(onlyDangerous.matches(safeTower))
        assertTrue(onlyDangerous.matches(dangerTower))
        assertFalse(onlyDangerous.matches(note))

        val onlySafe = MapFilterState(showSafeTowers = true, showDangerousTowers = false, showUserAnnotations = false)
        assertTrue(onlySafe.matches(safeTower))
        assertFalse(onlySafe.matches(dangerTower))
        assertFalse(onlySafe.matches(note))
    }

    @Test
    fun cellNeighborRadarProjectsPciOnlyNeighborsAroundAnchorDeterministically() {
        val pins = CellNeighborRadar.buildEstimatedPins(
            anchorLat = 55.7558,
            anchorLon = 37.6173,
            neighbors = listOf(
                CellNeighborRadar.NeighborSignalSample("LTE", physicalCellId = 101, channelNumber = 1300, signalDbm = -70),
                CellNeighborRadar.NeighborSignalSample("LTE", physicalCellId = 202, channelNumber = 1300, signalDbm = -112),
                CellNeighborRadar.NeighborSignalSample("GSM", physicalCellId = 44, channelNumber = 12, signalDbm = -85),
                CellNeighborRadar.NeighborSignalSample("GSM", physicalCellId = 45, channelNumber = 15, signalDbm = -50)
            ),
            timestampMs = 5_000L,
            isRussian = true
        )
        assertEquals(4, pins.size)
        assertTrue(pins.all { it.isEstimatedNeighbor })
        assertTrue(pins.all { it.kind == MapPinKind.CELL_OBSERVATION })
        // Stronger signal (-70 dBm) should be projected closer than weaker signal (-112 dBm)
        assertTrue(pins[0].accuracyMeters!! < pins[1].accuracyMeters!!)
        assertEquals(MapTowerRisk.SAFE_VERIFIED, pins[0].towerRisk)
        assertEquals(MapTowerRisk.SAFE_VERIFIED, pins[2].towerRisk) // passive normal GSM neighbor
        assertEquals(MapTowerRisk.SUSPICIOUS_DANGEROUS, pins[3].towerRisk) // anomalously strong 2G neighbor
        assertTrue(pins[0].label.contains("PCI=101"))

        // Invalid (0, 0) anchor returns empty
        assertTrue(
            CellNeighborRadar.buildEstimatedPins(
                anchorLat = 0.0,
                anchorLon = 0.0,
                neighbors = listOf(CellNeighborRadar.NeighborSignalSample("LTE", 1, 100, -80)),
                timestampMs = 5_000L,
                isRussian = false
            ).isEmpty()
        )
    }

    @Test
    fun haversineMetersMeasuresRealisticDistancesAndGuardsNaN() {
        assertEquals(0.0, CellTriangulationEngine.haversineMeters(55.75, 37.61, 55.75, 37.61), 0.1)
        val oneHundredthDeg = CellTriangulationEngine.haversineMeters(55.75, 37.61, 55.76, 37.61)
        assertTrue(oneHundredthDeg in 1_050.0..1_180.0)
        assertTrue(CellTriangulationEngine.haversineMeters(Double.NaN, 37.61, 55.76, 37.61).isInfinite())
    }
}
