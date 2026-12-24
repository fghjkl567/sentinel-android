package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPrivacyGuidanceCatalogTest {

    @Test
    fun journalRetentionWindowFiltersByAgeAndCyclesCleanly() {
        val now = 100L * 24 * 60 * 60 * 1000L
        val twoHoursAgo = now - 2L * 60 * 60 * 1000L
        val threeDaysAgo = now - 3L * 24 * 60 * 60 * 1000L
        val fortyDaysAgo = now - 40L * 24 * 60 * 60 * 1000L

        assertTrue(JournalRetentionWindow.ALL.includes(fortyDaysAgo, now))
        assertTrue(JournalRetentionWindow.LAST_24H.includes(twoHoursAgo, now))
        assertFalse(JournalRetentionWindow.LAST_24H.includes(threeDaysAgo, now))
        assertTrue(JournalRetentionWindow.LAST_7D.includes(threeDaysAgo, now))
        assertFalse(JournalRetentionWindow.LAST_30D.includes(fortyDaysAgo, now))

        var w = JournalRetentionWindow.ALL
        repeat(4) { w = w.next() }
        assertEquals(JournalRetentionWindow.ALL, w)
    }

    @Test
    fun guidanceTipsAdaptToAndroidApiVersion() {
        val api23 = AppPrivacyGuidanceCatalog.tips(23)
        assertTrue(api23.any { it.id == "legacy_app_permissions" })
        assertTrue(api23.any { it.id == "public_api_boundary" })

        val api34 = AppPrivacyGuidanceCatalog.tips(34)
        assertTrue(api34.any { it.id == "privacy_dashboard" })
        assertTrue(api34.any { it.id == "os_mic_switch" })
        assertTrue(api34.any { it.id == "auto_revoke" })
        for (tip in api34) {
            assertTrue(tip.format(isRussian = true).isNotBlank())
            assertTrue(tip.format(isRussian = false).isNotBlank())
        }
    }
}
