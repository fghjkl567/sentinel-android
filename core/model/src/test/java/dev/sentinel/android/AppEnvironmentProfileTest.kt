package dev.sentinel.android

import dev.sentinel.android.cell.CellAutoVerifyConfig
import dev.sentinel.android.cell.CellBlacklistRulesConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppEnvironmentProfileTest {

    @Test
    fun builtInProfilesApplyCoordinatedSettingsForOutdoorAndOffice() {
        assertEquals(5, AppEnvironmentProfileCatalog.builtIns.size)

        val outdoorMonitor = AppEnvironmentProfileCatalog.OUTDOOR.applyToMonitor(BackgroundMonitorConfig.Defaults)
        assertTrue(outdoorMonitor.monitorBarkTrigger)
        assertEquals(-16.0, outdoorMonitor.spectrumPeakTrigger.thresholdDbfs, 0.01)

        val officeMonitor = AppEnvironmentProfileCatalog.OFFICE.applyToMonitor(BackgroundMonitorConfig.Defaults)
        val officeDiscreet = AppEnvironmentProfileCatalog.OFFICE.applyToDiscreet(DiscreetModeConfig.Defaults)
        val officeOffline = AppEnvironmentProfileCatalog.OFFICE.applyToOfflineStorage(OfflineStorageConfig.Defaults)
        val officeBl = AppEnvironmentProfileCatalog.OFFICE.applyToBlacklist(CellBlacklistRulesConfig.Defaults)
        assertFalse(officeMonitor.monitorBarkTrigger)
        assertEquals(AlertPopupMode.SILENT_SHADE_ONLY, officeMonitor.alertPopupMode)
        assertTrue(officeDiscreet.enabled)
        assertFalse(officeOffline.positioningFallback.preferGps)
        assertTrue(officeOffline.positioningFallback.allowOfflineCellTriangulation)
        assertEquals(1, officeBl.minMissesBeforeBlacklist)
    }

    @Test
    fun customProfilesRoundTripSerialization() {
        val custom = AppEnvironmentProfileCatalog.captureCustom(
            id = "custom_cafe",
            name = "Кафе / Переговоры",
            monitor = BackgroundMonitorConfig.Defaults.copy(monitorBarkTrigger = false),
            autoVerify = CellAutoVerifyConfig.Defaults.copy(verifyNeighborCells = true),
            blacklist = CellBlacklistRulesConfig.Defaults.copy(minMissesBeforeBlacklist = 1),
            offlineStorage = OfflineStorageConfig.Defaults,
            discreet = DiscreetModeConfig.Defaults.copy(enabled = true)
        )
        val raw = AppEnvironmentProfileCatalog.serializeCustom(listOf(custom))
        val restored = AppEnvironmentProfileCatalog.deserializeCustom(raw)
        assertEquals(1, restored.size)
        assertEquals("custom_cafe", restored.first().id)
        assertEquals("Кафе / Переговоры", restored.first().nameRu)
        assertTrue(restored.first().discreetModeEnabled)
        assertEquals(1, restored.first().blacklistMinMisses)
    }
}
