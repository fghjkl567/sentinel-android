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
}
