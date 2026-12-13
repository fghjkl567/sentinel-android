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
}
