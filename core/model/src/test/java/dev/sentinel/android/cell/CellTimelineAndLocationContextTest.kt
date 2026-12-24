package dev.sentinel.android.cell

import dev.sentinel.android.GeoPoint
import dev.sentinel.android.LocationContextEvaluator
import dev.sentinel.android.LocationContextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CellTimelineAndLocationContextTest {

    @Test
    fun timelineTracksAllServingCellChangesAndRespectsOptionalCap() {
        val timeline = CellChangeTimeline(maxEntries = 2)
        val e1 = timeline.record(1_000L, "LTE", "262", "01", 100L, 1001L, 1300, "B3", -85)
        assertEquals(listOf(CellChangeField.INITIAL), e1.changedFields)

        val e2 = timeline.record(2_000L, "LTE", "262", "01", 101L, 1002L, 1600, "B7", -65)
        assertTrue(CellChangeField.AREA_CODE in e2.changedFields)
        assertTrue(CellChangeField.CELL_ID in e2.changedFields)
        assertTrue(CellChangeField.CHANNEL_BAND in e2.changedFields)
        assertTrue(CellChangeField.SIGNAL_STEP in e2.changedFields)
        assertEquals(20, e2.signalDeltaDb)
        assertTrue(e2.formatSummary(isRussian = true).contains("канал/диапазон"))

        val e3 = timeline.record(3_000L, "GSM", "262", "02", 200L, 2001L, 50, "GSM900", -75)
        assertTrue(CellChangeField.RADIO_TECH in e3.changedFields)
        assertTrue(CellChangeField.OPERATOR in e3.changedFields)
        assertEquals(2, timeline.size)

        // Lifting limit to null allows unbounded growth
        timeline.updateMaxEntries(null)
        repeat(5) { i ->
            timeline.record(4_000L + i * 1_000L, "LTE", "262", "01", 100L, 3000L + i, 1300, "B3", -80)
        }
        assertEquals(7, timeline.size)
        timeline.clear()
        assertEquals(0, timeline.size)
    }

    @Test
    fun locationContextEvaluatorComputesOffsetConfidenceAndDiscrepancy() {
        val berlin = GeoPoint(52.5200, 13.4050)
        val nearby = GeoPoint(52.5250, 13.4100)
        val munich = GeoPoint(48.1351, 11.5820)

        assertTrue(LocationContextEvaluator.haversineKm(berlin, nearby) < 1.0)
        assertTrue(LocationContextEvaluator.haversineKm(berlin, munich) > 500.0)

        val consistent = LocationContextEvaluator.evaluate(
            LocationContextInput(
                cellAvailable = true,
                cellAgeSeconds = 5L,
                cellTowerPoint = berlin,
                wifiEnabled = true,
                wifiVisibleNetworks = 3,
                gnssProviderEnabled = true,
                gnssLastKnownAgeSeconds = 10L,
                gnssLastKnownPoint = nearby
            )
        )
        assertEquals(3, consistent.activeSources)
        assertEquals(ObservationConfidenceLevel.HIGH, consistent.confidence)
        assertFalse(consistent.hasLargeDiscrepancy)

        val mismatch = LocationContextEvaluator.evaluate(
            LocationContextInput(
                cellAvailable = true,
                cellAgeSeconds = 5L,
                cellTowerPoint = berlin,
                gnssProviderEnabled = true,
                gnssLastKnownAgeSeconds = 10L,
                gnssLastKnownPoint = munich
            )
        )
        assertTrue(mismatch.hasLargeDiscrepancy)
        assertEquals(ObservationConfidenceLevel.LOW, mismatch.confidence)
        assertTrue(mismatch.summary(isRussian = false).contains("offset"))
    }
}
