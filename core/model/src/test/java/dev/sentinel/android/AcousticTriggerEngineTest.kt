package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticTriggerEngineTest {

    @Test
    fun barkDetectorFiresAfterConfiguredBurstsAndHonorsCooldown() {
        val detector = BarkBurstDetector(minBurstSeparationMs = 150L)
        val config = AcousticTriggerConfig(
            thresholdDbfs = -25.0,
            minBurstsInWindow = 2,
            burstWindowMs = 3_000L,
            cooldownSeconds = 5,
            responseMode = TriggerResponseMode.HIGH_FREQ_TONE,
            highFreqHz = 18_500
        )

        val sr = 48_000
        val barkPcm = ShortArray(4096) { i ->
            (10_000.0 * sin(2.0 * PI * 900.0 * i / sr)).roundToInt().toShort()
        }
        val barkSpec = SpectrumAnalyzer.analyzeFrame(barkPcm, sr).normalized

        assertNull(detector.processFrame(-50.0, barkSpec, 1_000L, config))
        assertNull(detector.processFrame(-18.0, barkSpec, 1_100L, config))
        assertNull(detector.processFrame(-48.0, barkSpec, 1_300L, config))

        val event = detector.processFrame(-16.0, barkSpec, 1_600L, config)
        assertNotNull(event)
        assertEquals(2, event!!.burstCount)
        assertEquals(TriggerResponseMode.HIGH_FREQ_TONE, event.responseMode)

        // Cooldown suppresses re-triggering
        assertNull(detector.processFrame(-50.0, barkSpec, 2_000L, config))
        assertNull(detector.processFrame(-15.0, barkSpec, 2_300L, config))
        assertNull(detector.processFrame(-50.0, barkSpec, 2_600L, config))
        assertNull(detector.processFrame(-15.0, barkSpec, 3_000L, config))

        // After cooldown elapses, fires again
        assertNull(detector.processFrame(-50.0, barkSpec, 7_000L, config))
        assertNull(detector.processFrame(-17.0, barkSpec, 7_200L, config))
        assertNull(detector.processFrame(-50.0, barkSpec, 7_400L, config))
        assertNotNull(detector.processFrame(-17.0, barkSpec, 7_700L, config))
    }

    @Test
    fun barkDetectorIgnoresOutOfBandHighPitchTones() {
        val detector = BarkBurstDetector(minBurstSeparationMs = 150L)
        val config = AcousticTriggerConfig(thresholdDbfs = -25.0, minBurstsInWindow = 2)
        val sr = 48_000
        val highPcm = ShortArray(4096) { i ->
            (10_000.0 * sin(2.0 * PI * 6_500.0 * i / sr)).roundToInt().toShort()
        }
        val highSpec = SpectrumAnalyzer.analyzeFrame(highPcm, sr).normalized

        assertNull(detector.processFrame(-50.0, highSpec, 100L, config))
        assertNull(detector.processFrame(-14.0, highSpec, 300L, config))
        assertNull(detector.processFrame(-50.0, highSpec, 600L, config))
        assertNull(detector.processFrame(-14.0, highSpec, 900L, config))
    }

    @Test
    fun toneSynthesizerSupportsAllWaveformsPinkNoiseAndSafetyCaps() {
        val sr = 48_000
        val buf = ShortArray(sr / 2)

        TriggerToneSynthesizer.fillPcm16(buf, sr, TriggerResponseMode.NOTIFY_ONLY, 18_000, 0.5f)
        assertEquals(0.0, TriggerToneSynthesizer.peakNormalizedAmplitude(buf), 1e-6)

        TriggerToneSynthesizer.fillPcm16(buf, sr, TriggerResponseMode.EXTERNAL_MEDIA_APP, 18_000, 0.5f)
        assertEquals(0.0, TriggerToneSynthesizer.peakNormalizedAmplitude(buf), 1e-6)

        for (waveform in HfWaveformMode.entries) {
            TriggerToneSynthesizer.fillPcm16(buf, sr, TriggerResponseMode.HIGH_FREQ_TONE, 19_000, 0.5f, waveform)
            val peak = TriggerToneSynthesizer.peakNormalizedAmplitude(buf)
            assertTrue("Expected HF waveform $waveform peak in 0.40..0.55, got $peak", peak in 0.40..0.55)
        }

        TriggerToneSynthesizer.fillPcm16(buf, sr, TriggerResponseMode.MASKING_PINK_NOISE, 18_000, 0.5f)
        assertTrue(TriggerToneSynthesizer.rmsNormalized(buf) > 0.01)

        TriggerToneSynthesizer.fillPcm16(buf, sr, TriggerResponseMode.AUDIBLE_DETERRENT, 18_000, 1.5f)
        val capped = TriggerToneSynthesizer.peakNormalizedAmplitude(buf)
        assertTrue("Expected cap <= 0.86, got $capped", capped <= 0.86 && capped >= 0.75)
    }

    @Test
    fun surveillanceReactionAndMediaCatalogAndJournalFiltersWork() {
        assertEquals(6, ExternalMediaTarget.entries.size)
        assertTrue(ExternalMediaTarget.SPOTIFY.packageCandidates.contains("com.spotify.music"))
        assertTrue(ExternalMediaTarget.YANDEX_MUSIC.packageCandidates.contains("ru.yandex.music"))
        assertTrue(ExternalMediaTarget.MTS_MUSIC.packageCandidates.isNotEmpty())
        assertTrue(ExternalMediaTarget.VK_MUSIC.packageCandidates.isNotEmpty())
        assertTrue(ExternalMediaTarget.FM_RADIO.packageCandidates.isNotEmpty())

        val cfg = SurveillanceReactionConfig.Defaults
        assertEquals(SurveillanceReactionAction.OPEN_AIRPLANE_MODE, cfg.action)
        assertTrue(cfg.cycleHighFreqHz().safeHighFreqHz in 14_000..20_000)
        assertTrue(cfg.cycleDurationSeconds().durationSeconds in SurveillanceReactionConfig.DURATION_OPTIONS_SEC)
        assertTrue(SurveillanceReactionConfig(durationSeconds = 0).isContinuousDuration)
        assertEquals(0, SurveillanceReactionConfig(durationSeconds = 0).safeDurationMs)
        assertEquals("Бесконечно (∞ до Стоп)", SurveillanceReactionConfig.formatDurationOption(0, isRussian = true))
        assertEquals("30 min", SurveillanceReactionConfig.formatDurationOption(1_800, isRussian = false))
        assertEquals("1 h", SurveillanceReactionConfig.formatDurationOption(3_600, isRussian = false))

        // Alert popup mode & global/per-trigger notification switches
        assertTrue(BackgroundMonitorConfig.Defaults.shouldPostAlert(true))
        assertFalse(BackgroundMonitorConfig.Defaults.shouldPostAlert(false))
        assertFalse(BackgroundMonitorConfig(notificationsEnabled = false).shouldPostAlert(true))
        assertFalse(BackgroundMonitorConfig.Defaults.shouldShowHeadsUp(appInForeground = true))
        assertTrue(BackgroundMonitorConfig.Defaults.shouldShowHeadsUp(appInForeground = false))
        assertTrue(BackgroundMonitorConfig(alertPopupMode = AlertPopupMode.ALWAYS_HEADS_UP).shouldShowHeadsUp(appInForeground = true))
        assertFalse(BackgroundMonitorConfig(alertPopupMode = AlertPopupMode.SILENT_SHADE_ONLY).shouldShowHeadsUp(appInForeground = false))

        // Streaming chunk synthesizer maintains continuous phase across chunks
        val chunkBuf = ShortArray(1_024)
        val p1 = TriggerToneSynthesizer.fillChunkPcm16(
            out = chunkBuf, count = 1_024, sampleRateHz = 48_000,
            mode = TriggerResponseMode.HIGH_FREQ_TONE, highFreqHz = 18_500,
            volumeFraction = 0.5f, waveform = HfWaveformMode.FREQUENCY_SWEEP,
            startPhase = 0.0, startSampleIndex = 0L
        )
        val p2 = TriggerToneSynthesizer.fillChunkPcm16(
            out = chunkBuf, count = 1_024, sampleRateHz = 48_000,
            mode = TriggerResponseMode.HIGH_FREQ_TONE, highFreqHz = 18_500,
            volumeFraction = 0.5f, waveform = HfWaveformMode.FREQUENCY_SWEEP,
            startPhase = p1, startSampleIndex = 1_024L
        )
        assertTrue(p1 >= 0.0 && p2 >= 0.0 && TriggerToneSynthesizer.rmsNormalized(chunkBuf) > 0.1)

        assertTrue(JournalCategoryFilter.ALL.matches("2026-12-24 [AUDIO] started"))
        assertTrue(JournalCategoryFilter.AUDIO.matches("2026-12-24 [AUDIO] started"))
        assertTrue(JournalCategoryFilter.SPECTRUM.matches("2026-12-24 [SPECTRUM] -41.0 dBFS"))
        assertFalse(JournalCategoryFilter.NETWORK.matches("2026-12-24 [AUDIO] started"))
        assertTrue(JournalCategoryFilter.CELLULAR.matches("2026-12-24 [CELL] LTE"))

        val specInsight = JournalEventInspector.inspect("SPECTRUM", "-41.0 dBFS · пик 1.2 кГц (фон)", isRussian = true)
        assertEquals("acoustic", specInsight.targetSection)
        assertTrue(specInsight.title.contains("спектра", ignoreCase = true))

        val tracker = SpectrumHistoryTracker(maxEntries = 4)
        val o1 = tracker.observe(1_000L, -50.0, 1_000.0, ultrasonicDetected = false, background = true)
        assertEquals(1, o1.history.size)
        assertTrue(o1.journalEntryToLog != null)
        // Throttled 500ms later with same level
        val o2 = tracker.observe(1_500L, -49.5, 1_000.0, ultrasonicDetected = false, background = true)
        assertEquals(1, o2.history.size)
        assertEquals(null, o2.journalEntryToLog)
        // Immediate emission on ultrasonic detection
        val o3 = tracker.observe(2_000L, -40.0, 19_000.0, ultrasonicDetected = true, background = true)
        assertEquals(2, o3.history.size)
        assertTrue(o3.journalEntryToLog != null)
        assertTrue(o3.journalEntryToLog!!.toJournalMessage(true).contains("ВЧ/УЗ!"))

        val pcm1k = ShortArray(4_096) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 1_000.0 * i / 48_000.0) * 0.4 * Short.MAX_VALUE).toInt().toShort()
        }
        val dominant = SpectrumHistoryTracker.dominantFrequencyHz(SpectrumAnalyzer.analyzeFrame(pcm1k, 48_000).normalized)
        assertTrue(dominant != null && abs(dominant - 1_000.0) < 30.0)

        val usInsight = JournalEventInspector.inspect("BEACON", "ВЧ-пик 18.5 кГц", isRussian = true)
        assertEquals("acoustic", usInsight.targetSection)
        assertTrue(usInsight.explanation.isNotBlank())
        val cellInsight = JournalEventInspector.inspect("CELL", "LTE serving", isRussian = false)
        assertEquals("cellular", cellInsight.targetSection)

        val startup = StartupPermissionConfig.Defaults
        assertTrue(startup.shouldPromptNow)
        assertFalse(startup.copy(rememberChoice = true).shouldPromptNow)
        assertFalse(startup.copy(promptOnStartup = false).shouldPromptNow)
    }

    @Test
    fun mapTileMathSupportsOsmGoogleYandexProjectionsAndHealthChecks() {
        val berlin = MapTileMath.latLonToTile(52.52, 13.405, 13)
        assertEquals(13, berlin.zoom)
        assertEquals(4401, berlin.x)
        assertEquals(2686, berlin.y)
        val back = MapTileMath.tileToLatLon(13, berlin.x + 0.5, berlin.y + 0.5)
        assertEquals(52.52, back.latitude, 0.05)
        assertEquals(13.405, back.longitude, 0.05)

        // Yandex EPSG:3395 ellipsoidal Mercator shifts Y slightly relative to EPSG:3857 at mid-latitudes
        val webY = MapTileMath.latLonToFractionalTile(55.7558, 37.6173, 13, ellipsoidalMercator = false).y
        val yandexY = MapTileMath.latLonToFractionalTile(55.7558, 37.6173, 13, ellipsoidalMercator = true).y
        assertTrue("Expected slight ellipsoidal Y delta for Yandex, got ${abs(webY - yandexY)}", abs(webY - yandexY) in 5.0..25.0)

        val osmChain = MapTileMath.fallbackChain(darkTheme = true, offlineOnly = false, provider = MapProvider.OPEN_STREET_MAP)
        assertEquals(MapTileSource.CARTO_DARK, osmChain[0])
        assertEquals(MapTileSource.ESRI_DARK, osmChain[1])
        assertEquals(MapTileSource.OFFLINE_CANVAS, osmChain.last())

        val googleChain = MapTileMath.fallbackChain(darkTheme = true, offlineOnly = false, provider = MapProvider.GOOGLE_MAPS)
        assertEquals(MapTileSource.GOOGLE_STANDARD, googleChain[0])
        assertTrue(googleChain.contains(MapTileSource.CARTO_DARK))

        val yandexChain = MapTileMath.fallbackChain(darkTheme = true, offlineOnly = false, provider = MapProvider.YANDEX_MAPS)
        assertEquals(MapTileSource.YANDEX_MAP, yandexChain[0])
        assertTrue(MapTileSource.YANDEX_MAP.usesEllipsoidalMercator)

        assertEquals(
            listOf(MapTileSource.OFFLINE_CANVAS),
            MapTileMath.fallbackChain(darkTheme = true, offlineOnly = true, provider = MapProvider.GOOGLE_MAPS)
        )

        assertFalse(MapTileMath.isTileSampleHealthy(256, 256, IntArray(16) { 0x00000000 }))
        assertFalse(MapTileMath.isTileSampleHealthy(256, 256, IntArray(16) { 0xFF112233.toInt() }))
        assertFalse(MapTileMath.isTileSampleHealthy(32, 32, intArrayOf(0xFF111111.toInt(), 0xFF222222.toInt())))
        assertTrue(MapTileMath.isTileSampleHealthy(256, 256, intArrayOf(0xFF101820.toInt(), 0xFF203040.toInt())))
    }

    @Test
    fun triggerCooldownGatePreventsMusicPauseTogglingAndRespectsZeroAndTimedCooldowns() {
        assertFalse(SurveillanceReactionConfig.Defaults.focusMediaApp)
        assertFalse(AcousticTriggerConfig.Defaults.focusMediaApp)
        assertTrue(AcousticTriggerConfig.COOLDOWN_OPTIONS_SEC.containsAll(listOf(0, 10, 60, 300, 1_800, 3_600)))
        assertEquals("Без паузы (по событию)", AcousticTriggerConfig.formatCooldownOption(0, isRussian = true))
        assertEquals("1 h", AcousticTriggerConfig.formatCooldownOption(3_600, isRussian = false))

        // 1. No-pause mode (cooldownMs = 0): edge-triggered, never spams continuous frames, never pauses playing music
        val zeroGate = TriggerCooldownGate(minEdgeDebounceMs = 1_500L)
        assertTrue(zeroGate.evaluate(true, nowMs = 1_000L, cooldownMs = 0L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = true))
        assertFalse(zeroGate.evaluate(true, nowMs = 3_000L, cooldownMs = 0L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = true))
        assertFalse(zeroGate.evaluate(false, nowMs = 3_500L, cooldownMs = 0L, reactionBusy = false, musicAlreadyPlaying = true, isMusicReaction = true))
        assertFalse(zeroGate.evaluate(true, nowMs = 5_000L, cooldownMs = 0L, reactionBusy = false, musicAlreadyPlaying = true, isMusicReaction = true))
        assertFalse(zeroGate.evaluate(false, nowMs = 6_000L, cooldownMs = 0L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = true))
        assertTrue(zeroGate.evaluate(true, nowMs = 7_000L, cooldownMs = 0L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = true))

        // 2. Timed cooldown mode + reaction feedback guard
        val timedGate = TriggerCooldownGate()
        assertTrue(timedGate.evaluate(true, nowMs = 10_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))
        assertFalse(timedGate.evaluate(true, nowMs = 25_000L, cooldownMs = 10_000L, reactionBusy = true, musicAlreadyPlaying = false, isMusicReaction = false))
        timedGate.onReactionFinished(nowMs = 25_000L, guardMs = 1_500L)
        assertFalse(timedGate.evaluate(true, nowMs = 26_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))
        assertTrue(timedGate.evaluate(true, nowMs = 27_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))

        // 3. Post-reaction cooldown restart prevents 30s-noise + 1.5s-silence infinite loop
        val postReactionGate = TriggerCooldownGate()
        assertTrue(postReactionGate.evaluate(true, nowMs = 10_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))
        // 30-second masking burst ends at t = 40_000 ms
        postReactionGate.onReactionFinished(nowMs = 40_000L, guardMs = 1_500L, restartCooldown = true)
        // At +2s (42_000 ms) and +9s (49_000 ms) must remain quiet until full 10s cooldown elapses after reaction end
        assertFalse(postReactionGate.evaluate(true, nowMs = 42_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))
        assertFalse(postReactionGate.evaluate(true, nowMs = 49_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))
        // At +10s (50_000 ms) may fire again
        assertTrue(postReactionGate.evaluate(true, nowMs = 50_000L, cooldownMs = 10_000L, reactionBusy = false, musicAlreadyPlaying = false, isMusicReaction = false))
    }
}
