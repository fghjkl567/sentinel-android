package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsAndResetIntegrationTest {

    @Test
    fun monitorConfigStorePersistsAllThreeIndependentTriggersAndStartupPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MonitorConfigStore(context)

        // Fresh default enables auto-start spectrum & background monitoring out of the box
        val defaults = store.loadMonitor()
        assertTrue(defaults.autoStartSpectrumOnMicGrant)
        assertTrue(defaults.backgroundMonitoringEnabled)
        assertEquals(15, defaults.spectrumJournalIntervalSeconds)

        val customMonitor = BackgroundMonitorConfig(
            autoStartSpectrumOnMicGrant = false,
            backgroundMonitoringEnabled = false,
            spectrumJournalIntervalSeconds = 300,
            notificationsEnabled = false,
            cameraAlertsNotify = false,
            cellAlertsNotify = false,
            alertPopupMode = AlertPopupMode.SILENT_SHADE_ONLY,
            alertAirplaneShortcut = false,
            alertMusicShortcut = false,
            onlineMapTilesEnabled = false,
            startupPermissions = StartupPermissionConfig(
                promptOnStartup = true,
                delaySeconds = 180,
                rememberChoice = true
            ),
            ultrasonicTrigger = UltrasonicTriggerConfig(
                enabled = true,
                notifyOnTrigger = false,
                cooldownSeconds = 0,
                reaction = SurveillanceReactionConfig(
                    action = SurveillanceReactionAction.EXTERNAL_MEDIA_APP,
                    mediaTarget = ExternalMediaTarget.YANDEX_MUSIC,
                    focusMediaApp = true,
                    hfWaveform = HfWaveformMode.PULSED_BURST,
                    highFreqHz = 19_500,
                    durationSeconds = 0, // Continuous (∞)
                    maxVolumePercent = 70
                ),
                minConsecutiveFrames = 5,
                minSnrDb = 18.0,
                minPeakDbfs = -65.0,
                ignoreSteadyElectronicsHum = false
            ),
            spectrumPeakTrigger = SpectrumPeakTriggerConfig(
                enabled = false,
                notifyOnTrigger = false,
                thresholdDbfs = -18.0,
                cooldownSeconds = 1_800,
                reaction = SurveillanceReactionConfig(
                    action = SurveillanceReactionAction.MASKING_PINK_NOISE,
                    durationSeconds = 1_800,
                    maxVolumePercent = 50
                )
            ),
            monitorBarkTrigger = true,
            micCaptureSource = AudioCaptureSourcePreference.MIC_BOOSTED
        )
        store.saveMonitor(customMonitor)
        assertEquals(customMonitor, MonitorConfigStore(context).loadMonitor())

        val resetMonitor = store.resetMonitor()
        assertEquals(BackgroundMonitorConfig.Defaults, resetMonitor)
        assertEquals(BackgroundMonitorConfig.Defaults, MonitorConfigStore(context).loadMonitor())

        val customTrigger = AcousticTriggerConfig(
            thresholdDbfs = -30.0,
            minBurstsInWindow = 3,
            cooldownSeconds = 0,
            notifyOnTrigger = false,
            responseMode = TriggerResponseMode.EXTERNAL_MEDIA_APP,
            hfWaveform = HfWaveformMode.FREQUENCY_SWEEP,
            highFreqHz = 19_000,
            responseDurationMs = 0, // Continuous (∞)
            maxVolumePercent = 65,
            mediaTarget = ExternalMediaTarget.SPOTIFY,
            focusMediaApp = true
        )
        store.saveTrigger(customTrigger)
        assertEquals(customTrigger, MonitorConfigStore(context).loadTrigger())

        val resetTrigger = store.resetTrigger()
        assertEquals(AcousticTriggerConfig.Defaults, resetTrigger)
        assertEquals(AcousticTriggerConfig.Defaults, MonitorConfigStore(context).loadTrigger())
    }

    @Test
    fun eventLoggerClearEntriesEmptiesJournalWithoutDestroyingVaultKeys() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keys = SoftwareKeys()
        val logger = EventLogger(context, keys)
        logger.append("AUDIO", "Start")
        logger.append("CELL", "LTE snapshot")
        assertEquals(2, logger.snapshot().size)

        logger.clearEntries()
        assertTrue(logger.snapshot().isEmpty())

        // Vault remains completely usable and key was NOT destroyed
        logger.append("NETWORK", "After clear")
        val after = EventLogger(context, keys).snapshot()
        assertEquals(1, after.size)
        assertEquals("NETWORK", after[0].category)
        assertEquals("After clear", after[0].message)
    }

    @Test
    fun moduleStoreResetRestoresAllModulesAndAutoRegion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ModuleConfigStore(context)
        store.setRegionPreference("TR")
        assertEquals("TR", store.load().regionPreference)
        store.disableAll()
        assertEquals(0, store.load().activeCount)

        val reset = store.resetDefaults()
        assertEquals(12, reset.activeCount)
        assertEquals(ModuleConfig.REGION_AUTO, reset.regionPreference)
        assertEquals(reset, ModuleConfigStore(context).load())
    }

    @Test
    fun viewModelsSupportDropdownSelectorsAndResetDefaults() {
        val maskingVm = AudioMaskingViewModel { _, _, _ -> }
        maskingVm.selectPreset(MaskingPreset.NIGHT_SOFT)
        assertEquals(MaskingPreset.NIGHT_SOFT, maskingVm.uiState.value.preset)
        assertEquals(MaskingNoiseProfile.WHITE, maskingVm.uiState.value.profile)
        maskingVm.addTracks(listOf(MaskingTrackRef("content://track/1", "ambient.mp3")))
        assertEquals(1, maskingVm.uiState.value.tracks.size)
        maskingVm.resetDefaults(isRussian = true)
        assertEquals(MaskingPreset.OFFICE_VOICE, maskingVm.uiState.value.preset)
        assertTrue(maskingVm.uiState.value.tracks.isEmpty())

        val mapVm = MapLayerViewModel(fetchSingleFix = { null })
        assertEquals(MapProvider.OPEN_STREET_MAP, mapVm.uiState.value.provider)
        mapVm.selectProvider(MapProvider.YANDEX_MAPS)
        assertEquals(MapProvider.YANDEX_MAPS, mapVm.uiState.value.provider)
        mapVm.selectProvider(MapProvider.GOOGLE_MAPS)
        assertEquals(MapProvider.GOOGLE_MAPS, mapVm.uiState.value.provider)
        mapVm.setShowDangerousTowers(false)
        assertFalse(mapVm.uiState.value.filters.showDangerousTowers)
        mapVm.resetDefaults(isRussian = true)
        assertEquals(MapProvider.OPEN_STREET_MAP, mapVm.uiState.value.provider)
        assertTrue(mapVm.uiState.value.filters.showDangerousTowers)
        assertTrue(mapVm.uiState.value.allPins.isEmpty())

        val acousticVm = AcousticViewModel(captureAudio = { _ -> })
        acousticVm.onThresholdChanged(-15f)
        acousticVm.cycleFftWindow()
        acousticVm.resetSettings(isRussian = true)
        assertEquals(-30f, acousticVm.uiState.value.thresholdDbfs)
        assertEquals(FftWindowFunction.HANN, acousticVm.uiState.value.fftWindow)
    }

    @Test
    fun systemMediaTargetIsAlwaysAvailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(TriggerActionExecutor.isTargetAvailable(context, ExternalMediaTarget.SYSTEM_MEDIA))
    }

    @Test
    fun appPermissionAuditInspectorPersistsAndClearsTrustedAllowlist() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppPermissionAuditInspector.clearTrusted(context)
        assertTrue(AppPermissionAuditInspector.loadTrusted(context).isEmpty())

        val afterTrust = AppPermissionAuditInspector.trustPackage(context, "com.example.trusted")
        assertTrue("com.example.trusted" in afterTrust)
        assertTrue("com.example.trusted" in AppPermissionAuditInspector.loadTrusted(context))

        val afterClear = AppPermissionAuditInspector.clearTrusted(context)
        assertTrue(afterClear.isEmpty())
    }

    @Test
    fun cardOrderStorePersistsCustomOrdersInlineFlagAndResetsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CardOrderStore(context)
        store.resetDefaults()

        val custom = CardOrderConfig.Defaults
            .moveUp(ReorderableTab.OVERVIEW, "map")
            .moveDown(ReorderableTab.NETWORK, "map")
            .copy(showInlineReorderButtons = true)
        store.save(custom)

        val reloaded = CardOrderStore(context).load()
        assertTrue(reloaded.showInlineReorderButtons)
        assertEquals(listOf("traffic_light", "map", "spectrum", "tiles"), reloaded.forTab(ReorderableTab.OVERVIEW))
        assertEquals("cellular", reloaded.forTab(ReorderableTab.NETWORK).first())

        val reset = store.resetDefaults()
        assertEquals(CardOrderConfig.Defaults, reset)
        assertEquals(CardOrderConfig.Defaults, CardOrderStore(context).load())
    }

    @Test
    fun journalCategoryFilterMatchesStrictEventTypesIncludingBeaconMapAndReport() {
        assertTrue(JournalCategoryFilter.ALL.matchesCategory("BEACON"))
        assertTrue(JournalCategoryFilter.BEACON.matchesCategory("BEACON"))
        assertFalse(JournalCategoryFilter.BEACON.matchesCategory("AUDIO"))
        assertTrue(JournalCategoryFilter.MAP.matchesCategory("MAP"))
        assertTrue(JournalCategoryFilter.EXPORT.matchesCategory("EXPORT"))
        assertTrue(JournalCategoryFilter.EXPORT.matchesCategory("REPORT"))
        assertFalse(JournalCategoryFilter.NETWORK.matchesCategory("AUDIO"))
        assertEquals(JournalCategoryFilter.CELLULAR, JournalCategoryFilter.fromCategory("CELL"))
        assertEquals(JournalCategoryFilter.EXPORT, JournalCategoryFilter.fromCategory("REPORT"))
        assertEquals(JournalCategoryFilter.MAP, JournalCategoryFilter.fromCategory("MAP"))
    }

    @Test
    fun monitorConfigStorePersistsRandomizedRangeTimingsAndSpecialZeroModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MonitorConfigStore(context)

        val randomRangeSec = FlexibleTimingSpec(TimingMode.RANDOM_RANGE, TimingUnit.SECONDS, fixedValue = 7, minValue = 3, maxValue = 10)
        val randomRangeMin = FlexibleTimingSpec(TimingMode.RANDOM_RANGE, TimingUnit.MINUTES, fixedValue = 5, minValue = 2, maxValue = 15)
        val infiniteSpec = FlexibleTimingSpec(TimingMode.SPECIAL_ZERO, TimingUnit.SECONDS, fixedValue = 10, minValue = 3, maxValue = 10)

        val customMonitor = BackgroundMonitorConfig.Defaults
            .withSpectrumJournalTiming(randomRangeSec)
            .copy(
                startupPermissions = StartupPermissionConfig.Defaults.withDelayTiming(
                    FlexibleTimingSpec(TimingMode.FIXED, TimingUnit.SECONDS, fixedValue = 7)
                ),
                ultrasonicTrigger = UltrasonicTriggerConfig.Defaults
                    .withCooldownTiming(randomRangeMin)
                    .copy(reaction = SurveillanceReactionConfig.Defaults.withDurationTiming(infiniteSpec)),
                spectrumPeakTrigger = SpectrumPeakTriggerConfig.Defaults
                    .withCooldownTiming(randomRangeSec)
                    .copy(reaction = SurveillanceReactionConfig.Defaults.withDurationTiming(randomRangeMin))
            )
        store.saveMonitor(customMonitor)
        val loadedMonitor = MonitorConfigStore(context).loadMonitor()
        assertEquals(randomRangeSec, loadedMonitor.spectrumJournalTiming)
        assertEquals(7, loadedMonitor.startupPermissions.delayTiming.safeFixed)
        assertEquals(randomRangeMin, loadedMonitor.ultrasonicTrigger.cooldownTiming)
        assertTrue(loadedMonitor.ultrasonicTrigger.reaction.durationTiming.isSpecialZero)
        assertEquals(randomRangeMin, loadedMonitor.spectrumPeakTrigger.reaction.durationTiming)

        val customTrigger = AcousticTriggerConfig.Defaults
            .withCooldownTiming(randomRangeSec)
            .withDurationTiming(randomRangeMin)
            .copy(minBurstsInWindow = 8, highFreqHz = 17_300)
        store.saveTrigger(customTrigger)
        val loadedTrigger = MonitorConfigStore(context).loadTrigger()
        assertEquals(randomRangeSec, loadedTrigger.cooldownTiming)
        assertEquals(randomRangeMin, loadedTrigger.durationTiming)
        assertEquals(8, loadedTrigger.safeBursts)
        assertEquals(17_300, loadedTrigger.safeHighFreqHz)

        store.resetMonitor()
        store.resetTrigger()
    }
}
