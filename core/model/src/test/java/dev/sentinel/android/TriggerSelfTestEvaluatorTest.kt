package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerSelfTestEvaluatorTest {

    @Test
    fun passesAllChecksWhenPermissionsActiveAndTriggersHealthy() {
        val mon = BackgroundMonitorConfig.Defaults.copy(
            monitorBarkTrigger = true,
            ultrasonicTrigger = UltrasonicTriggerConfig.Defaults.copy(
                enabled = true,
                minConsecutiveFrames = 3,
                minSnrDb = 14.0,
                minPeakDbfs = -75.0,
                ignoreSteadyElectronicsHum = true
            )
        )
        val bark = AcousticTriggerConfig(
            thresholdDbfs = -16.0,
            minBurstsInWindow = 2
        )
        val env = TriggerSelfTestEnvironment(
            micPermissionGranted = true,
            notificationsAllowed = true,
            backgroundMonitorRunning = true,
            batteryOptimizationIgnored = true,
            micSilencedByOs = false
        )

        val report = TriggerSelfTestRunner.run(mon, bark, emptyList(), env, nowEpochMs = 1234L)
        assertEquals(SelfTestStatus.PASS, report.overallStatus)
        assertEquals(0, report.failCount)
        assertEquals(0, report.warnCount)
        assertTrue(report.items.any { it.id == "dsp_us_fsk" && it.status == SelfTestStatus.PASS })
        assertTrue(report.items.any { it.id == "dsp_psu_hum" && it.status == SelfTestStatus.PASS })
        assertTrue(report.items.any { it.id == "dsp_bark" && it.status == SelfTestStatus.PASS })
    }

    @Test
    fun flagsMissingPermissionsAndIgnoredBeaconRuleOverlap() {
        val mon = BackgroundMonitorConfig.Defaults.copy(
            monitorBarkTrigger = false,
            ultrasonicTrigger = UltrasonicTriggerConfig.Defaults.copy(enabled = true)
        )
        val env = TriggerSelfTestEnvironment(
            micPermissionGranted = false,
            notificationsAllowed = false,
            backgroundMonitorRunning = false,
            batteryOptimizationIgnored = false,
            micSilencedByOs = true
        )
        val ignoreBoth = listOf(
            BeaconRule(18_500.0, 150.0, BeaconAction.IGNORE),
            BeaconRule(19_000.0, 150.0, BeaconAction.IGNORE)
        )

        val report = TriggerSelfTestRunner.run(mon, AcousticTriggerConfig(), ignoreBoth, env)
        assertEquals(SelfTestStatus.FAIL, report.overallStatus)
        assertTrue(report.items.any { it.id == "mic_perm" && it.status == SelfTestStatus.FAIL })
        assertTrue(report.items.any { it.id == "notifications" && it.status == SelfTestStatus.FAIL })
        assertTrue(report.items.any { it.id == "dsp_us_fsk" && it.status == SelfTestStatus.WARN })
        assertTrue(report.items.any { it.id == "battery_doze" && it.status == SelfTestStatus.WARN })
    }
}
