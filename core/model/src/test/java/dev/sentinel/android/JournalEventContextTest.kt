package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalEventContextTest {

    @Test
    fun attachAndParseRoundTripGeoCellAndAcousticMetrics() {
        val raw = JournalEventContextCodec.attach(
            message = "ВЧ/УЗ-сигнал: 18.42 кГц (-54.3 dBFS)",
            geoPoint = JournalEventGeoPoint(
                latitude = 55.75581,
                longitude = 37.61732,
                accuracyMeters = 28,
                source = "TRIANGULATION"
            ),
            cellRef = JournalEventCellRef(
                radioType = "LTE",
                mcc = "250",
                mnc = "01",
                areaCode = 1234L,
                cellId = 567890L
            )
        )

        val parsed = JournalEventContextCodec.parse(raw)
        assertEquals("ВЧ/УЗ-сигнал: 18.42 кГц (-54.3 dBFS)", parsed.cleanMessage)
        assertTrue(parsed.hasLocation)
        assertTrue(parsed.hasCellContext)
        val geo = parsed.geoPoint!!
        val cell = parsed.cellRef!!
        val acoustic = parsed.acoustic!!
        assertEquals(55.75581, geo.latitude, 1e-5)
        assertEquals(37.61732, geo.longitude, 1e-5)
        assertEquals(28, geo.accuracyMeters)
        assertEquals("TRIANGULATION", geo.source)
        assertEquals("LTE", cell.radioType)
        assertEquals(567890L, cell.cellId)
        assertEquals(18420.0, acoustic.frequencyHz!!, 1.0)
        assertEquals(-54.3, acoustic.levelDbfs!!, 0.1)
    }

    @Test
    fun legacyPlaintextEventsParseGracefullyWithoutContextTag() {
        val legacy = "Наблюдение LTE 250/02 LAC=400 CID=99881 · -62.0 dBFS · 440 Гц"
        val parsed = JournalEventContextCodec.parse(legacy)
        assertEquals(legacy, parsed.cleanMessage)
        assertFalse(parsed.hasLocation)
        assertTrue(parsed.hasCellContext)
        val cell = parsed.cellRef!!
        val acoustic = parsed.acoustic!!
        assertEquals("250", cell.mcc)
        assertEquals(99881L, cell.cellId)
        assertEquals(440.0, acoustic.frequencyHz!!, 0.5)
        assertEquals(-62.0, acoustic.levelDbfs!!, 0.1)
    }

    @Test
    fun longMessageRespectsMaxTotalCharsBudget() {
        val longMsg = "A".repeat(600)
        val attached = JournalEventContextCodec.attach(
            message = longMsg,
            geoPoint = JournalEventGeoPoint(10.0, 20.0, 15, "GPS"),
            maxTotalChars = 490
        )
        assertTrue(attached.length <= 490)
        val parsed = JournalEventContextCodec.parse(attached)
        assertNotNull(parsed.geoPoint)
        assertNull(parsed.cellRef)
    }
}
