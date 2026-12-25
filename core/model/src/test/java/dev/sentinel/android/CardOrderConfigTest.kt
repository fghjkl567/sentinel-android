package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardOrderConfigTest {
    @Test
    fun moveUpAndDownRespectBoundsAndOnlyAffectSelectedTab() {
        val initial = CardOrderConfig.Defaults
        assertEquals(listOf("traffic_light", "spectrum", "map", "tiles"), initial.forTab(ReorderableTab.OVERVIEW))

        // Moving top item up is a no-op
        assertEquals(initial, initial.moveUp(ReorderableTab.OVERVIEW, "traffic_light"))

        val moved = initial.moveUp(ReorderableTab.OVERVIEW, "map")
        assertEquals(listOf("traffic_light", "map", "spectrum", "tiles"), moved.forTab(ReorderableTab.OVERVIEW))
        assertEquals(ReorderableTab.NETWORK.defaultCardIds(), moved.forTab(ReorderableTab.NETWORK))

        val movedDown = moved.moveDown(ReorderableTab.OVERVIEW, "traffic_light")
        assertEquals(listOf("map", "traffic_light", "spectrum", "tiles"), movedDown.forTab(ReorderableTab.OVERVIEW))

        // Moving bottom item down is a no-op
        assertEquals(movedDown, movedDown.moveDown(ReorderableTab.OVERVIEW, "tiles"))

        val resetTab = movedDown.resetTab(ReorderableTab.OVERVIEW)
        assertEquals(ReorderableTab.OVERVIEW.defaultCardIds(), resetTab.forTab(ReorderableTab.OVERVIEW))
    }

    @Test
    fun normalizeStripsUnknownsDeduplicatesAndAppendsMissingDefaults() {
        val normalized = CardOrderConfig.normalize(
            ReorderableTab.NETWORK,
            listOf("radio", "unknown_card", "radio", "map")
        )
        assertEquals(listOf("radio", "map", "cellular", "nearby_devices", "network", "wireless"), normalized)
    }

    @Test
    fun allDefaultCardsHaveLocalizedRussianAndEnglishTitles() {
        for (tab in ReorderableTab.entries) {
            assertTrue(tab.label(true).isNotBlank())
            assertTrue(tab.label(false).isNotBlank())
            for (id in tab.defaultCardIds()) {
                val ru = CardOrderConfig.cardTitle(tab, id, true)
                val en = CardOrderConfig.cardTitle(tab, id, false)
                assertTrue(ru.isNotBlank() && ru != id)
                assertTrue(en.isNotBlank() && en != id)
            }
        }
        assertFalse(CardOrderConfig.Defaults.showInlineReorderButtons)
    }

    @Test
    fun movesModuleCardsAcrossOverviewAudioAndNetworkTabsCleanly() {
        val movedToOverview = CardOrderConfig.Defaults
            .moveToTab(ReorderableTab.AUDIO, ReorderableTab.OVERVIEW, "masking")
            .moveToTab(ReorderableTab.NETWORK, ReorderableTab.OVERVIEW, "cellular")

        assertTrue("masking" in movedToOverview.forTab(ReorderableTab.OVERVIEW))
        assertFalse("masking" in movedToOverview.forTab(ReorderableTab.AUDIO))
        assertTrue("cellular" in movedToOverview.forTab(ReorderableTab.OVERVIEW))
        assertFalse("cellular" in movedToOverview.forTab(ReorderableTab.NETWORK))
        assertEquals("Акустическая маскировка", CardOrderConfig.cardTitle(ReorderableTab.OVERVIEW, "masking", true))

        // Survives normalizeAll persistence without duplicating moved cards back to original tab
        val normalized = CardOrderConfig.normalizeAll(movedToOverview.orders)
        assertTrue("masking" in normalized.getValue(ReorderableTab.OVERVIEW))
        assertFalse("masking" in normalized.getValue(ReorderableTab.AUDIO))

        // Settings cards cannot be moved out of Settings
        val settingsAttempt = movedToOverview.moveToTab(ReorderableTab.SETTINGS, ReorderableTab.OVERVIEW, "privacy")
        assertEquals(movedToOverview, settingsAttempt)

        // Reset restores all defaults
        val reset = movedToOverview.resetAll()
        assertEquals(ReorderableTab.AUDIO.defaultCardIds(), reset.forTab(ReorderableTab.AUDIO))
        assertEquals(ReorderableTab.NETWORK.defaultCardIds(), reset.forTab(ReorderableTab.NETWORK))
    }

    @Test
    fun collapsesExpandsAndMigratesCollapsedStateAcrossTabs() {
        val base = CardOrderConfig.Defaults
        assertFalse(base.isCollapsed(ReorderableTab.AUDIO, "masking"))

        val collapsed = base.toggleCollapsed(ReorderableTab.AUDIO, "masking")
        assertTrue(collapsed.isCollapsed(ReorderableTab.AUDIO, "masking"))
        assertFalse(collapsed.isCollapsed(ReorderableTab.OVERVIEW, "masking"))

        // Moving a collapsed card migrates its collapsed flag to the destination tab
        val moved = collapsed.moveToTab(ReorderableTab.AUDIO, ReorderableTab.OVERVIEW, "masking")
        assertFalse(moved.isCollapsed(ReorderableTab.AUDIO, "masking"))
        assertTrue(moved.isCollapsed(ReorderableTab.OVERVIEW, "masking"))

        // Explicit expand (e.g., on navigateTo) opens the card
        val expanded = moved.setCollapsed(ReorderableTab.OVERVIEW, "masking", collapsed = false)
        assertFalse(expanded.isCollapsed(ReorderableTab.OVERVIEW, "masking"))

        // Bulk collapse/expand per tab
        val allCollapsed = expanded.collapseAll(ReorderableTab.NETWORK)
        assertTrue(ReorderableTab.NETWORK.defaultCardIds().all { allCollapsed.isCollapsed(ReorderableTab.NETWORK, it) })
        val allExpanded = allCollapsed.expandAll(ReorderableTab.NETWORK)
        assertTrue(ReorderableTab.NETWORK.defaultCardIds().none { allExpanded.isCollapsed(ReorderableTab.NETWORK, it) })

        // Normalization strips malformed keys
        val normalized = CardOrderConfig.normalizeCollapsed(listOf("audio:masking", "badkey", "unknown:map", "network:cellular"))
        assertEquals(setOf("audio:masking", "network:cellular"), normalized)

        // Legacy saved audio order containing "trigger" migrates cleanly out of AUDIO and into SETTINGS
        val migrated = CardOrderConfig.normalizeAll(
            mapOf(
                ReorderableTab.OVERVIEW to ReorderableTab.OVERVIEW.defaultCardIds(),
                ReorderableTab.AUDIO to listOf("acoustic", "masking", "trigger", "room_check"),
                ReorderableTab.NETWORK to ReorderableTab.NETWORK.defaultCardIds(),
                ReorderableTab.SETTINGS to listOf("app_profiles", "monitoring", "trigger_us", "trigger_peak")
            )
        )
        assertFalse("trigger" in migrated.getValue(ReorderableTab.AUDIO))
        assertTrue("trigger" in migrated.getValue(ReorderableTab.SETTINGS))
    }
}
