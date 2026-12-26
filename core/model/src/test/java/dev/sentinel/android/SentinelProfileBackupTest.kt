package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SentinelProfileBackupTest {

    @Test
    fun roundTripsCustomProfilesAutoConfigTrustedWifiAndBeaconRules() {
        val hashHome = requireNotNull(TrustedWifiFingerprint.compute("TestNet", "aa:bb:cc:dd:ee:01"))
        val customProfile = AppEnvironmentProfile(
            id = "custom_1",
            nameRu = "Дача",
            nameEn = "Дача",
            descriptionRu = "Пользовательский профиль",
            descriptionEn = "Custom profile",
            builtIn = false,
            backgroundMonitoringEnabled = true,
            ultrasonicTriggerEnabled = true,
            peakTriggerThresholdDbfs = -22.0,
            barkTriggerEnabled = true,
            alertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
            autoVerifyEachCell = true,
            verifyNeighborCells = false,
            autoBlacklistEnabled = true,
            blacklistMinMisses = 1,
            preferGps = true,
            allowOfflineCellTriangulation = true,
            discreetModeEnabled = false
        )
        val auto = AutoProfileConfig(
            enabled = true,
            applyMode = AutoProfileApplyMode.AUTO_APPLY,
            autoCalibrateNoiseThreshold = true,
            ambientRecalibrateIntervalMinutes = 10,
            autoAdaptTriggers = true,
            defenseLevel = AutoTriggerDefenseLevel.MAX_SHIELD,
            preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.PINK_NOISE,
            barkPolicy = AutoBarkPolicy.ALWAYS_ON,
            preserveManualReactionTuning = true,
            adaptUltrasonicQualification = false,
            adaptCellularAndTravelRules = true,
            keepDiscreetUntouched = false,
            respectNightQuietHours = true,
            nightStartHour = 22,
            nightEndHour = 6,
            nightReactionMode = AutoNightReactionMode.QUIET_MASKING,
            switchCooldownMinutes = 15,
            trustedWifiZones = listOf(TrustedWifiEntry(hashHome, TrustedWifiZone.HOME))
        )
        val rules = listOf(
            BeaconRule(frequencyHz = 19_200.0, toleranceHz = 150.0, action = BeaconAction.IGNORE),
            BeaconRule(frequencyHz = 18_500.0, toleranceHz = 200.0, action = BeaconAction.NOTIFY_LOG)
        )
        val payload = SentinelProfileBackupPayload(
            activeProfileId = "custom_1",
            customProfiles = listOf(customProfile),
            autoProfileConfig = auto,
            beaconRules = rules
        )

        val encoded = SentinelProfileBackupCodec.encode(payload)
        val decoded = SentinelProfileBackupCodec.decode(encoded)
        assertNotNull(decoded)
        val restored = decoded!!
        assertEquals("custom_1", restored.activeProfileId)
        assertEquals(1, restored.customProfiles.size)
        assertEquals("Дача", restored.customProfiles.first().nameRu)
        assertEquals(-22.0, restored.customProfiles.first().peakTriggerThresholdDbfs, 0.01)
        assertEquals(auto.enabled, restored.autoProfileConfig.enabled)
        assertEquals(auto.defenseLevel, restored.autoProfileConfig.defenseLevel)
        assertEquals(auto.preferredUltrasonicNoise, restored.autoProfileConfig.preferredUltrasonicNoise)
        assertEquals(auto.barkPolicy, restored.autoProfileConfig.barkPolicy)
        assertEquals(auto.preserveManualReactionTuning, restored.autoProfileConfig.preserveManualReactionTuning)
        assertEquals(auto.adaptUltrasonicQualification, restored.autoProfileConfig.adaptUltrasonicQualification)
        assertEquals(22, restored.autoProfileConfig.nightStartHour)
        assertEquals(6, restored.autoProfileConfig.nightEndHour)
        assertEquals(AutoNightReactionMode.QUIET_MASKING, restored.autoProfileConfig.nightReactionMode)
        assertEquals(auto.trustedWifiZones, restored.autoProfileConfig.trustedWifiZones)
        assertEquals(2, restored.beaconRules.size)
        assertEquals(19_200.0, restored.beaconRules[0].frequencyHz, 1.0)
        assertEquals(BeaconAction.IGNORE, restored.beaconRules[0].action)
    }

    @Test
    fun rejectsMalformedOrWrongHeaderPayload() {
        assertNull(SentinelProfileBackupCodec.decode(""))
        assertNull(SentinelProfileBackupCodec.decode("UNKNOWN_HEADER\nauto_enabled=true"))
    }
}
