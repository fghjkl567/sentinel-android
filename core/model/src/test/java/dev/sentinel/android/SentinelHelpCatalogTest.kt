package dev.sentinel.android

import org.junit.Assert.assertTrue
import org.junit.Test

class SentinelHelpCatalogTest {

    @Test
    fun everyReorderableCardAndKeyTopicHasCompleteRussianAndEnglishHelp() {
        val requiredIds = mutableSetOf<String>()
        for (tab in ReorderableTab.entries) {
            requiredIds.addAll(tab.defaultCardIds())
        }
        requiredIds.addAll(listOf("journal", "open_cell_id", "cellular_cipher"))

        for (id in requiredIds) {
            assertTrue("Missing topic '$id' in catalog", id in SentinelHelpCatalog.allTopicIds)
            for (isRu in listOf(true, false)) {
                val topic = SentinelHelpCatalog.get(id, isRu)
                assertTrue("Empty title for $id (ru=$isRu)", topic.title.isNotBlank())
                assertTrue("Empty whatItIs for $id (ru=$isRu)", topic.whatItIs.isNotBlank())
                assertTrue("Empty whyNeeded for $id (ru=$isRu)", topic.whyNeeded.isNotBlank())
                assertTrue("Empty howToUse for $id (ru=$isRu)", topic.howToUse.isNotBlank())
                assertTrue("Empty importantNote for $id (ru=$isRu)", topic.importantNote.isNotBlank())
            }
        }
    }
}
