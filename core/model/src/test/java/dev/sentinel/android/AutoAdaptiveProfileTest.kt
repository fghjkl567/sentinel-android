package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoAdaptiveProfileTest {

    @Test
    fun selectsIndoorOfficeOutdoorTravelAndCalibratesThreshold() {
        val cfg = AutoProfileConfig(
            enabled = true,
            autoCalibrateNoiseThreshold = true,
            keepDiscreetUntouched = true
        )

        // Quiet secured Wi-Fi daytime -> Indoor with calibrated low threshold & speech masking on US
        val indoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -56.0, hourOfDay24 = 14),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.INDOOR.id, indoor.baseProfile.id)
        assertEquals(-44.0, indoor.calibratedThresholdDbfs, 0.5)
        assertEquals(SurveillanceReactionAction.MASKING_SPEECH_NOISE, indoor.triggerPlan.ultrasonicAction)
        assertFalse(indoor.triggerPlan.barkEnabled)

        // Secured Wi-Fi with moderate daytime speech -> Office, keeping user's discreet=false untouched
        val office = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -36.0, hourOfDay24 = 11),
            config = cfg,
            currentDiscreet = DiscreetModeConfig(enabled = false)
        )
        assertEquals(AppEnvironmentProfileCatalog.OFFICE.id, office.baseProfile.id)
        assertFalse(office.calibratedProfile.discreetModeEnabled)
        assertEquals(-24.0, office.calibratedThresholdDbfs, 0.5)

        // Off Wi-Fi loud street -> Outdoor with raised threshold & bark HF trigger auto-enabled
        val outdoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = false, onCellularData = true, ambientDbfs = -24.0, hourOfDay24 = 15),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.OUTDOOR.id, outdoor.baseProfile.id)
        assertEquals(-12.0, outdoor.calibratedThresholdDbfs, 0.5)
        assertTrue(outdoor.triggerPlan.barkEnabled)
        assertEquals(TriggerResponseMode.HIGH_FREQ_TONE, outdoor.triggerPlan.barkResponseMode)
        assertEquals(SurveillanceReactionAction.MASKING_PINK_NOISE, outdoor.triggerPlan.ultrasonicAction)

        // Open Wi-Fi or rapid handovers -> Travel
        val travel = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, openOrUnsecuredWifi = true, recentCellChanges = 4, hourOfDay24 = 16),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.TRAVEL.id, travel.baseProfile.id)
        assertEquals(5, travel.triggerPlan.ultrasonicCooldownSec)

        // Night secured Wi-Fi -> Stealth (quiet notify only in balanced mode)
        val night = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -60.0, hourOfDay24 = 2),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.STEALTH.id, night.baseProfile.id)
        assertEquals(SurveillanceReactionAction.NOTIFY_ONLY, night.triggerPlan.ultrasonicAction)
    }

    @Test
    fun maxShieldAdaptsAllTriggersSafelyWithoutScreenHijack() {
        val cfg = AutoProfileConfig(
            enabled = true,
            autoAdaptTriggers = true,
            defenseLevel = AutoTriggerDefenseLevel.MAX_SHIELD
        )
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                ambientDbfs = -40.0,
                hourOfDay24 = 15,
                liveUltrasonicDetected = true,
                cellAnomalyActive = true,
                nearbyMicDevicesCount = 3
            ),
            config = cfg
        )

        assertEquals(AppEnvironmentProfileCatalog.TRAVEL.id, rec.baseProfile.id)
        assertEquals(1, rec.calibratedProfile.blacklistMinMisses)
        assertEquals(5, rec.triggerPlan.ultrasonicCooldownSec)
        assertEquals(SurveillanceReactionAction.MASKING_PINK_NOISE, rec.triggerPlan.ultrasonicAction)
        assertEquals(SurveillanceReactionAction.MASKING_SPEECH_NOISE, rec.triggerPlan.peakAction)
        assertNotEquals(SurveillanceReactionAction.OPEN_AIRPLANE_MODE, rec.triggerPlan.ultrasonicAction)
        assertNotEquals(SurveillanceReactionAction.OPEN_AIRPLANE_MODE, rec.triggerPlan.peakAction)
        assertTrue(rec.triggerPlan.usbMonitorEnabled && rec.triggerPlan.usbAlertOnDataChannel)

        val mon = rec.triggerPlan.applyToMonitor(BackgroundMonitorConfig.Defaults)
        assertEquals(SurveillanceReactionAction.MASKING_PINK_NOISE, mon.ultrasonicTrigger.reaction.action)
        assertEquals(5, mon.ultrasonicTrigger.cooldownSeconds)
        assertEquals(-30.0, mon.spectrumPeakTrigger.thresholdDbfs, 0.5)

        val trig = rec.triggerPlan.applyToTrigger(AcousticTriggerConfig())
        assertEquals(2, trig.minBurstsInWindow)

        val usb = rec.triggerPlan.applyToUsb(UsbSecurityConfig(monitorEnabled = false, alertOnDataChannel = false))
        assertTrue(usb.monitorEnabled && usb.alertOnDataChannel)
    }

    @Test
    fun silentNotifyLevelKeepsAllAutoTriggersNonInvasive() {
        val cfg = AutoProfileConfig(
            enabled = true,
            autoAdaptTriggers = true,
            defenseLevel = AutoTriggerDefenseLevel.SILENT_NOTIFY
        )
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = false, ambientDbfs = -30.0, hourOfDay24 = 13),
            config = cfg
        )
        assertEquals(SurveillanceReactionAction.NOTIFY_ONLY, rec.triggerPlan.ultrasonicAction)
        assertEquals(SurveillanceReactionAction.NOTIFY_ONLY, rec.triggerPlan.peakAction)
        assertEquals(TriggerResponseMode.NOTIFY_ONLY, rec.triggerPlan.barkResponseMode)
    }

    @Test
    fun respectsCooldownForSameDetectedProfileUnlessLiveThreatActive() {
        val now = 1_000_000L
        val cfg = AutoProfileConfig(
            enabled = true,
            switchCooldownMinutes = 10,
            lastAutoSwitchEpochMs = now - 60_000L,
            lastDetectedProfileId = AppEnvironmentProfileCatalog.INDOOR.id
        )
        val calm = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -58.0, hourOfDay24 = 14),
            config = cfg,
            nowEpochMs = now
        )
        assertTrue(calm.cooldownActive)

        val liveThreat = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                ambientDbfs = -58.0,
                hourOfDay24 = 14,
                liveUltrasonicDetected = true
            ),
            config = cfg,
            nowEpochMs = now
        )
        assertFalse(liveThreat.cooldownActive)
    }

    @Test
    fun overviewHeaderStyleAndDefenseLevelCyclePredictably() {
        assertEquals(OverviewHeaderStyle.TACTICAL_BAR, OverviewHeaderStyle.fromPref(null))
        assertEquals(OverviewHeaderStyle.MINIMAL, OverviewHeaderStyle.fromPref("minimal"))
        assertEquals(OverviewHeaderStyle.COMPACT_ROW, OverviewHeaderStyle.fromPref("compact_row"))
        assertEquals(OverviewHeaderStyle.TACTICAL_BAR, OverviewHeaderStyle.fromPref("unknown_value"))

        assertEquals(AutoTriggerDefenseLevel.BALANCED_MASKING, AutoTriggerDefenseLevel.SILENT_NOTIFY.next())
        assertEquals(AutoTriggerDefenseLevel.MAX_SHIELD, AutoTriggerDefenseLevel.BALANCED_MASKING.next())
        assertEquals(AutoTriggerDefenseLevel.SILENT_NOTIFY, AutoTriggerDefenseLevel.MAX_SHIELD.next())
    }

    @Test
    fun ambientNoiseEstimatorRejectsSpikesAndRecalibratesOnDrift() {
        val floor = AmbientNoiseEstimator.estimateFloorDbfs(
            recentCalmSamples = listOf(-62.0, -60.0, -61.0, -18.0, -59.0, -63.0),
            fallbackDbfs = -20.0
        )
        assertEquals(-61.0, requireNotNull(floor), 0.5)

        val now = 10_000_000L
        val cfg = AutoProfileConfig(
            enabled = true,
            autoCalibrateNoiseThreshold = true,
            ambientRecalibrateIntervalMinutes = 5,
            switchCooldownMinutes = 30,
            lastAutoSwitchEpochMs = now - 6 * 60_000L,
            lastDetectedProfileId = AppEnvironmentProfileCatalog.INDOOR.id,
            lastAmbientDbfs = -62.0,
            lastAmbientCalibrationEpochMs = now - 6 * 60_000L
        )
        // Ambient shifted by +8 dB and 5-min recalibration window elapsed -> bypasses 30-min profile cooldown
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -54.0, hourOfDay24 = 14),
            config = cfg,
            nowEpochMs = now
        )
        assertFalse(rec.cooldownActive)
        assertEquals(-42.0, rec.calibratedThresholdDbfs, 0.5)
        assertEquals(-54.0, requireNotNull(rec.observedAmbientDbfs), 0.1)
    }
}
