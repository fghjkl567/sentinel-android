package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        // Quiet secured Wi-Fi daytime -> Indoor with calibrated low threshold
        val indoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -56.0, hourOfDay24 = 14),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.INDOOR.id, indoor.baseProfile.id)
        assertEquals(-44.0, indoor.calibratedThresholdDbfs, 0.5)

        // Secured Wi-Fi with moderate daytime speech -> Office, keeping user's discreet=false untouched
        val office = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -36.0, hourOfDay24 = 11),
            config = cfg,
            currentDiscreet = DiscreetModeConfig(enabled = false)
        )
        assertEquals(AppEnvironmentProfileCatalog.OFFICE.id, office.baseProfile.id)
        assertFalse(office.calibratedProfile.discreetModeEnabled)
        assertEquals(-24.0, office.calibratedThresholdDbfs, 0.5)

        // Off Wi-Fi loud street -> Outdoor with raised threshold
        val outdoor = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = false, onCellularData = true, ambientDbfs = -24.0, hourOfDay24 = 15),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.OUTDOOR.id, outdoor.baseProfile.id)
        assertEquals(-12.0, outdoor.calibratedThresholdDbfs, 0.5)

        // Open Wi-Fi or rapid handovers -> Travel
        val travel = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, openOrUnsecuredWifi = true, recentCellChanges = 4, hourOfDay24 = 16),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.TRAVEL.id, travel.baseProfile.id)

        // Night secured Wi-Fi -> Stealth
        val night = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -60.0, hourOfDay24 = 2),
            config = cfg
        )
        assertEquals(AppEnvironmentProfileCatalog.STEALTH.id, night.baseProfile.id)
    }

    @Test
    fun respectsCooldownForSameDetectedProfile() {
        val now = 1_000_000L
        val cfg = AutoProfileConfig(
            enabled = true,
            switchCooldownMinutes = 10,
            lastAutoSwitchEpochMs = now - 60_000L,
            lastDetectedProfileId = AppEnvironmentProfileCatalog.INDOOR.id
        )
        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(onWifi = true, ambientDbfs = -58.0, hourOfDay24 = 14),
            config = cfg,
            nowEpochMs = now
        )
        assertTrue(rec.cooldownActive)
    }
}
