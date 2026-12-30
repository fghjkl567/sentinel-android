package dev.sentinel.android

import dev.sentinel.android.cell.CellChangeField
import dev.sentinel.android.cell.CellTimelineEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoAdaptiveProfileTest {

    @Test
    fun selectsIndoorOfficeOutdoorTravelAndCalibratesThresholdWithWhiteNoiseDefault() {
        val cfg = AutoProfileConfig(
            enabled = true,
            autoCalibrateNoiseThreshold = true,
            keepDiscreetUntouched = true
        )

        // Quiet secured Wi-Fi daytime -> Indoor with calibrated low threshold & white noise masking on US
        val indoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -56.0, hourOfDay24 = 14),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.INDOOR.id, indoor.baseProfile.id)
        assertEquals(-44.0, indoor.calibratedThresholdDbfs, 0.5)
        assertEquals(SurveillanceReactionAction.MASKING_WHITE_NOISE, indoor.triggerPlan.ultrasonicAction)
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
        assertEquals(SurveillanceReactionAction.MASKING_WHITE_NOISE, outdoor.triggerPlan.ultrasonicAction)

        // Connected open Wi-Fi or rapid handovers -> Travel
        val travel = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, openOrUnsecuredWifi = true, recentCellChanges = 4, hourOfDay24 = 16),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.TRAVEL.id, travel.baseProfile.id)
        assertEquals(5, travel.triggerPlan.ultrasonicCooldownSec)

        // Night secured Wi-Fi -> Stealth (quiet notify only in balanced mode by default)
        val night = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -60.0, hourOfDay24 = 2),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.STEALTH.id, night.baseProfile.id)
        assertEquals(SurveillanceReactionAction.NOTIFY_ONLY, night.triggerPlan.ultrasonicAction)
    }

    @Test
    fun respectsPreferredUltrasonicNoiseAndBarkPolicy() {
        val pinkAlwaysBark = AutoProfileConfig(
            enabled = true,
            preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.PINK_NOISE,
            barkPolicy = AutoBarkPolicy.ALWAYS_ON
        )
        val indoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -52.0, hourOfDay24 = 14),
            config = pinkAlwaysBark
        )
        assertEquals(SurveillanceReactionAction.MASKING_PINK_NOISE, indoor.triggerPlan.ultrasonicAction)
        assertTrue(indoor.triggerPlan.barkEnabled)

        val speechNoBark = AutoProfileConfig(
            enabled = true,
            preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.SPEECH_SHAPED,
            barkPolicy = AutoBarkPolicy.ALWAYS_OFF
        )
        val outdoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = false, ambientDbfs = -28.0, hourOfDay24 = 14),
            config = speechNoBark
        )
        assertEquals(SurveillanceReactionAction.MASKING_SPEECH_NOISE, outdoor.triggerPlan.ultrasonicAction)
        assertFalse(outdoor.triggerPlan.barkEnabled)
    }

    @Test
    fun preserveManualReactionTuningKeepsUserReactionsWhileCalibratingThresholds() {
        val cfg = AutoProfileConfig(
            enabled = true,
            defenseLevel = AutoTriggerDefenseLevel.MAX_SHIELD,
            preserveManualReactionTuning = true,
            adaptUltrasonicQualification = false
        )
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -50.0, hourOfDay24 = 15),
            config = cfg
        )

        val customMonitor = BackgroundMonitorConfig.Defaults.copy(
            micCaptureSource = AudioCaptureSourcePreference.VOICE_RECOGNITION,
            ultrasonicTrigger = UltrasonicTriggerConfig.Defaults.copy(
                cooldownSeconds = 25,
                minConsecutiveFrames = 5,
                minSnrDb = 18.0,
                reaction = SurveillanceReactionConfig(
                    action = SurveillanceReactionAction.MASKING_PINK_NOISE,
                    durationSeconds = 42,
                    maxVolumePercent = 48
                )
            )
        )
        val appliedMon = rec.triggerPlan.applyToMonitor(
            current = customMonitor,
            preserveManualReactionTuning = true,
            adaptUltrasonicQualification = false
        )
        assertEquals(SurveillanceReactionAction.MASKING_PINK_NOISE, appliedMon.ultrasonicTrigger.reaction.action)
        assertEquals(42, appliedMon.ultrasonicTrigger.reaction.durationSeconds)
        assertEquals(48, appliedMon.ultrasonicTrigger.reaction.maxVolumePercent)
        assertEquals(25, appliedMon.ultrasonicTrigger.cooldownSeconds)
        assertEquals(5, appliedMon.ultrasonicTrigger.minConsecutiveFrames)
        assertEquals(18.0, appliedMon.ultrasonicTrigger.minSnrDb, 0.01)
        assertEquals(AudioCaptureSourcePreference.VOICE_RECOGNITION, appliedMon.micCaptureSource)
        assertEquals(-40.0, appliedMon.spectrumPeakTrigger.thresholdDbfs, 0.5)

        val customBark = AcousticTriggerConfig(
            responseMode = TriggerResponseMode.AUDIBLE_DETERRENT,
            highFreqHz = 17_200,
            responseDurationMs = 7_000,
            maxVolumePercent = 52
        )
        val appliedBark = rec.triggerPlan.applyToTrigger(customBark, preserveManualReactionTuning = true)
        assertEquals(TriggerResponseMode.AUDIBLE_DETERRENT, appliedBark.responseMode)
        assertEquals(7_000, appliedBark.responseDurationMs)
        assertEquals(52, appliedBark.maxVolumePercent)
        assertEquals(-32.0, appliedBark.thresholdDbfs, 0.5)
    }

    @Test
    fun maxShieldAdaptsAllTriggersAndUsQualificationSafelyWithoutScreenHijack() {
        val cfg = AutoProfileConfig(
            enabled = true,
            autoAdaptTriggers = true,
            adaptUltrasonicQualification = true,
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
        assertEquals(SurveillanceReactionAction.MASKING_WHITE_NOISE, rec.triggerPlan.ultrasonicAction)
        assertEquals(SurveillanceReactionAction.MASKING_SPEECH_NOISE, rec.triggerPlan.peakAction)
        assertEquals(AudioCaptureSourcePreference.MIC_BOOSTED, rec.triggerPlan.recommendedMicSource)
        assertNotEquals(SurveillanceReactionAction.OPEN_AIRPLANE_MODE, rec.triggerPlan.ultrasonicAction)
        assertNotEquals(SurveillanceReactionAction.OPEN_AIRPLANE_MODE, rec.triggerPlan.peakAction)
        assertTrue(rec.triggerPlan.usbMonitorEnabled && rec.triggerPlan.usbAlertOnDataChannel)

        val mon = rec.triggerPlan.applyToMonitor(BackgroundMonitorConfig.Defaults)
        assertEquals(SurveillanceReactionAction.MASKING_WHITE_NOISE, mon.ultrasonicTrigger.reaction.action)
        assertEquals(5, mon.ultrasonicTrigger.cooldownSeconds)
        assertEquals(AudioCaptureSourcePreference.MIC_BOOSTED, mon.micCaptureSource)
        assertEquals(12.0, mon.ultrasonicTrigger.minSnrDb, 0.1)
        assertEquals(-30.0, mon.spectrumPeakTrigger.thresholdDbfs, 0.5)

        val trig = rec.triggerPlan.applyToTrigger(AcousticTriggerConfig())
        assertEquals(2, trig.minBurstsInWindow)

        val usb = rec.triggerPlan.applyToUsb(UsbSecurityConfig(monitorEnabled = false, alertOnDataChannel = false))
        assertTrue(usb.monitorEnabled && usb.alertOnDataChannel)
    }

    @Test
    fun trustedWifiZonesRecognizeHomeAndOfficeWithoutStoringPlaintext() {
        val homeHash = TrustedWifiFingerprint.compute("\"MyHomeNet\"", "AA:BB:CC:11:22:33")
        val officeHash = TrustedWifiFingerprint.compute("CorpWiFi-5G", "11:22:33:AA:BB:CC")
        assertNotNull(homeHash)
        assertNotNull(officeHash)
        assertFalse(homeHash!!.contains("MyHomeNet", ignoreCase = true))
        assertFalse(homeHash.contains("aa:bb:cc", ignoreCase = true))
        assertNull(TrustedWifiFingerprint.compute("<unknown ssid>", "02:00:00:00:00:00"))

        val zones = listOf(
            TrustedWifiEntry(homeHash, TrustedWifiZone.HOME),
            TrustedWifiEntry(officeHash!!, TrustedWifiZone.OFFICE)
        )
        val restoredZones = TrustedWifiEntry.deserialize(TrustedWifiEntry.serialize(zones))
        assertEquals(zones, restoredZones)

        // Zero-Trust Wi-Fi is ON by default: never trusts any Wi-Fi, keeps strict blacklist (1 miss) and ignores zone hints
        val zeroTrustCfg = AutoProfileConfig(
            enabled = true,
            trustedWifiZones = restoredZones
        )
        assertTrue(zeroTrustCfg.zeroTrustWifi)
        val zeroTrustRec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                connectedWifiHash = homeHash,
                ambientDbfs = -56.0,
                hourOfDay24 = 14
            ),
            config = zeroTrustCfg
        )
        assertNull(zeroTrustRec.matchedTrustedWifiZone)
        assertEquals(1, zeroTrustRec.calibratedProfile.blacklistMinMisses)
        assertTrue(zeroTrustRec.reasonEn.contains("Zero-Trust"))

        // Explicit opt-out (zeroTrustWifi = false) enables optional acoustic room hints
        val cfg = AutoProfileConfig(
            enabled = true,
            zeroTrustWifi = false,
            trustedWifiZones = restoredZones
        )
        // Even with noisy daytime ambient, Trusted HOME Wi-Fi stays INDOOR instead of flipping to OFFICE
        val atHome = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                connectedWifiHash = homeHash,
                ambientDbfs = -36.0,
                hourOfDay24 = 14
            ),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.INDOOR.id, atHome.baseProfile.id)
        assertEquals(TrustedWifiZone.HOME, atHome.matchedTrustedWifiZone)

        // Quiet room on Trusted OFFICE Wi-Fi chooses OFFICE
        val atOffice = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = true,
                connectedWifiHash = officeHash,
                ambientDbfs = -60.0,
                hourOfDay24 = 11
            ),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.OFFICE.id, atOffice.baseProfile.id)
        assertEquals(TrustedWifiZone.OFFICE, atOffice.matchedTrustedWifiZone)
    }

    @Test
    fun customNightHoursNightMaskingAndTemporaryPauseWorkPredictably() {
        val now = 20_000_000L
        val nightCfg = AutoProfileConfig(
            enabled = true,
            respectNightQuietHours = true,
            nightStartHour = 21,
            nightEndHour = 6,
            nightReactionMode = AutoNightReactionMode.QUIET_MASKING,
            preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.WHITE_NOISE
        )
        assertTrue(nightCfg.isWithinNightHours(21))
        assertTrue(nightCfg.isWithinNightHours(5))
        assertFalse(nightCfg.isWithinNightHours(6))
        assertFalse(nightCfg.isWithinNightHours(20))

        val nightRec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -58.0, hourOfDay24 = 22),
            config = nightCfg,
            nowEpochMs = now
        )
        assertEquals(AppEnvironmentProfileCatalog.STEALTH.id, nightRec.baseProfile.id)
        assertEquals(SurveillanceReactionAction.MASKING_WHITE_NOISE, nightRec.triggerPlan.ultrasonicAction)
        assertEquals(35, nightRec.triggerPlan.ultrasonicVolumePercent)

        val pausedCfg = nightCfg.copy(pausedUntilEpochMs = now + 30 * 60_000L)
        assertTrue(pausedCfg.isPaused(now))
        assertEquals(30, pausedCfg.remainingPauseMinutes(now))
        val pausedRec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = false, liveUltrasonicDetected = true, hourOfDay24 = 14),
            config = pausedCfg,
            nowEpochMs = now
        )
        assertTrue(pausedRec.pausedActive)
        assertTrue(pausedRec.cooldownActive)
    }

    @Test
    fun cellTimelineWindowCounterIgnoresOldEntriesAndPureSignalJitter() {
        val now = 100_000_000L
        val entries = listOf(
            // Old handover (30 min ago) -> ignored
            CellTimelineEntry(now - 30 * 60_000L, "LTE", "001", "01", 10L, 100L, 100, "B3", -90, null, listOf(CellChangeField.CELL_ID)),
            // Initial snapshot inside window -> ignored
            CellTimelineEntry(now - 10 * 60_000L, "LTE", "001", "01", 10L, 101L, 100, "B3", -88, null, listOf(CellChangeField.INITIAL)),
            // Pure signal jitter inside window -> ignored
            CellTimelineEntry(now - 8 * 60_000L, "LTE", "001", "01", 10L, 101L, 100, "B3", -75, 13, listOf(CellChangeField.SIGNAL_STEP)),
            // Two real handovers inside 15-min window -> counted
            CellTimelineEntry(now - 5 * 60_000L, "LTE", "001", "01", 10L, 102L, 100, "B3", -80, -5, listOf(CellChangeField.CELL_ID)),
            CellTimelineEntry(now - 1 * 60_000L, "NR", "001", "01", 11L, 202L, 620000, "n78", -82, -2, listOf(CellChangeField.RADIO_TECH, CellChangeField.CELL_ID))
        )
        assertEquals(2, CellTimelineWindowCounter.countRecentHandovers(entries, now))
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
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -54.0, hourOfDay24 = 14),
            config = cfg,
            nowEpochMs = now
        )
        assertFalse(rec.cooldownActive)
        assertEquals(-42.0, rec.calibratedThresholdDbfs, 0.5)
        assertEquals(-54.0, requireNotNull(rec.observedAmbientDbfs), 0.1)
    }

    @Test
    fun autoProfileNeverOverwritesUserDisabledNotificationSettings() {
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -55.0, hourOfDay24 = 15),
            config = AutoProfileConfig(enabled = true, autoAdaptTriggers = true)
        )
        val userMon = BackgroundMonitorConfig.Defaults.copy(
            notificationsEnabled = false,
            cameraAlertsNotify = false,
            cellAlertsNotify = false,
            alertPopupMode = AlertPopupMode.ALWAYS_HEADS_UP,
            ultrasonicTrigger = UltrasonicTriggerConfig(notifyOnTrigger = false),
            spectrumPeakTrigger = SpectrumPeakTriggerConfig(notifyOnTrigger = false)
        )
        val afterProfile = rec.calibratedProfile.applyToMonitor(userMon, preserveNotificationPrefs = true)
        val afterPlan = rec.triggerPlan.applyToMonitor(afterProfile)
        assertFalse(afterPlan.notificationsEnabled)
        assertFalse(afterPlan.cameraAlertsNotify)
        assertFalse(afterPlan.cellAlertsNotify)
        assertEquals(AlertPopupMode.ALWAYS_HEADS_UP, afterPlan.alertPopupMode)
        assertFalse(afterPlan.ultrasonicTrigger.notifyOnTrigger)
        assertFalse(afterPlan.spectrumPeakTrigger.notifyOnTrigger)

        val userTrig = AcousticTriggerConfig(notifyOnTrigger = false)
        val afterTrig = rec.triggerPlan.applyToTrigger(userTrig, preserveManualReactionTuning = false)
        assertFalse(afterTrig.notifyOnTrigger)
        val afterTrigPreserved = rec.triggerPlan.applyToTrigger(userTrig, preserveManualReactionTuning = true)
        assertFalse(afterTrigPreserved.notifyOnTrigger)
    }
}
