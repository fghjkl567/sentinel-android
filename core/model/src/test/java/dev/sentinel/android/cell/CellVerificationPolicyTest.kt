package dev.sentinel.android.cell

import dev.sentinel.android.CellularRiskAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CellVerificationPolicyTest {

    private val keyLte = CellTowerKey("LTE", "262", "01", 100L, 5001L)
    private val keyGsm = CellTowerKey("GSM", "262", "01", 200L, 9001L)

    @Test
    fun defaultsEnablePerCellVerificationAcrossAllProvidersAndOfflineClampsNetwork() {
        val defaults = CellAutoVerifyConfig.Defaults
        assertTrue(defaults.autoVerifyEachCell)
        assertTrue(defaults.verifyNeighborCells)
        assertTrue(defaults.useLocalRoomCache)
        assertTrue(defaults.useBeaconDb)
        assertTrue(defaults.useOpenCellId)
        assertTrue(defaults.useUnwiredLabs)
        assertTrue(defaults.effectiveAllowNetwork(offlineOnly = false))
        assertEquals("Room → BeaconDB → OpenCellID → Unwired Labs", defaults.activeProviderSummary(isRussian = true, offlineOnly = false))

        val offline = defaults.effectiveForOffline(offlineOnly = true)
        assertTrue(offline.useLocalRoomCache)
        assertFalse(offline.useBeaconDb)
        assertFalse(offline.useOpenCellId)
        assertFalse(offline.useUnwiredLabs)
        assertFalse(offline.effectiveAllowNetwork(offlineOnly = true))
        assertEquals("Room", offline.activeProviderSummary(isRussian = false, offlineOnly = true))
    }

    @Test
    fun blacklistEvaluatorHonorsMissThresholdDowngradeStrong2GAndTrustedOverride() {
        val rules = CellBlacklistRulesConfig.Defaults // minMisses = 2, strong2G = -52

        // 1 miss is below default threshold (2) -> not yet blacklisted
        val oneMiss = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(
                key = keyLte,
                technology = "LTE",
                notFoundInCheckedProviders = true,
                consecutiveProviderMisses = 1
            ),
            rules = rules,
            alreadyBlacklisted = false,
            isTrusted = false,
            isRussian = true
        )
        assertFalse(oneMiss.isBlacklistedNow)
        assertFalse(oneMiss.newlyBlacklisted)

        // 2 consecutive misses -> auto-blacklisted
        val twoMisses = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(
                key = keyLte,
                technology = "LTE",
                notFoundInCheckedProviders = true,
                consecutiveProviderMisses = 2
            ),
            rules = rules,
            alreadyBlacklisted = false,
            isTrusted = false,
            isRussian = true
        )
        assertTrue(twoMisses.isBlacklistedNow)
        assertTrue(twoMisses.newlyBlacklisted)
        assertTrue(CellBlacklistEvaluator.RULE_NOT_FOUND in twoMisses.matchedRuleCodes)

        // Trusted tower is NEVER auto-blacklisted even on 2G downgrade + strong signal
        val trusted = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(
                key = keyGsm,
                technology = "GSM",
                signalDbm = -45,
                downgrade2GDetected = true,
                notFoundInCheckedProviders = true,
                consecutiveProviderMisses = 5
            ),
            rules = rules,
            alreadyBlacklisted = false,
            isTrusted = true,
            isRussian = false
        )
        assertFalse(trusted.isBlacklistedNow)
        assertTrue(trusted.isTrusted)

        // Configurable strong-2G threshold
        val strongHit = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(key = keyGsm, technology = "GSM", signalDbm = -50),
            rules = rules.copy(strong2GThresholdDbm = -52),
            alreadyBlacklisted = false,
            isTrusted = false,
            isRussian = false
        )
        assertTrue(strongHit.newlyBlacklisted)
        assertTrue(CellBlacklistEvaluator.RULE_STRONG_2G in strongHit.matchedRuleCodes)

        val belowThreshold = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(key = keyGsm, technology = "GSM", signalDbm = -50),
            rules = rules.copy(strong2GThresholdDbm = -45),
            alreadyBlacklisted = false,
            isTrusted = false,
            isRussian = false
        )
        assertFalse(belowThreshold.newlyBlacklisted)

        // Manual-only mode (autoBlacklistEnabled = false) does not auto-add, but flags already blacklisted
        val manualOnly = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(key = keyGsm, technology = "GSM", downgrade2GDetected = true),
            rules = rules.copy(autoBlacklistEnabled = false),
            alreadyBlacklisted = false,
            isTrusted = false,
            isRussian = false
        )
        assertFalse(manualOnly.isBlacklistedNow)

        val alreadyBl = CellBlacklistEvaluator.evaluate(
            input = BlacklistEvaluationInput(key = keyGsm, technology = "GSM"),
            rules = rules.copy(autoBlacklistEnabled = false),
            alreadyBlacklisted = true,
            isTrusted = false,
            isRussian = false
        )
        assertTrue(alreadyBl.isBlacklistedNow)
        assertFalse(alreadyBl.newlyBlacklisted)
    }

    @Test
    fun blacklistRegistryRoundTripsSerializationAndManagesTrustAndMisses() {
        val reg = CellBlacklistRegistry()
        assertEquals(1, reg.recordProviderMiss(keyLte))
        assertEquals(2, reg.recordProviderMiss(keyLte))
        reg.addOrUpdate(
            key = keyGsm,
            reasonCodes = setOf(CellBlacklistEvaluator.RULE_DOWNGRADE_2G),
            reasonSummary = "2G downgrade",
            nowMs = 1_000L,
            manual = false
        )
        reg.recordHit(keyGsm, nowMs = 2_000L)
        reg.markTrusted(CellTowerKey("LTE", "262", "01", 300L, 7777L))

        val restored = CellBlacklistRegistry.deserialize(reg.serialize())
        assertTrue(restored.isBlacklisted(keyGsm))
        assertEquals(2, restored.getEntry(keyGsm)?.hitCount)
        assertEquals(2, restored.missCount(keyLte))
        assertTrue(restored.isTrusted(CellTowerKey("LTE", "262", "01", 300L, 7777L)))

        // Marking a blacklisted tower as trusted removes it from blacklist
        restored.markTrusted(keyGsm)
        assertFalse(restored.isBlacklisted(keyGsm))
        assertTrue(restored.isTrusted(keyGsm))
    }

    @Test
    fun riskAnalyzerEmitsFindingsForBlacklistedServingBlacklistedNeighborsAndUnverifiedNeighbors() {
        val serving = CellularRiskAnalyzer.CellSample(
            technology = "LTE",
            registered = true,
            identity = "262/01 CID=1",
            signalDbm = -85,
            mcc = "262",
            mnc = "01",
            areaCode = 100L,
            cellId = 1L
        )
        val findings = CellularRiskAnalyzer.evaluate(
            current = listOf(serving),
            isRussian = false,
            blacklistedServingCell = true,
            blacklistedNeighborCount = 2,
            unverifiedNeighborCount = 3
        )
        assertTrue(findings.any { it.code == "BLACKLISTED_SERVING_CELL" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })
        assertTrue(findings.any { it.code == "BLACKLISTED_NEIGHBOR_CELLS" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })
        assertTrue(findings.any { it.code == "UNVERIFIED_NEIGHBOR_CELLS" && it.severity == CellularRiskAnalyzer.Severity.LOW })
    }
}
