package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionRadioCatalogTest {

    @Test
    fun catalogHasUniqueValidMccEntriesCoveringGlobalRegions() {
        val all = RegionRadioCatalog.all
        assertTrue("Expected >= 210 MCC entries, got ${all.size}", all.size >= 210)
        assertEquals(all.size, all.map { it.mcc }.toSet().size)
        for (item in all) {
            assertTrue("Invalid MCC: ${item.mcc}", item.mcc.length == 3 && item.mcc.all(Char::isDigit))
            assertTrue("Invalid ISO2: ${item.iso2}", item.iso2.length == 2 && item.iso2.all(Char::isUpperCase))
            assertTrue(item.nameRu.isNotBlank())
            assertTrue(item.nameEn.isNotBlank())
            assertTrue(item.mainsHz == 50 || item.mainsHz == 60)
            assertTrue(item.commonBands.isNotEmpty())
        }
    }

    @Test
    fun resolvesKeyCountriesWithAccuratePolicies() {
        val ru = RegionRadioCatalog.byMcc("250")!!
        assertEquals("RU", ru.iso2)
        assertEquals(ItuRegion.REGION_1, ru.ituRegion)
        assertEquals(50, ru.mainsHz)
        assertEquals(RadioStatus.ACTIVE, ru.status2g)

        val tr = RegionRadioCatalog.byMcc("286")!!
        assertEquals("TR", tr.iso2)
        assertEquals(RadioStatus.ACTIVE, tr.status2g)
        assertEquals(RadioStatus.ACTIVE, tr.status3g)

        val de = RegionRadioCatalog.byMcc("262")!!
        assertEquals("DE", de.iso2)
        assertEquals(RadioStatus.ACTIVE, de.status2g)
        assertEquals(RadioStatus.SUNSET, de.status3g)

        val us = RegionRadioCatalog.byMcc("310")!!
        assertEquals("US", us.iso2)
        assertEquals(ItuRegion.REGION_2, us.ituRegion)
        assertEquals(60, us.mainsHz)
        assertEquals(1..11, us.wifi24Channels)
        assertEquals(RadioStatus.SUNSET, us.status2g)
        assertEquals(RadioStatus.SUNSET, us.status3g)

        val ae = RegionRadioCatalog.byMcc("424")!!
        assertEquals("AE", ae.iso2)
        assertEquals(RadioStatus.SUNSET, ae.status2g)
        assertEquals(50, ae.mainsHz)

        assertNotNull(RegionRadioCatalog.byMcc("401")) // Kazakhstan
        assertNotNull(RegionRadioCatalog.byMcc("257")) // Belarus
        assertNull(RegionRadioCatalog.byMcc("99"))
        assertNull(RegionRadioCatalog.byMcc(null))
        assertEquals(ae, RegionRadioCatalog.byIso2("ae"))
    }
}
