package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CellularRiskAnalyzerTest {
    @Test
    fun legacyTwoGIsReportedAsContextualRiskNotProof() {
        val findings = CellularRiskAnalyzer.evaluate(
            listOf(CellularRiskAnalyzer.CellSample("GSM", true, "cell-a", -85))
        )

        assertTrue(findings.any { it.code == "LEGACY_2G" })
        assertEquals(CellularRiskAnalyzer.Severity.LOW, findings.first { it.code == "LEGACY_2G" }.severity)
        assertTrue(findings.first { it.code == "LEGACY_2G" }.explanation.contains("не доказывает"))
    }

    @Test
    fun servingCellChangeIsReportedAsNormalHandoverContext() {
        val previous = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "cell-a", -90))
        val current = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "cell-b", -88))

        val findings = CellularRiskAnalyzer.evaluate(current, previous)

        assertTrue(findings.any { it.code == "SERVING_CELL_CHANGED" })
    }

    @Test
    fun missingServingDataIsNotClassifiedAsAttack() {
        val findings = CellularRiskAnalyzer.evaluate(emptyList())

        assertEquals(1, findings.size)
        assertEquals("NO_SERVING_CELL_DATA", findings.single().code)
        assertEquals(CellularRiskAnalyzer.Severity.INFO, findings.single().severity)
    }

    @Test
    fun findingsAreLocalizedInBothLanguages() {
        val current = listOf(CellularRiskAnalyzer.CellSample("GSM", true, "cell-1", -85))
        val russian = CellularRiskAnalyzer.evaluate(current, isRussian = true).single()
        val english = CellularRiskAnalyzer.evaluate(current, isRussian = false).single()

        assertEquals("Устройство зарегистрировано в 2G", russian.title)
        assertEquals("Device is registered on 2G", english.title)
        assertEquals(CellularRiskAnalyzer.Severity.LOW, russian.severity)
        assertEquals(CellularRiskAnalyzer.Severity.LOW, english.severity)
    }

    @Test
    fun ratDowngradeTo2gFlagsModerateAndSuppressesCrossRatSignalJump() {
        val previous = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "lte-1", -105, "250", "01", 10L, 100L, 5L))
        val current = listOf(CellularRiskAnalyzer.CellSample("GSM", true, "gsm-1", -70, "250", "01", 20L, 200L, 4L))

        val findings = CellularRiskAnalyzer.evaluate(current, previous, isRussian = false)

        assertTrue(findings.any { it.code == "RAT_DOWNGRADE_TO_2G" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })
        assertTrue(findings.none { it.code == "SIGNAL_STEP" })
        assertTrue(findings.first { it.code == "RAT_DOWNGRADE_TO_2G" }.explanation.contains("does not prove"))
    }

    @Test
    fun staleCacheOperatorAreaDualSimAndNeighborDropAreReportedConservatively() {
        val previous = listOf(
            CellularRiskAnalyzer.CellSample("LTE", true, "lte-1", -90, "250", "01", 10L, 100L, 5L),
            CellularRiskAnalyzer.CellSample("LTE", false, "lte-n1", -98, "250", "01", 10L, 101L, 5L)
        )
        val current = listOf(
            CellularRiskAnalyzer.CellSample("LTE", true, "lte-2", -65, "250", "02", 11L, 102L, 120L),
            CellularRiskAnalyzer.CellSample("LTE", true, "lte-sim2", -88, "250", "99", 12L, 103L, 10L)
        )

        val findings = CellularRiskAnalyzer.evaluate(current, previous, isRussian = true)
        val codes = findings.map { it.code }.toSet()

        assertTrue("STALE_CELL_CACHE" in codes)
        assertTrue("OPERATOR_CHANGED" in codes)
        assertTrue("MULTIPLE_SERVING_CELLS" in codes)
        assertTrue("SIGNAL_STEP" in codes)
        assertTrue("NEIGHBOR_LIST_DROPPED" in codes)
    }

    @Test
    fun areaCodeChangeWithinSameOperatorAndRatIsReportedAsInfo() {
        val previous = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "lte-1", -88, "250", "01", 10L, 100L, 2L))
        val current = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "lte-2", -86, "250", "01", 11L, 100L, 2L))

        val findings = CellularRiskAnalyzer.evaluate(current, previous, isRussian = false)

        assertTrue(findings.any { it.code == "AREA_CODE_CHANGED" && it.severity == CellularRiskAnalyzer.Severity.INFO })
        assertTrue(findings.none { it.code == "OPERATOR_CHANGED" })
    }

    @Test
    fun regionalProfileFlagsUnexpected2g3gAndUnusualBandsConservatively() {
        val uae = RegionRadioCatalog.byMcc("424")!!
        val uaeGsm = CellularRiskAnalyzer.evaluate(
            current = listOf(CellularRiskAnalyzer.CellSample("GSM", true, "424/02", -80, "424", "02", channelNumber = 50)),
            isRussian = false,
            regionProfile = uae
        )
        assertTrue(uaeGsm.any { it.code == "UNEXPECTED_2G_IN_REGION" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })
        assertTrue(uaeGsm.first { it.code == "UNEXPECTED_2G_IN_REGION" }.explanation.contains("does not prove"))

        val germany = RegionRadioCatalog.byMcc("262")!!
        val deUmts = CellularRiskAnalyzer.evaluate(
            current = listOf(CellularRiskAnalyzer.CellSample("WCDMA", true, "262/01", -88, "262", "01", channelNumber = 10700)),
            isRussian = true,
            regionProfile = germany
        )
        assertTrue(deUmts.any { it.code == "UNEXPECTED_3G_IN_REGION" && it.severity == CellularRiskAnalyzer.Severity.LOW })

        val deUsBand = CellularRiskAnalyzer.evaluate(
            current = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "262/01", -85, "262", "01", channelNumber = 5050)),
            isRussian = false,
            regionProfile = germany
        )
        assertTrue(deUsBand.any { it.code == "UNUSUAL_BAND_FOR_REGION" && it.title.contains("B12") })

        val turkeyNormal = CellularRiskAnalyzer.evaluate(
            current = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "286/01", -82, "286", "01", channelNumber = 1300)),
            isRussian = false,
            regionProfile = RegionRadioCatalog.byMcc("286")!!
        )
        assertTrue(turkeyNormal.none { it.code == "UNUSUAL_BAND_FOR_REGION" })
    }

    @Test
    fun openCellIdNotFoundAndHybridUnverifiedAddModerateSuspiciousFactors() {
        val sample = listOf(CellularRiskAnalyzer.CellSample("LTE", true, "250/01, CI=999", -82, "250", "01", 10L, 999L))

        val normal = CellularRiskAnalyzer.evaluate(sample, isRussian = true, openCellIdNotFound = false)
        assertTrue(normal.none { it.code == "OPEN_CELL_ID_NOT_FOUND" })

        val missingRu = CellularRiskAnalyzer.evaluate(sample, isRussian = true, openCellIdNotFound = true)
        val ocidFinding = missingRu.first { it.code == "OPEN_CELL_ID_NOT_FOUND" }
        assertEquals(CellularRiskAnalyzer.Severity.MODERATE, ocidFinding.severity)
        assertTrue(ocidFinding.explanation.contains("не доказывает"))

        val hybridEn = CellularRiskAnalyzer.evaluate(sample, isRussian = false, hybridUnknownSuspicious = true)
        val hybridFinding = hybridEn.first { it.code == "HYBRID_TOWER_UNVERIFIED" }
        assertEquals(CellularRiskAnalyzer.Severity.MODERATE, hybridFinding.severity)
        assertTrue(hybridFinding.title.contains("unverified"))
    }
}
