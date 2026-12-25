package dev.sentinel.android

import dev.sentinel.android.cell.CellTowerKey
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTriangulationFallbackDiscreetTest {

    @Test
    fun cellTriangulationHandlesSingleTwoAndThreePlusTowersAccurately() {
        assertNull(CellTriangulationEngine.estimatePosition(emptyList()))

        val t1 = ObservedTowerAnchor(CellTowerKey("LTE", "262", "01", 1, 1), 52.5200, 13.4000, signalDbm = -68, accuracyMeters = 400, isServing = true)
        val single = CellTriangulationEngine.estimatePosition(listOf(t1))!!
        assertEquals(FallbackLocationMethod.CELL_SINGLE_TOWER, single.method)
        assertEquals(1, single.towersUsed)
        assertEquals(52.5200, single.latitude, 1e-4)

        val t2 = ObservedTowerAnchor(CellTowerKey("LTE", "262", "01", 1, 2), 52.5300, 13.4000, signalDbm = -95, accuracyMeters = 500)
        val two = CellTriangulationEngine.estimatePosition(listOf(t1, t2))!!
        assertEquals(FallbackLocationMethod.CELL_INTERPOLATION_2, two.method)
        assertEquals(2, two.towersUsed)
        // Stronger signal at t1 pulls estimate closer to t1 than midpoint 52.5250
        assertTrue(two.latitude < 52.5250)
        assertTrue(two.latitude > 52.5190)

        // 3 towers surrounding (52.5250, 13.4050) with equal signal strengths
        val a = ObservedTowerAnchor(CellTowerKey("LTE", "262", "01", 1, 11), 52.5200, 13.4000, signalDbm = -78, accuracyMeters = 300, isServing = true)
        val b = ObservedTowerAnchor(CellTowerKey("LTE", "262", "01", 1, 12), 52.5300, 13.4000, signalDbm = -78, accuracyMeters = 300)
        val c = ObservedTowerAnchor(CellTowerKey("LTE", "262", "01", 1, 13), 52.5250, 13.4150, signalDbm = -78, accuracyMeters = 300)
        val tri = CellTriangulationEngine.estimatePosition(listOf(a, b, c))!!
        assertEquals(FallbackLocationMethod.CELL_TRILATERATION_3PLUS, tri.method)
        assertEquals(3, tri.towersUsed)
        assertTrue(abs(tri.latitude - 52.5250) < 0.01)
        assertTrue(abs(tri.longitude - 13.4050) < 0.015)
        assertTrue(tri.accuracyMeters in 120..8_000)
    }

    @Test
    fun sensorFallbackEvaluatorDetectsOsMuteZeroFramesAndMagnetometerAnomaly() {
        assertTrue(SensorFallbackEvaluator.isDigitalZeroFrame(shortArrayOf(0, 0, 0, 0), 4))
        assertFalse(SensorFallbackEvaluator.isDigitalZeroFrame(shortArrayOf(0, 1, 0, 0), 4))

        val muted = SensorFallbackEvaluator.evaluate(
            SensorAvailabilitySnapshot(
                micPermissionGranted = true,
                micOsMuted = false,
                consecutiveZeroAudioFrames = 4,
                otherActiveRecordingsCount = 1,
                cameraOsDisabled = true,
                magnetometerAvailable = true,
                magneticFieldMicroTesla = 95f,
                magneticBaselineMicroTesla = 48f
            )
        )
        assertTrue(muted.micBlocked)
        assertTrue(muted.cameraBlocked)
        assertTrue(muted.fallbackRecommended)
        assertTrue(muted.emfAnomalyDetected)
        assertTrue(muted.methods.any { it.id == "audio_sessions" && it.alert })
        assertTrue(muted.methods.any { it.id == "magnetometer_emf" && it.alert })
        assertTrue(muted.methods.any { it.id == "speaker_masking" && it.active })
    }

    @Test
    fun discreetModeConfigProducesNeutralWordingAndCustomOverrides() {
        val standard = DiscreetModeConfig.Defaults
        assertEquals("Sentinel · мониторинг активен", standard.resolveOngoingTitle("Sentinel · мониторинг активен", isRussian = true))
        assertEquals("SENTINEL", standard.resolveHeaderTitle(isRussian = true))

        val audioDiscreet = DiscreetModeConfig(
            enabled = true,
            notificationPreset = DiscreetNotificationPreset.AUDIO_UTILITY,
            launcherAlias = DiscreetLauncherAlias.SOUND_EQ
        )
        val ongoingTitle = audioDiscreet.resolveOngoingTitle("Sentinel · мониторинг активен", isRussian = true)
        val alertText = audioDiscreet.resolveAlertText("Обнаружен УЗ-маяк 19 кГц!", isRussian = true)
        assertFalse(ongoingTitle.contains("Sentinel", ignoreCase = true))
        assertFalse(alertText.contains("УЗ", ignoreCase = true))
        assertEquals("Эквалайзер", audioDiscreet.resolveHeaderTitle(isRussian = true))

        val custom = DiscreetModeConfig(
            enabled = true,
            notificationPreset = DiscreetNotificationPreset.CUSTOM,
            customOngoingTitle = "Погода",
            customAlertTitle = "Обновление прогноза"
        )
        assertEquals("Погода", custom.resolveOngoingTitle("Sentinel", isRussian = true))
        assertEquals("Обновление прогноза", custom.resolveAlertTitle("Alert", isRussian = true))
    }

    @Test
    fun settingsCategoriesCoverAllSettingsCardsWithoutDuplicates() {
        val allCategoryCards = SettingsCategory.entries.flatMap { it.cardIds }
        assertEquals(allCategoryCards.size, allCategoryCards.toSet().size)
        val defaultCards = ReorderableTab.SETTINGS.defaultCardIds().toSet()
        assertEquals(defaultCards, allCategoryCards.toSet())
        assertNotNull(SettingsCategory.forCardId("cell_blacklist"))
        assertNotNull(SettingsCategory.forCardId("discreet_mode"))
        assertNotNull(SettingsCategory.forCardId("offline_storage"))
        assertNotNull(SettingsCategory.forCardId("journal_prefs"))
        assertEquals(SettingsCategory.MONITORING_AND_TRIGGERS, SettingsCategory.forCardId("trigger"))
        assertEquals(defaultCards, SettingsSearchCatalog.entries.map { it.cardId }.toSet())

        assertTrue(SettingsSearchCatalog.search("pin", isRussian = true).any { it.cardId == "privacy" })
        assertTrue(SettingsSearchCatalog.search("журнал фильтр", isRussian = true).any { it.cardId == "journal_prefs" })
        assertTrue(SettingsSearchCatalog.search("фокус карта", isRussian = true).any { it.cardId == "offline_storage" })
        assertTrue(SettingsSearchCatalog.search("фон калибровка", isRussian = true).any { it.cardId == "app_profiles" })
        assertTrue(SettingsSearchCatalog.search("уведомл фильтр", isRussian = true).any { it.cardId == "monitoring" })
        assertTrue(SettingsSearchCatalog.search("лай собак", isRussian = true).any { it.cardId == "trigger" })
    }
}
