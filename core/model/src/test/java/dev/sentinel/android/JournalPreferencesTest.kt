package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalPreferencesTest {

    @Test
    fun hidesNoisyCategoriesAndSerializesCleanly() {
        val initial = JournalPreferencesConfig(
            selectedCategory = JournalCategoryFilter.SPECTRUM,
            retentionWindow = JournalRetentionWindow.LAST_24H,
            maxVisibleEntries = 120
        )
        val hiddenSpectrum = initial.toggleCategoryHidden(JournalCategoryFilter.SPECTRUM, hide = true)
            .toggleCategoryHidden(JournalCategoryFilter.EXPORT, hide = true)

        // Hiding currently selected category resets selection safely to ALL
        assertEquals(JournalCategoryFilter.ALL, hiddenSpectrum.safeSelectedCategory)
        assertFalse(hiddenSpectrum.isCategoryVisible("SPECTRUM"))
        assertFalse(hiddenSpectrum.isCategoryVisible("EXPORT"))
        assertTrue(hiddenSpectrum.isCategoryVisible("BEACON"))
        assertTrue(hiddenSpectrum.isCategoryVisible("USB"))

        val now = 10_000_000L
        assertFalse(hiddenSpectrum.matchesEvent("SPECTRUM", now - 1_000L, now))
        assertTrue(hiddenSpectrum.matchesEvent("BEACON", now - 1_000L, now))
        assertTrue(hiddenSpectrum.matchesEvent("USB", now - 1_000L, now))
        // Outside 24h window -> excluded
        assertFalse(hiddenSpectrum.matchesEvent("BEACON", now - 48L * 3_600_000L, now))

        val serialized = hiddenSpectrum.serializeHiddenCategories()
        val restored = JournalPreferencesConfig.deserializeHiddenCategories(serialized)
        assertEquals(setOf(JournalCategoryFilter.SPECTRUM, JournalCategoryFilter.EXPORT), restored)
    }

    @Test
    fun clampsVisibleEntryLimitAndSupportsSecurityFilter() {
        val low = JournalPreferencesConfig(maxVisibleEntries = 5)
        val high = JournalPreferencesConfig(maxVisibleEntries = 9999)
        assertEquals(JournalPreferencesConfig.MIN_MAX_VISIBLE, low.safeMaxVisibleEntries)
        assertEquals(JournalPreferencesConfig.MAX_MAX_VISIBLE, high.safeMaxVisibleEntries)

        assertEquals(JournalCategoryFilter.SECURITY, JournalCategoryFilter.fromCategory("USB"))
        assertEquals(JournalCategoryFilter.SECURITY, JournalCategoryFilter.fromCategory("TAMPER"))
        assertEquals(JournalCategoryFilter.SECURITY, JournalCategoryFilter.fromCategory("PROFILE"))
    }

    @Test
    fun mapInitialFocusModeSelectsLastTowerLastBlacklistedOrGeneralBounds() {
        val safeOld = MapPin(
            id = "bs_1",
            latitude = 55.70,
            longitude = 37.50,
            accuracyMeters = 300,
            kind = MapPinKind.CELL_OBSERVATION,
            label = "LTE #1",
            timestampMs = 1_000L,
            towerRisk = MapTowerRisk.SAFE_VERIFIED
        )
        val alertMid = MapPin(
            id = "bs_alert",
            latitude = 55.80,
            longitude = 37.60,
            accuracyMeters = 500,
            kind = MapPinKind.CELL_OBSERVATION,
            label = "2G Blacklisted",
            timestampMs = 2_000L,
            towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS
        )
        val safeNew = MapPin(
            id = "bs_2",
            latitude = 55.90,
            longitude = 37.70,
            accuracyMeters = 200,
            kind = MapPinKind.CELL_OBSERVATION,
            label = "LTE #2",
            timestampMs = 3_000L,
            towerRisk = MapTowerRisk.SAFE_VERIFIED
        )
        val pins = listOf(safeOld, alertMid, safeNew)

        assertEquals("bs_2", MapInitialFocusMode.LAST_CELL_TOWER.resolveFocusPin(pins)?.id)
        assertEquals("bs_alert", MapInitialFocusMode.LAST_BLACKLISTED_TOWER.resolveFocusPin(pins)?.id)
        assertEquals(null, MapInitialFocusMode.GENERAL_MAP.resolveFocusPin(pins))

        val generalCenter = requireNotNull(MapInitialFocusMode.GENERAL_MAP.resolveCenter(pins))
        assertEquals(55.80, generalCenter.first, 0.001)
        assertEquals(37.60, generalCenter.second, 0.001)

        // Newer estimated PCI-only radar pin must NOT steal focus from real base-station pins
        val newerEstimated = MapPin(
            id = "pci_LTE_123_1300",
            latitude = 55.91,
            longitude = 37.71,
            accuracyMeters = 400,
            kind = MapPinKind.CELL_OBSERVATION,
            label = "Neighbor ~LTE PCI=123",
            timestampMs = 9_999L,
            towerRisk = MapTowerRisk.SAFE_VERIFIED,
            isEstimatedNeighbor = true
        )
        assertEquals("bs_2", MapInitialFocusMode.LAST_CELL_TOWER.resolveFocusPin(pins + newerEstimated)?.id)
        assertEquals("bs_alert", MapInitialFocusMode.LAST_BLACKLISTED_TOWER.resolveFocusPin(pins + newerEstimated)?.id)
    }
}
