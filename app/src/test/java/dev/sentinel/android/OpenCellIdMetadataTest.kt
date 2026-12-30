package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith

import org.junit.Assert.*
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenCellIdMetadataTest {

    @Test
    fun absentNullAndMalformedOptionalFieldsRemainUnknown() {
        for (value in listOf("null", "-2", "1.5", "true", "2147483648", "\"bad\"")) {
            val json = org.json.JSONObject("""{"samples":$value}""")
            assertNull(value, OpenCellIdLookup.nonNegativeInt(json, "samples"))
        }
        val json = org.json.JSONObject("""{"samples":"12","range":0}""")
        assertEquals(12, OpenCellIdLookup.nonNegativeInt(json, "samples"))
        assertEquals(0, OpenCellIdLookup.nonNegativeInt(json, "range"))
        assertNull(OpenCellIdLookup.nonNegativeInt(json, "absent"))
    }

    @Test
    fun http200ErrorBodiesAreDistinguishedWithoutEchoingRawServerText() {
        val badKey = OpenCellIdLookup.parseResponse("""{"status":"error","code":2,"message":"Invalid API key secret-xyz"}""", false)
        assertNull(badKey.latitude)
        assertFalse(badKey.notFoundInDatabase)
        assertTrue(badKey.message.contains("API key"))
        assertFalse(badKey.message.contains("secret-xyz"))

        val limited = OpenCellIdLookup.parseResponse("""{"error":"Rate limit exceeded","code":4}""", true)
        assertNull(limited.latitude)
        assertFalse(limited.notFoundInDatabase)
        assertTrue(limited.message.contains("лимит"))

        val notFound = OpenCellIdLookup.parseResponse("""{"error":"Cell not found","code":1}""", false)
        assertNull(notFound.latitude)
        assertTrue(notFound.notFoundInDatabase)
        assertTrue(notFound.message.contains("not found"))

        val missingCoords = OpenCellIdLookup.parseResponse("""{"status":"ok"}""", true)
        assertNull(missingCoords.latitude)
        assertTrue(missingCoords.notFoundInDatabase)

        val invalidCoords = OpenCellIdLookup.parseResponse("""{"lat":95.0,"lon":10.0}""", false)
        assertNull(invalidCoords.latitude)
        assertFalse(invalidCoords.notFoundInDatabase)
        assertTrue(invalidCoords.message.contains("invalid coordinates"))

        val valid = OpenCellIdLookup.parseResponse("""{"lat":55.75,"lon":37.61,"range":500,"samples":4,"radio":"LTE"}""", false)
        assertEquals(55.75, valid.latitude!!, 0.0001)
        assertEquals(37.61, valid.longitude!!, 0.0001)
        assertEquals(500, valid.rangeMeters)
        assertEquals(4, valid.samples)
        assertEquals("LTE", valid.radio)
        assertFalse(valid.fromCache)
        assertFalse(valid.notFoundInDatabase)
    }

    @Test
    fun parseAreaResponseExtractsValidTowersAndSkipsInvalidEntries() {
        val json = """
            {
              "count": 3,
              "cells": [
                {"radio":"LTE","mcc":250,"mnc":1,"lac":1234,"cellid":55501,"lat":55.751,"lon":37.611,"range":650},
                {"radio":"GSM","mcc":250,"mnc":2,"lac":1234,"cellid":55502,"lat":0.0,"lon":0.0,"range":500},
                {"radio":"UMTS","mcc":250,"mnc":99,"lac":4321,"cid":55503,"lat":55.759,"lon":37.621,"range":900}
              ]
            }
        """.trimIndent()
        val parsed = OpenCellIdLookup.parseAreaResponse(json, nowMs = 10_000L, isRussian = false)
        assertEquals(2, parsed.towers.size)
        assertEquals(55501L, parsed.towers[0].cid)
        assertEquals(dev.sentinel.android.cell.CellRadioType.LTE, parsed.towers[0].radioType)
        assertEquals("OPEN_CELL_ID_AREA", parsed.towers[0].source)
        assertEquals(55503L, parsed.towers[1].cid)
        assertEquals(dev.sentinel.android.cell.CellRadioType.WCDMA, parsed.towers[1].radioType)

        val err = OpenCellIdLookup.parseAreaResponse("""{"status":"error","code":2,"message":"bad key"}""", 10_000L, true)
        assertTrue(err.towers.isEmpty())
        assertTrue(err.message.contains("API-ключ"))
    }
}
