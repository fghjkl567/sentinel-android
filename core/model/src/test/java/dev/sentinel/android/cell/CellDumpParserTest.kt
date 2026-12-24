package dev.sentinel.android.cell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CellDumpParserTest {

    @Test
    fun parsesStandardOpenCellIdAndMlsCsvRowsAndSkipsInvalidLines() {
        val csv = sequenceOf(
            "radio,mcc,net,area,cell,unit,lon,lat,range,samples,changeable,created,updated,averageSignal",
            "LTE,262,1,12345,678901,0,13.4050,52.5200,500,12,1,1600000000,1700000000,0",
            "UMTS,310,410,7033,17811,0,-122.4194,37.7749,350,8,1,1600000000,1700000000,0",
            "NR,424,2,100,900001,0,55.2708,25.2048,250,5,1,1600000000,1700000000,0",
            "GSM,262,1,100,200,0,200.0,95.0,100,1",
            "INVALID,bad,row"
        )

        val result = CellDumpParser.parseOpenCellIdCsv(csv, importedAtMs = 1_700_000_000_000L)

        assertEquals(3, result.records.size)
        assertEquals(2, result.skippedLines)
        assertFalse(result.truncated)
        assertEquals(CellRadioType.LTE, result.records[0].radioType)
        assertEquals(52.5200, result.records[0].latitude, 0.0001)
        assertEquals(CellRadioType.WCDMA, result.records[1].radioType)
        assertEquals(CellRadioType.NR, result.records[2].radioType)
        assertEquals(250, result.records[2].accuracyMeters)
    }

    @Test
    fun enforcesRowLimitToKeepMemoryBounded() {
        val lines = sequence {
            repeat(5) { idx ->
                yield("LTE,262,1,100,${1000 + idx},0,13.4,52.5,300,1")
            }
        }
        val result = CellDumpParser.parseOpenCellIdCsv(lines, importedAtMs = 1L, maxRows = 3)
        assertEquals(3, result.records.size)
        assertTrue(result.truncated)
    }
}
