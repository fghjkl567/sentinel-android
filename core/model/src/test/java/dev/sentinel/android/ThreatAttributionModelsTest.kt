package dev.sentinel.android

import dev.sentinel.android.cell.CellTowerCheckState
import dev.sentinel.android.cell.CellTowerCheckStatus
import dev.sentinel.android.cell.CellTowerKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreatAttributionModelsTest {

    @Test
    fun ultrasonicIdentifierClassifiesSilverPushLikeModulatedBeacon() {
        val history = listOf(
            UltrasonicPeakSample(18_600.0, 22.0, 100L),
            UltrasonicPeakSample(18_950.0, 21.0, 250L),
            UltrasonicPeakSample(18_620.0, 23.0, 400L),
            UltrasonicPeakSample(19_010.0, 20.5, 550L)
        )
        val detection = BeaconDetection(
            frequencyHz = 18_950.0,
            peakDbfs = -44.0,
            snrDb = 22.0,
            kind = BeaconSignalKind.MODULATED_BEACON,
            consecutiveFrames = 5,
            action = BeaconAction.ASK
        )
        val cls = UltrasonicSignalClassifier.classify(history, detection.kind)
        val report = UltrasonicBeaconIdentifier.identify(detection, cls, history)

        assertEquals(UltrasonicBeaconFamily.SILVERPUSH_LIKE, report.family)
        assertTrue(report.isLikelyThreat)
        assertTrue(report.headline(true).contains("SilverPush"))
        assertTrue(report.reasons(true).size >= 3)
        assertTrue(report.honestLimit(false).contains("signature"))
    }

    @Test
    fun ultrasonicIdentifierClassifiesRetailAndPsuCarriersDistinctly() {
        val retailHistory = listOf(
            UltrasonicPeakSample(19_800.0, 19.0, 100L),
            UltrasonicPeakSample(20_150.0, 18.5, 250L),
            UltrasonicPeakSample(19_850.0, 20.0, 400L),
            UltrasonicPeakSample(20_200.0, 19.5, 550L)
        )
        val retailDet = BeaconDetection(20_150.0, -48.0, 19.5, BeaconSignalKind.MODULATED_BEACON, 6, BeaconAction.ASK)
        val retailCls = UltrasonicSignalClassifier.classify(retailHistory, retailDet.kind)
        val retailReport = UltrasonicBeaconIdentifier.identify(retailDet, retailCls, retailHistory)
        assertEquals(UltrasonicBeaconFamily.SHOPKICK_OR_RETAIL_LIKE, retailReport.family)
        assertTrue(retailReport.isLikelyThreat)

        val psuHistory = listOf(
            UltrasonicPeakSample(18_002.0, 18.0, 100L),
            UltrasonicPeakSample(18_005.0, 18.2, 250L),
            UltrasonicPeakSample(18_001.0, 17.9, 400L),
            UltrasonicPeakSample(18_004.0, 18.1, 550L)
        )
        val psuDet = BeaconDetection(18_004.0, -52.0, 18.1, BeaconSignalKind.STEADY_TONE, 6, BeaconAction.IGNORE)
        val psuCls = UltrasonicSignalClassifier.classify(psuHistory, psuDet.kind)
        val psuRule = BeaconRule(18_000.0, 150.0, BeaconAction.IGNORE)
        val psuReport = UltrasonicBeaconIdentifier.identify(psuDet, psuCls, psuHistory, psuRule)
        assertEquals(UltrasonicBeaconFamily.PSU_DISPLAY_CARRIER, psuReport.family)
        assertFalse(psuReport.isLikelyThreat)
        assertTrue(psuReport.reasons(true).any { it.contains("beacon_rules") })
    }

    @Test
    fun cellVerdictDetectsMultiIndicatorCatcherPatternAndBlacklistedTower() {
        val catcherFindings = listOf(
            CellularRiskAnalyzer.Finding("RAT_DOWNGRADE_TO_2G", "Drop to 2G", "Explain", CellularRiskAnalyzer.Severity.MODERATE),
            CellularRiskAnalyzer.Finding("NEIGHBOR_ISOLATION_ANOMALY", "No neighbors", "Explain", CellularRiskAnalyzer.Severity.MODERATE),
            CellularRiskAnalyzer.Finding("OPEN_CELL_ID_NOT_FOUND", "Not found", "Explain", CellularRiskAnalyzer.Severity.MODERATE)
        )
        val catcherVerdict = CellTowerVerdictAnalyzer.evaluateServingVerdict(catcherFindings, servingTechnology = "GSM")
        assertEquals(CellVerdictLevel.DANGEROUS, catcherVerdict.level)
        assertEquals(CellAnomalyProfile.IMSI_CATCHER_PATTERN, catcherVerdict.profile)
        assertEquals(3, catcherVerdict.factors.size)

        val blVerdict = CellTowerVerdictAnalyzer.evaluateServingVerdict(catcherFindings, isBlacklisted = true)
        assertEquals(CellVerdictLevel.DANGEROUS, blVerdict.level)
        assertEquals(CellAnomalyProfile.BLACKLISTED_TOWER, blVerdict.profile)

        val cleanVerdict = CellTowerVerdictAnalyzer.evaluateServingVerdict(
            listOf(CellularRiskAnalyzer.Finding("NO_SIMPLE_ANOMALY", "Clean", "Info", CellularRiskAnalyzer.Severity.INFO))
        )
        assertEquals(CellVerdictLevel.NORMAL, cleanVerdict.level)
        assertEquals(CellAnomalyProfile.NORMAL_OBSERVATION, cleanVerdict.profile)
    }

    @Test
    fun towerCardReasonExplainsSuspiciousAndHidesTrustedCleanTowers() {
        val key = CellTowerKey("GSM", "310", "410", 1234, 5678)
        val notFoundStatus = CellTowerCheckStatus(
            key = key,
            state = CellTowerCheckState.NOT_FOUND,
            checkedProviders = listOf("Room", "BeaconDB")
        )
        val usRegion = RegionRadioCatalog.byIso2("US")
        val detail = CellTowerVerdictAnalyzer.evaluateTowerCardReason(
            technology = "GSM",
            signalDbm = -48,
            isBlacklisted = false,
            isTrusted = false,
            checkStatus = notFoundStatus,
            activeRegion = usRegion,
            decodedBand = null,
            isServing = true
        )
        assertNotNull(detail)
        assertEquals(CellVerdictLevel.DANGEROUS, detail!!.level)
        assertTrue(detail.reasons(true).size >= 3)

        val trustedClean = CellTowerVerdictAnalyzer.evaluateTowerCardReason(
            technology = "LTE",
            signalDbm = -85,
            isBlacklisted = false,
            isTrusted = true,
            checkStatus = null,
            activeRegion = usRegion,
            decodedBand = null,
            isServing = true
        )
        assertNull(trustedClean)
    }

    @Test
    fun micOccupancyPrioritizesUntrustedInternetAppsAndFormatsSession() {
        val sessions = listOf(
            ActiveRecordingSessionInfo(
                sourceKind = MicAudioSourceKind.VOICE_COMMUNICATION,
                deviceLabel = "Built-in Mic",
                sampleRateHz = 48_000,
                silenced = false
            )
        )
        val candidates = listOf(
            MicCandidateApp("com.trusted.app", "Trusted Notes", hasInternet = true, isSystemApp = false, isTrusted = true),
            MicCandidateApp("com.sys.dialer", "System Dialer", hasInternet = false, isSystemApp = true, isTrusted = false),
            MicCandidateApp("com.chat.app", "ChatApp", hasInternet = true, isSystemApp = false, isTrusted = false),
            MicCandidateApp("com.offline.rec", "Offline Recorder", hasInternet = false, isSystemApp = false, isTrusted = false)
        )
        val report = MicOccupancyAnalyzer.evaluate(
            activeRecordingCount = 1,
            sessions = sessions,
            candidates = candidates,
            micSilencedByOtherApp = true
        )
        assertTrue(report.isBusy)
        assertEquals(1, report.activeCount)
        assertEquals("com.chat.app", report.candidates.first().packageName)
        assertEquals("com.trusted.app", report.candidates.last().packageName)
        assertTrue(report.sessionLines(true).first().contains("48 кГц"))
        assertTrue(report.headline(false).contains("VOICE_COMMUNICATION"))
    }
}
