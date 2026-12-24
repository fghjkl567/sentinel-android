package dev.sentinel.android.cell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CellBaselineTrackerTest {

    @Test
    fun classifiesNewThenFamiliarAndEscalatesConfidenceAcrossFreshObservations() {
        val tracker = CellBaselineTracker()
        val key = CellTowerKey("LTE", "262", "01", 100L, 12345L)

        val first = tracker.observe(key, signalDbm = -85, nowMs = 1_000L, ageSeconds = 4L)
        assertEquals(CellFamiliarity.NEW_CELL, first.familiarity)
        assertEquals(1, first.seenCount)
        assertEquals(ObservationConfidenceLevel.LOW, first.confidence)
        assertFalse(first.isStaleSample)

        val second = tracker.observe(key, signalDbm = -84, nowMs = 2_000L, ageSeconds = 5L)
        assertEquals(CellFamiliarity.FAMILIAR_CELL, second.familiarity)
        assertEquals(2, second.seenCount)
        assertEquals(ObservationConfidenceLevel.MEDIUM, second.confidence)

        lateinit var fifth: CellBaselineAssessment
        repeat(3) { i ->
            fifth = tracker.observe(key, signalDbm = -82, nowMs = 3_000L + i * 1_000L, ageSeconds = 2L)
        }
        assertEquals(CellFamiliarity.FAMILIAR_CELL, fifth.familiarity)
        assertEquals(5, fifth.seenCount)
        assertEquals(ObservationConfidenceLevel.HIGH, fifth.confidence)
        assertTrue(fifth.summary(isRussian = true).contains("Знакомая сота"))
        assertTrue(fifth.summary(isRussian = false).contains("confidence: high"))

        val stale = tracker.observe(key, signalDbm = -82, nowMs = 10_000L, ageSeconds = 95L)
        assertEquals(ObservationConfidenceLevel.LOW, stale.confidence)
        assertTrue(stale.isStaleSample)
    }

    @Test
    fun enforcesBoundedCapacityRetentionTtlAndSerializationRoundtrip() {
        val tracker = CellBaselineTracker(maxEntries = 3, retentionMs = 10_000L)
        val k1 = CellTowerKey("LTE", "310", "410", 1L, 1L)
        val k2 = CellTowerKey("LTE", "310", "410", 1L, 2L)
        val k3 = CellTowerKey("LTE", "310", "410", 1L, 3L)
        val k4 = CellTowerKey("LTE", "310", "410", 1L, 4L)

        tracker.observe(k1, -80, nowMs = 1_000L)
        tracker.observe(k2, -82, nowMs = 2_000L)
        tracker.observe(k3, -84, nowMs = 3_000L)
        tracker.observe(k4, -86, nowMs = 4_000L)

        assertEquals(3, tracker.size)
        assertFalse(tracker.snapshot().any { it.key == k1 })

        val serialized = tracker.serialize()
        val restored = CellBaselineTracker(CellBaselineTracker.deserialize(serialized), maxEntries = 3, retentionMs = 10_000L)
        assertEquals(3, restored.size)
        assertEquals(tracker.snapshot(), restored.snapshot())

        // After retention window passes, old records are pruned on next observation
        val afterExpiry = restored.observe(k1, -79, nowMs = 20_000L)
        assertEquals(1, afterExpiry.totalTrackedCells)
        assertEquals(CellFamiliarity.NEW_CELL, afterExpiry.familiarity)

        restored.clear()
        assertEquals(0, restored.size)
    }

    @Test
    fun optionalNullLimitsDisableEntryCapAndRetentionExpiration() {
        val tracker = CellBaselineTracker(maxEntries = null, retentionMs = null)
        repeat(300) { i ->
            tracker.observe(CellTowerKey("LTE", "262", "01", 1L, i.toLong()), -80, nowMs = 1_000L + i)
        }
        assertEquals(300, tracker.size)
        // Far in the future (10 years later) nothing expires when retentionMs == null
        assertFalse(tracker.pruneExpired(nowMs = 1_000L + 10L * 365 * 24 * 60 * 60 * 1000))
        assertEquals(300, tracker.size)

        // Tightening limits dynamically prunes down to new cap
        assertTrue(tracker.updateLimits(maxEntries = 10, retentionMs = null, nowMs = 10_000L))
        assertEquals(10, tracker.size)
    }
}
