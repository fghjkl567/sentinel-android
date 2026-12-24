package dev.sentinel.android

import dev.sentinel.android.cell.CellBaselineTracker
import dev.sentinel.android.cell.CellDumpParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageBudgetCatalogTest {

    @Test
    fun storageQuotasMatchImplementationConstantsAndSupportUnlimitedModes() {
        assertEquals(48, StorageBudgetCatalog.SPECTRUM_WATERFALL_MAX_FRAMES)
        assertEquals(128, StorageBudgetCatalog.OPEN_CELL_ID_MAX_ENTRIES)
        assertEquals(15, StorageBudgetCatalog.OPEN_CELL_ID_TTL_MINUTES)
        assertEquals(CellDumpParser.MAX_IMPORT_ROWS, StorageBudgetCatalog.ROOM_IMPORT_MAX_ROWS)
        assertEquals(CellBaselineTracker.MAX_ENTRIES, StorageBudgetCatalog.BASELINE_MAX_ENTRIES)
        assertEquals(1_000, StorageBudgetCatalog.JOURNAL_MAX_ENTRIES)
        assertEquals(6, StorageBudgetCatalog.entries.size)

        for (entry in StorageBudgetCatalog.entries) {
            assertTrue(entry.formatLine(isRussian = true).isNotBlank())
            assertTrue(entry.formatLine(isRussian = false).isNotBlank())
        }
        assertTrue(StorageBudgetCatalog.nonWipeDisclosure(isRussian = true).contains("NAND"))
        assertTrue(StorageBudgetCatalog.nonWipeDisclosure(isRussian = false).contains("NAND"))

        val unlimited = StorageLimitsConfig(
            baselineMaxEntries = null,
            baselineRetentionDays = null,
            roomImportMaxRows = null,
            waterfallMaxFrames = 192,
            openCellIdCacheTtlMinutes = null
        )
        assertFalse(unlimited.isDefault)
        assertNull(unlimited.baselineRetentionMs)
        assertNull(unlimited.openCellIdCacheTtlMs)
        val linesRu = StorageBudgetCatalog.entriesFor(unlimited).joinToString("\n") { it.formatLine(true) }
        val linesEn = StorageBudgetCatalog.entriesFor(unlimited).joinToString("\n") { it.formatLine(false) }
        assertTrue(linesRu.contains("без лимита БС"))
        assertTrue(linesRu.contains("без срока жизни"))
        assertTrue(linesRu.contains("192"))
        assertTrue(linesEn.contains("unlimited cells"))
        assertTrue(linesEn.contains("no expiration"))
        assertTrue(linesEn.contains("until lock"))

        // Cycling every parameter reaches null/unlimited or next option cleanly and wraps back
        var cfg = StorageLimitsConfig.Defaults
        repeat(StorageLimitsConfig.BASELINE_MAX_OPTIONS.size) { cfg = cfg.cycleBaselineMaxEntries() }
        assertEquals(StorageLimitsConfig.Defaults.baselineMaxEntries, cfg.baselineMaxEntries)
        repeat(StorageLimitsConfig.BASELINE_RETENTION_DAY_OPTIONS.size) { cfg = cfg.cycleBaselineRetentionDays() }
        assertEquals(StorageLimitsConfig.Defaults.baselineRetentionDays, cfg.baselineRetentionDays)
        repeat(StorageLimitsConfig.ROOM_IMPORT_ROW_OPTIONS.size) { cfg = cfg.cycleRoomImportMaxRows() }
        assertEquals(StorageLimitsConfig.Defaults.roomImportMaxRows, cfg.roomImportMaxRows)
        repeat(StorageLimitsConfig.WATERFALL_FRAME_OPTIONS.size) { cfg = cfg.cycleWaterfallMaxFrames() }
        assertEquals(StorageLimitsConfig.Defaults.waterfallMaxFrames, cfg.waterfallMaxFrames)
        repeat(StorageLimitsConfig.OPEN_CELL_ID_TTL_MINUTE_OPTIONS.size) { cfg = cfg.cycleOpenCellIdCacheTtlMinutes() }
        assertEquals(StorageLimitsConfig.Defaults.openCellIdCacheTtlMinutes, cfg.openCellIdCacheTtlMinutes)
    }

    @Test
    fun openCellIdCacheSupportsSessionOnlyUnlimitedTtl() {
        val cache = OpenCellIdLimits.newCache<String, OpenCellIdLimits.CacheEntry<String>>()
        cache["cell1"] = OpenCellIdLimits.CacheEntry("ok", storedAtMs = 1_000L)
        // Even 10 hours later, null TTL keeps entry fresh until explicit clear/lock
        assertEquals("ok", OpenCellIdLimits.getFresh(cache, "cell1", nowMs = 36_001_000L, ttlMs = null))
    }

    @Test
    fun cellDumpParserAllowsUnlimitedRowsWhenMaxRowsIsNull() {
        val rows = sequence {
            yield("radio,mcc,net,area,cell,unit,lon,lat,range")
            repeat(5) { idx ->
                yield("LTE,262,1,100,${1000 + idx},0,13.4050,52.5200,250")
            }
        }
        val parsed = CellDumpParser.parseOpenCellIdCsv(rows, importedAtMs = 1L, maxRows = null)
        assertEquals(5, parsed.records.size)
        assertFalse(parsed.truncated)
    }
}
