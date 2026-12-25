package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabSearchEngineTest {
    @Test
    fun matchesCardsByTitleHelpTextAndKeywords() {
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.AUDIO, "acoustic", "водопад"))
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.AUDIO, "acoustic", "эквалайзер"))
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.AUDIO, "masking", "белый шум"))
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.NETWORK, "cellular", "opencellid"))
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.NETWORK, "nearby_devices", "роутер"))
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.SETTINGS, "privacy", "duress"))
        assertFalse(TabSearchEngine.matchesCard(ReorderableTab.AUDIO, "masking", "opencellid"))
        assertTrue(TabSearchEngine.matchesCard(ReorderableTab.OVERVIEW, "tiles", "аудит", extraText = "Аудит прав"))
    }

    @Test
    fun matchesJournalEventsAcrossCategoryAndMessageText() {
        assertTrue(TabSearchEngine.matchesJournalEvent("CELL", "БС не найдена в OpenCellID · CID 12345", "opencellid"))
        assertTrue(TabSearchEngine.matchesJournalEvent("CELL", "БС не найдена", "соты"))
        assertTrue(TabSearchEngine.matchesJournalEvent("SPECTRUM", "УЗ пик 19.2 кГц · Маскировка активна", "19.2 маскировка"))
        assertFalse(TabSearchEngine.matchesJournalEvent("SPECTRUM", "УЗ пик 19.2 кГц", "vpn"))
        assertTrue(TabSearchEngine.matchesJournalEvent("USB", "Подключение USB", ""))
    }

    @Test
    fun searchOtherTabsFindsMatchesOutsideActiveTab() {
        val visible = ReorderableTab.entries.associateWith { it.defaultCardIds() }
        val hits = TabSearchEngine.searchOtherTabs(
            query = "opencellid",
            currentTab = ReorderableTab.AUDIO,
            config = CardOrderConfig.Defaults,
            visibleByTab = visible
        )
        assertTrue(hits.any { it.tab == ReorderableTab.NETWORK && it.cardId == "cellular" })
        assertTrue(hits.any { it.tab == ReorderableTab.SETTINGS && it.cardId == "cell_blacklist" })
        assertTrue(hits.none { it.tab == ReorderableTab.AUDIO })
        assertEquals(emptyList<CrossTabSearchHit>(), TabSearchEngine.searchOtherTabs("   ", ReorderableTab.AUDIO, CardOrderConfig.Defaults, visible))
    }
}
