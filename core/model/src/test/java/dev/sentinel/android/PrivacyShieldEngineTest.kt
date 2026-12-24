package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyShieldEngineTest {

    @Test
    fun appPermissionAuditorFlagsDangerousGrantedCombinationsAndRespectsTrustedList() {
        val apps = listOf(
            InstalledAppPermissionInfo(
                packageName = "dev.sentinel.android",
                label = "Sentinel",
                isSystemApp = false,
                grantedPermissions = setOf(
                    AppPermissionAuditor.PERM_RECORD_AUDIO,
                    AppPermissionAuditor.PERM_INTERNET,
                    AppPermissionAuditor.PERM_BOOT
                )
            ),
            InstalledAppPermissionInfo(
                packageName = "com.example.stealthmic",
                label = "Stealth Mic",
                isSystemApp = false,
                grantedPermissions = setOf(
                    AppPermissionAuditor.PERM_RECORD_AUDIO,
                    AppPermissionAuditor.PERM_INTERNET,
                    AppPermissionAuditor.PERM_BOOT
                )
            ),
            InstalledAppPermissionInfo(
                packageName = "com.example.camchat",
                label = "CamChat",
                isSystemApp = false,
                grantedPermissions = setOf(
                    AppPermissionAuditor.PERM_CAMERA,
                    AppPermissionAuditor.PERM_INTERNET
                )
            ),
            InstalledAppPermissionInfo(
                packageName = "com.android.systemui",
                label = "System UI",
                isSystemApp = true,
                grantedPermissions = setOf(
                    AppPermissionAuditor.PERM_CAMERA,
                    AppPermissionAuditor.PERM_RECORD_AUDIO,
                    AppPermissionAuditor.PERM_FINE_LOCATION
                )
            ),
            InstalledAppPermissionInfo(
                packageName = "com.example.calculator",
                label = "Calc",
                isSystemApp = false,
                grantedPermissions = emptySet()
            )
        )

        val report = AppPermissionAuditor.evaluate(apps, includeSystemApps = false, isRussian = true)
        assertEquals(3, report.totalScanned)
        assertEquals(1, report.highRiskCount)
        assertEquals(1, report.mediumRiskCount)
        assertEquals("com.example.stealthmic", report.findings[0].packageName)
        assertEquals(AppPermissionRiskLevel.HIGH, report.findings[0].riskLevel)
        assertEquals("com.example.camchat", report.findings[1].packageName)
        assertEquals(AppPermissionRiskLevel.MEDIUM, report.findings[1].riskLevel)

        // Trusted app is excluded
        val withTrust = AppPermissionAuditor.evaluate(
            apps,
            trustedPackages = setOf("com.example.stealthmic"),
            includeSystemApps = false,
            isRussian = false
        )
        assertEquals(0, withTrust.highRiskCount)
        assertEquals(1, withTrust.findings.size)

        // Including system apps scans System UI too
        val withSystem = AppPermissionAuditor.evaluate(apps, includeSystemApps = true, isRussian = false)
        assertEquals(4, withSystem.totalScanned)
        assertTrue(withSystem.findings.any { it.packageName == "com.android.systemui" && it.collectors.isNotEmpty() && !it.hasExfiltrationChannel })

        // Critical combination: mic + cam + fine location + internet + boot
        val criticalApp = InstalledAppPermissionInfo(
            packageName = "com.example.stalker",
            label = "Stalker",
            isSystemApp = false,
            grantedPermissions = setOf(
                AppPermissionAuditor.PERM_RECORD_AUDIO,
                AppPermissionAuditor.PERM_CAMERA,
                AppPermissionAuditor.PERM_FINE_LOCATION,
                AppPermissionAuditor.PERM_INTERNET,
                AppPermissionAuditor.PERM_BOOT
            )
        )
        val critReport = AppPermissionAuditor.evaluate(listOf(criticalApp), isRussian = true)
        assertEquals(1, critReport.criticalRiskCount)
        assertEquals(AppPermissionRiskLevel.CRITICAL, critReport.findings[0].riskLevel)
        assertTrue(critReport.findings[0].hasExfiltrationChannel)
        assertEquals(1, critReport.filtered(AppAuditFilterMode.HIGH_AND_CRITICAL, AppAuditSortMode.BY_RISK).size)
    }

    @Test
    fun privacyTrafficLightEvaluatorTransitionsBetweenCalmAttentionAndRisk() {
        val calm = PrivacyTrafficLightEvaluator.evaluate(
            PrivacyTrafficLightInput(monitorRunning = true, micGranted = true),
            isRussian = true
        )
        assertEquals(PrivacyTrafficLevel.CALM, calm.level)
        assertTrue(calm.reasons.isEmpty())

        val attention = PrivacyTrafficLightEvaluator.evaluate(
            PrivacyTrafficLightInput(highRiskAppCount = 2, monitorRunning = true, micGranted = true),
            isRussian = false
        )
        assertEquals(PrivacyTrafficLevel.ATTENTION, attention.level)
        assertEquals(1, attention.reasons.size)

        val riskCam = PrivacyTrafficLightEvaluator.evaluate(
            PrivacyTrafficLightInput(cameraInUseByOtherApp = true, monitorRunning = true, micGranted = true),
            isRussian = true
        )
        assertEquals(PrivacyTrafficLevel.RISK, riskCam.level)
        assertTrue(riskCam.reasons.any { it.contains("Камера", ignoreCase = true) })

        val riskCell = PrivacyTrafficLightEvaluator.evaluate(
            PrivacyTrafficLightInput(cellularModerateAlerts = 1, monitorRunning = true, micGranted = true),
            isRussian = false
        )
        assertEquals(PrivacyTrafficLevel.RISK, riskCell.level)
    }

    @Test
    fun cellularRiskAnalyzerDetectsSignalSpikeOnSwitchAndNeighborIsolation() {
        val prev = listOf(
            CellularRiskAnalyzer.CellSample("LTE", registered = true, identity = "1001", signalDbm = -102, areaCode = 10L),
            CellularRiskAnalyzer.CellSample("LTE", registered = false, identity = "1002", signalDbm = -105),
            CellularRiskAnalyzer.CellSample("LTE", registered = false, identity = "1003", signalDbm = -108)
        )
        val cur = listOf(
            CellularRiskAnalyzer.CellSample("LTE", registered = true, identity = "9999", signalDbm = -74, areaCode = 99L)
        )
        val findings = CellularRiskAnalyzer.evaluate(cur, prev, isRussian = true)
        assertTrue(findings.any { it.code == "SIGNAL_SPIKE_ON_SWITCH" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })
        assertTrue(findings.any { it.code == "NEIGHBOR_ISOLATION_ANOMALY" && it.severity == CellularRiskAnalyzer.Severity.MODERATE })
    }

    @Test
    fun journalSupportsCameraCategoryFilterAndInspector() {
        assertTrue(JournalCategoryFilter.CAMERA.matches("2026-12-24 [CAMERA] Camera 0 busy"))
        assertFalse(JournalCategoryFilter.AUDIO.matches("2026-12-24 [CAMERA] Camera 0 busy"))
        val insight = JournalEventInspector.inspect("CAMERA", "Camera 0 became unavailable", isRussian = true)
        assertEquals("hygiene", insight.targetSection)
        assertTrue(insight.explanation.contains("CameraManager"))
    }
}
