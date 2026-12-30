package dev.sentinel.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class MonitorServiceState(
    val isRunning: Boolean = false,
    val stoppedByUser: Boolean = false,
    val lastDbfs: Double? = null,
    val latestSample: AudioDiagnostics.Sample? = null,
    val spectrumHistory: List<SpectrumHistoryEntry> = emptyList(),
    val pendingJournalEntries: List<SpectrumHistoryEntry> = emptyList(),
    val activeCameraIds: Set<String> = emptySet(),
    val cameraAlerts: Int = 0,
    val pendingCameraEvents: List<Pair<Long, String>> = emptyList(),
    val cellModerateAlerts: Int = 0,
    val pendingCellEvents: List<Pair<Long, String>> = emptyList(),
    val spectrumAlerts: Int = 0,
    val ultrasonicAlerts: Int = 0,
    val barkTriggers: Int = 0,
    val pendingTriggerEvents: List<Triple<Long, String, String>> = emptyList(),
    val lastAlertSummary: String? = null,
    val suppressedSelfAudioCount: Int = 0,
    val activeSelfAudioFilterReason: String? = null,
    val suppressedElectronicsHumCount: Int = 0,
    val suppressedIgnoredBeaconCount: Int = 0,
    val micSilencedByOtherApp: Boolean = false,
    val latestWaterfallMode: WaterfallFrameMode = WaterfallFrameMode.NORMAL,
    val maskingInterventionsCount: Int = 0,
    val quietShieldActive: Boolean = false,
    val lastAutoProfileSyncEpochMs: Long = 0L,
    val lastHfFloorDbfs: Double? = null,
    val lastBarkBandDbfs: Double? = null,
    val peakAntiSpamLiftDb: Double = 0.0,
    val barkAntiSpamLiftDb: Double = 0.0,
    val lastBgCellHandoverEpochMs: Long = 0L,
    val lastBgCellSyncEpochMs: Long = 0L,
    val lastBgObservedCellCount: Int = 0
)

/**
 * Explicit opt-in Foreground Service for continuous background acoustic monitoring
 * (spectrum threshold / ultrasonic beacon alerts + configurable bark/burst trigger)
 * with persistent notification and 1-tap Airplane Mode settings action.
 */
class SentinelMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var cellMonitorJob: Job? = null
    private var autoProfileJob: Job? = null
    private var cameraCallback: CameraManager.AvailabilityCallback? = null
    private val bgCellHandoverTimes = ArrayDeque<Long>()
    @Volatile
    private var lastBgCellAnomalyAtMs: Long = 0L
    @Volatile
    private var lastBgUltrasonicAtMs: Long = 0L
    private val barkDetector = BarkBurstDetector()
    private val beaconDetector = UltrasonicBeaconDetector()
    private val ultrasonicQualifier = UltrasonicTriggerQualificationGate()
    private val historyTracker = SpectrumHistoryTracker(maxEntries = 32)
    private val spectrumGate = TriggerCooldownGate()
    private val ultrasonicGate = TriggerCooldownGate()
    private val selfAudioGate = DeviceSelfAudioSuppressionGate()
    private val bandScratch = DoubleArray(BandNoiseExtractor.SCRATCH_CAPACITY)
    private val bandMetrics = BandNoiseExtractor.ReusableBandMetrics()
    private val peakAntiSpam = TriggerAntiSpamTracker()
    private val barkAntiSpam = TriggerAntiSpamTracker()
    private var playbackMonitor: DevicePlaybackObserver? = null
    private var rulesPrefs: android.content.SharedPreferences? = null
    private var rulesListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var monitorConfigStoreRef: MonitorConfigStore? = null
    private var monitorConfigListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null
    @Volatile
    private var cachedMonitorConfig: BackgroundMonitorConfig = BackgroundMonitorConfig.Defaults
    @Volatile
    private var cachedTriggerConfig: AcousticTriggerConfig = AcousticTriggerConfig()
    @Volatile
    private var cachedBeaconRules: List<BeaconRule> = emptyList()
    @Volatile
    private var wasMaskingActive: Boolean = false
    @Volatile
    private var wasMicSilenced: Boolean = false
    @Volatile
    private var activeReactionJob: Job? = null

    private enum class ReactionTriggerSource {
        SPECTRUM_PEAK,
        ULTRASONIC
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                _state.value = _state.value.copy(stoppedByUser = true)
                TriggerActionExecutor.stopActivePlayback()
                stopMonitoring()
                (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(ALERT_NOTIFICATION_ID)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_NOTIFICATION -> {
                if (_state.value.isRunning) {
                    val monCfg = MonitorConfigStore(applicationContext).loadMonitor()
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(ONGOING_NOTIFICATION_ID, buildOngoingNotification(_state.value.lastAlertSummary, monCfg))
                }
                return if (_state.value.isRunning) START_STICKY else START_NOT_STICKY
            }
            ACTION_TOGGLE_QUIET_SHIELD -> {
                toggleQuietShieldFromNotification()
                return if (_state.value.isRunning) START_STICKY else START_NOT_STICKY
            }
            ACTION_PLAY_MUSIC -> {
                val monCfg = MonitorConfigStore(applicationContext).loadMonitor()
                val reaction = monCfg.ultrasonicTrigger.reaction
                serviceScope.launch(Dispatchers.Default) {
                    val launched = TriggerActionExecutor.launchMediaTarget(
                        applicationContext,
                        reaction.mediaTarget,
                        focusApp = reaction.focusMediaApp
                    )
                    if (!launched) {
                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.PINK, 5_000, 0.45f)
                    }
                }
                return if (_state.value.isRunning) START_STICKY else START_NOT_STICKY
            }
        }
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            _state.value = _state.value.copy(
                isRunning = false,
                lastAlertSummary = UiText.get(this, "Для фонового мониторинга нужно разрешение микрофона.", "Microphone permission is required for background monitoring.")
            )
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannels()
        val initialCfg = MonitorConfigStore(applicationContext).loadMonitor()
        val notification = buildOngoingNotification(null, initialCfg)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    ONGOING_NOTIFICATION_ID,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
                )
            } else {
                startForeground(ONGOING_NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            _state.value = _state.value.copy(isRunning = false)
            stopSelf()
            return START_NOT_STICKY
        }
        startMonitoringLoop()
        return START_STICKY
    }

    private fun startMonitoringLoop() {
        monitorJob?.cancel()
        cellMonitorJob?.cancel()
        unregisterCameraCallback()
        activeReactionJob?.cancel()
        activeReactionJob = null
        barkDetector.reset()
        beaconDetector.reset()
        ultrasonicQualifier.resetAll()
        spectrumGate.reset()
        ultrasonicGate.reset()
        selfAudioGate.reset()
        peakAntiSpam.reset()
        barkAntiSpam.reset()
        wasMaskingActive = false
        wasMicSilenced = false
        unregisterBeaconRulesListener()
        registerBeaconRulesListener()
        playbackMonitor?.stop()
        val devicePlayback = AndroidDevicePlaybackMonitor(applicationContext) { elapsedMs, categoryMask ->
            selfAudioGate.markEvent(elapsedMs, categoryMask)
        }
        playbackMonitor = devicePlayback
        devicePlayback.start()
        val store = MonitorConfigStore(applicationContext)
        val profileStore = AppProfileStore(applicationContext)
        unregisterMonitorConfigListener()
        registerMonitorConfigListener(store)
        _state.value = _state.value.copy(
            isRunning = true,
            stoppedByUser = false,
            suppressedSelfAudioCount = 0,
            activeSelfAudioFilterReason = null,
            suppressedElectronicsHumCount = 0,
            suppressedIgnoredBeaconCount = 0,
            micSilencedByOtherApp = false,
            latestWaterfallMode = WaterfallFrameMode.NORMAL,
            maskingInterventionsCount = 0,
            quietShieldActive = profileStore.isQuietShieldOverrideActive()
        )
        registerCameraCallback(store)
        startBackgroundCellularCheck(store)
        startBackgroundAutoProfileLoop(store)
        monitorJob = serviceScope.launch {
            try {
                AudioDiagnostics.capture(
                    context = applicationContext,
                    sourcePreferenceProvider = { cachedMonitorConfig.micCaptureSource },
                    onSample = { sample ->
                        val monCfg = cachedMonitorConfig
                        val trigCfg = cachedTriggerConfig
                        val now = SystemClock.elapsedRealtime()
                        val wallNow = System.currentTimeMillis()
                        val normalizedSpec = sample.normalized
                        _latestSampleFlow.value = sample

                        val isRussian = UiText.isRussian(applicationContext)
                        val micSilencedNow = sample.isSilencedByOs
                        val enteredMicSilence = micSilencedNow && !wasMicSilenced
                        wasMicSilenced = micSilencedNow
                        if (micSilencedNow) {
                            barkDetector.reset()
                            beaconDetector.reset()
                            ultrasonicQualifier.resetStreak()
                            val curSil = _state.value
                            if (enteredMicSilence || !curSil.micSilencedByOtherApp) {
                                val nextPending = if (enteredMicSilence) {
                                    val msg = UiText.get(
                                        applicationContext,
                                        "Микрофон Sentinel заглушён системой: другое приложение перехватило запись (приходят нули)",
                                        "Sentinel microphone silenced by OS: another app took capture priority (receiving zeros)"
                                    )
                                    (curSil.pendingTriggerEvents + Triple(wallNow, "AUDIO", msg)).takeLast(16)
                                } else curSil.pendingTriggerEvents
                                _state.value = curSil.copy(
                                    isRunning = true,
                                    lastDbfs = sample.dbfs,
                                    micSilencedByOtherApp = true,
                                    pendingTriggerEvents = nextPending
                                )
                            }
                            return@capture
                        }

                        // Filter out phone system/app notifications, ringtones, calls, media & Sentinel own sounds
                        val sentinelMaskingNow = TriggerActionExecutor.playbackState.value.isPlaying
                        val enteredMasking = sentinelMaskingNow && !wasMaskingActive
                        wasMaskingActive = sentinelMaskingNow
                        val activePlaybackMask = playbackMonitor?.currentActiveMask() ?: 0
                        val selfSuppression = selfAudioGate.evaluate(
                            nowMs = now,
                            activeMask = activePlaybackMask,
                            config = monCfg.selfAudioFilter
                        )
                        if (selfSuppression.enteredSuppression || enteredMasking) {
                            barkDetector.reset()
                            beaconDetector.reset()
                            ultrasonicQualifier.resetStreak()
                        }
                        val suppressionReasonLabel = if (selfSuppression.suppress) {
                            selfSuppression.reason?.label(isRussian)
                        } else null

                        // Ultrasonic scan skipped during masking or phone notification/sound playback & reverberation tail
                        val usCfg = monCfg.ultrasonicTrigger
                        val beaconScan = if (!sentinelMaskingNow && !selfSuppression.suppress && normalizedSpec != null) {
                            beaconDetector.analyze(
                                spectrum = normalizedSpec,
                                rules = cachedBeaconRules,
                                minSnrDbOverride = usCfg.safeMinSnrDb,
                                minPeakDbfsOverride = usCfg.safeMinPeakDbfs
                            )
                        } else null
                        val usQualification = if (!sentinelMaskingNow && !selfSuppression.suppress) {
                            ultrasonicQualifier.evaluate(beaconScan, usCfg)
                        } else null
                        val ultrasonicDetected = usQualification?.qualified == true
                        if (ultrasonicDetected) {
                            lastBgUltrasonicAtMs = wallNow
                        }

                        val frameMode = when {
                            sentinelMaskingNow -> WaterfallFrameMode.MASKING_ACTIVE
                            selfSuppression.suppress -> WaterfallFrameMode.DEVICE_FILTERED
                            ultrasonicDetected -> WaterfallFrameMode.THREAT_US
                            else -> WaterfallFrameMode.NORMAL
                        }

                        val peakFreqHz = SpectrumHistoryTracker.dominantFrequencyHz(normalizedSpec)
                        // Zero-allocation per-band extraction (300..2500 Hz bark + 17.5..21.5 kHz HF floor)
                        if (!sentinelMaskingNow && !selfSuppression.suppress && normalizedSpec != null) {
                            BandNoiseExtractor.extractInto(normalizedSpec, bandScratch, bandMetrics)
                        } else {
                            bandMetrics.reset()
                        }
                        val curHfFloor = bandMetrics.hfFloorDbfs.takeIf { it.isFinite() }
                        val curHfSpread = bandMetrics.hfSpreadDb.takeIf { it.isFinite() }
                        val curBarkFloor = bandMetrics.barkBandDbfs.takeIf { it.isFinite() }
                        val curPeakLift = peakAntiSpam.evaluateLiftDb(now)
                        val curBarkLift = barkAntiSpam.evaluateLiftDb(now)

                        // Record masking start/end transitions in spectrum history & journal, while suppressing OS notification noise
                        val histObs = if (selfSuppression.suppress && !sentinelMaskingNow) {
                            null
                        } else {
                            historyTracker.observe(
                                timestampMs = wallNow,
                                dbfs = sample.dbfs,
                                peakFreqHz = peakFreqHz,
                                ultrasonicDetected = ultrasonicDetected,
                                background = true,
                                uiIntervalMs = 3_000L,
                                journalIntervalMs = monCfg.spectrumJournalTiming.resolveMillis(),
                                maskingActive = sentinelMaskingNow,
                                hfFloorDbfs = curHfFloor,
                                hfSpreadDb = curHfSpread,
                                barkBandDbfs = curBarkFloor
                            )
                        }
                        val cur = _state.value
                        val loggedEntry = histObs?.journalEntryToLog
                        val nextSuppressedHum = usQualification?.suppressedElectronicsEpisodes ?: cur.suppressedElectronicsHumCount
                        val nextSuppressedIgnored = usQualification?.suppressedIgnoredRuleEpisodes ?: cur.suppressedIgnoredBeaconCount
                        val stateChanged = histObs?.uiEntryAdded != null ||
                            loggedEntry != null ||
                            enteredMasking ||
                            cur.micSilencedByOtherApp ||
                            cur.suppressedSelfAudioCount != selfSuppression.suppressedEpisodes ||
                            cur.activeSelfAudioFilterReason != suppressionReasonLabel ||
                            cur.suppressedElectronicsHumCount != nextSuppressedHum ||
                            cur.suppressedIgnoredBeaconCount != nextSuppressedIgnored ||
                            cur.latestWaterfallMode != frameMode ||
                            cur.peakAntiSpamLiftDb != curPeakLift ||
                            cur.barkAntiSpamLiftDb != curBarkLift
                        if (stateChanged) {
                            val nextPendingJournal = if (loggedEntry != null) {
                                (cur.pendingJournalEntries + loggedEntry).takeLast(64)
                            } else {
                                cur.pendingJournalEntries
                            }
                            _state.value = cur.copy(
                                isRunning = true,
                                lastDbfs = sample.dbfs,
                                spectrumHistory = histObs?.history ?: cur.spectrumHistory,
                                pendingJournalEntries = nextPendingJournal,
                                suppressedSelfAudioCount = selfSuppression.suppressedEpisodes,
                                activeSelfAudioFilterReason = suppressionReasonLabel,
                                suppressedElectronicsHumCount = nextSuppressedHum,
                                suppressedIgnoredBeaconCount = nextSuppressedIgnored,
                                micSilencedByOtherApp = false,
                                latestWaterfallMode = frameMode,
                                maskingInterventionsCount = cur.maskingInterventionsCount + (if (enteredMasking) 1 else 0),
                                lastHfFloorDbfs = curHfFloor ?: cur.lastHfFloorDbfs,
                                lastBarkBandDbfs = curBarkFloor ?: cur.lastBarkBandDbfs,
                                peakAntiSpamLiftDb = curPeakLift,
                                barkAntiSpamLiftDb = curBarkLift
                            )
                        }

                        if (sentinelMaskingNow || selfSuppression.suppress) {
                            return@capture
                        }

                        val reactionBusy = activeReactionJob?.isActive == true
                        val musicAlreadyPlaying = TriggerActionExecutor.isMusicPlaying(applicationContext)

                        // 1. Independent Trigger #1: Broadband spectrum RMS peak
                        val peakCfg = monCfg.spectrumPeakTrigger
                        val peakDetected = peakCfg.enabled && sample.dbfs >= peakCfg.thresholdDbfs
                        if (spectrumGate.evaluateWithSpec(
                                detected = peakDetected,
                                nowMs = now,
                                cooldownTiming = peakCfg.cooldownTiming,
                                reactionBusy = reactionBusy,
                                musicAlreadyPlaying = musicAlreadyPlaying,
                                isMusicReaction = peakCfg.reaction.isMusicAction
                            )
                        ) {
                            val msg = UiText.get(
                                applicationContext,
                                "Пик спектра: ${String.format(Locale.US, "%.1f", sample.dbfs)} dBFS",
                                "Spectrum peak: ${String.format(Locale.US, "%.1f", sample.dbfs)} dBFS"
                            )
                            val nextLift = peakAntiSpam.recordFiring(now)
                            val wallNow = System.currentTimeMillis()
                            val pendingTrig = (_state.value.pendingTriggerEvents + Triple(wallNow, "TRIGGER", msg)).takeLast(16)
                            _state.value = _state.value.copy(
                                spectrumAlerts = _state.value.spectrumAlerts + 1,
                                pendingTriggerEvents = pendingTrig,
                                lastAlertSummary = msg,
                                peakAntiSpamLiftDb = nextLift
                            )
                            if (monCfg.shouldPostAlert(peakCfg.notifyOnTrigger)) {
                                postAlertNotification(msg, monCfg)
                            }
                            executeSurveillanceReactionAsync(peakCfg.reaction, ReactionTriggerSource.SPECTRUM_PEAK)
                        }

                        // 2. Independent Trigger #2: Ultrasonic / HF surveillance beacon (>= 17.5 kHz)
                        val usDetected = usCfg.enabled && ultrasonicDetected && beaconScan is BeaconScanResult.Detected
                        if (ultrasonicGate.evaluateWithSpec(
                                detected = usDetected,
                                nowMs = now,
                                cooldownTiming = usCfg.cooldownTiming,
                                reactionBusy = activeReactionJob?.isActive == true,
                                musicAlreadyPlaying = musicAlreadyPlaying,
                                isMusicReaction = usCfg.reaction.isMusicAction
                            ) && beaconScan is BeaconScanResult.Detected
                        ) {
                            val khz = String.format(Locale.US, "%.2f", beaconScan.detection.frequencyHz / 1000.0)
                            val msg = UiText.get(
                                applicationContext,
                                "ВЧ/УЗ-сигнал: $khz кГц (${String.format(Locale.US, "%.1f", beaconScan.detection.peakDbfs)} dBFS)",
                                "HF/Ultrasonic signal: $khz kHz (${String.format(Locale.US, "%.1f", beaconScan.detection.peakDbfs)} dBFS)"
                            )
                            val wallNow = System.currentTimeMillis()
                            val pendingTrig = (_state.value.pendingTriggerEvents + Triple(wallNow, "BEACON", msg)).takeLast(16)
                            _state.value = _state.value.copy(
                                ultrasonicAlerts = _state.value.ultrasonicAlerts + 1,
                                pendingTriggerEvents = pendingTrig,
                                lastAlertSummary = msg
                            )
                            if (monCfg.shouldPostAlert(usCfg.notifyOnTrigger)) {
                                postAlertNotification(msg, monCfg)
                            }
                            executeSurveillanceReactionAsync(usCfg.reaction, ReactionTriggerSource.ULTRASONIC)
                        }

                        // 3. Opt-in bark / impulsive burst trigger
                        if (monCfg.monitorBarkTrigger && activeReactionJob?.isActive != true) {
                            val event = barkDetector.processFrame(
                                dbfs = sample.dbfs,
                                spectrum = normalizedSpec,
                                nowMs = now,
                                config = trigCfg
                            )
                            if (event != null && !(trigCfg.responseMode == TriggerResponseMode.EXTERNAL_MEDIA_APP && musicAlreadyPlaying)) {
                                val msg = UiText.get(
                                    applicationContext,
                                    "Триггер лая/всплеска (${event.burstCount} имп., ${String.format(Locale.US, "%.1f", event.peakDbfs)} dBFS)",
                                    "Bark/burst trigger (${event.burstCount} bursts, ${String.format(Locale.US, "%.1f", event.peakDbfs)} dBFS)"
                                )
                                val nextBarkLift = barkAntiSpam.recordFiring(now)
                                val wallNow = System.currentTimeMillis()
                                val pendingTrig = (_state.value.pendingTriggerEvents + Triple(wallNow, "TRIGGER", msg)).takeLast(16)
                                _state.value = _state.value.copy(
                                    barkTriggers = _state.value.barkTriggers + 1,
                                    pendingTriggerEvents = pendingTrig,
                                    lastAlertSummary = msg,
                                    barkAntiSpamLiftDb = nextBarkLift
                                )
                                if (monCfg.shouldPostAlert(trigCfg.notifyOnTrigger)) {
                                    postAlertNotification(msg, monCfg)
                                }
                                if (trigCfg.responseMode != TriggerResponseMode.NOTIFY_ONLY) {
                                    playTriggerResponseAsync(trigCfg)
                                }
                            }
                        }
                    }
                )
            } catch (_: Throwable) {
                // Clean exit on cancellation or audio focus loss
            } finally {
                _state.value = _state.value.copy(isRunning = false)
            }
        }
    }

    private fun executeSurveillanceReactionAsync(
        reaction: SurveillanceReactionConfig,
        source: ReactionTriggerSource
    ) {
        if (reaction.action == SurveillanceReactionAction.NOTIFY_ONLY) return
        if (activeReactionJob?.isActive == true) return
        val resolvedDurMs = reaction.resolveDurationMs()
        activeReactionJob = serviceScope.launch(Dispatchers.Default) {
            try {
                when (reaction.action) {
                    SurveillanceReactionAction.NOTIFY_ONLY -> Unit
                    SurveillanceReactionAction.OPEN_AIRPLANE_MODE -> {
                        // Do not hijack the user's screen out of Sentinel when foreground protection is active;
                        // the notification already offers a 1-tap Airplane mode shortcut.
                        val cfgNow = MonitorConfigStore(applicationContext).loadMonitor()
                        val appInForeground = runCatching {
                            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                        }.getOrDefault(false)
                        if (!appInForeground || cfgNow.alertPopupMode == AlertPopupMode.ALWAYS_HEADS_UP) {
                            TriggerActionExecutor.openAirplaneModeSettings(applicationContext)
                        }
                    }
                    SurveillanceReactionAction.MASKING_PINK_NOISE -> {
                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.PINK, resolvedDurMs, reaction.safeVolumeFraction)
                    }
                    SurveillanceReactionAction.MASKING_SPEECH_NOISE -> {
                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.SPEECH_SHAPED, resolvedDurMs, reaction.safeVolumeFraction)
                    }
                    SurveillanceReactionAction.MASKING_WHITE_NOISE -> {
                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.WHITE, resolvedDurMs, reaction.safeVolumeFraction)
                    }
                    SurveillanceReactionAction.LOCAL_MUSIC_SAF -> {
                        TriggerActionExecutor.dispatchMediaPlayKey(applicationContext, onlyIfNotPlaying = true)
                    }
                    SurveillanceReactionAction.EXTERNAL_MEDIA_APP -> {
                        TriggerActionExecutor.launchMediaTarget(
                            applicationContext,
                            reaction.mediaTarget,
                            focusApp = reaction.focusMediaApp
                        )
                    }
                    SurveillanceReactionAction.HIGH_FREQ_SIGNAL -> {
                        TriggerActionExecutor.playToneBlocking(
                            mode = TriggerResponseMode.HIGH_FREQ_TONE,
                            highFreqHz = reaction.safeHighFreqHz,
                            waveform = reaction.hfWaveform,
                            durationMs = resolvedDurMs,
                            volumeFraction = reaction.safeVolumeFraction
                        )
                    }
                }
            } finally {
                val finishedMs = SystemClock.elapsedRealtime()
                beaconDetector.reset()
                ultrasonicQualifier.resetStreak()
                spectrumGate.onReactionFinished(
                    nowMs = finishedMs,
                    restartCooldown = source == ReactionTriggerSource.SPECTRUM_PEAK
                )
                ultrasonicGate.onReactionFinished(
                    nowMs = finishedMs,
                    restartCooldown = source == ReactionTriggerSource.ULTRASONIC
                )
            }
        }
    }

    private fun playTriggerResponseAsync(config: AcousticTriggerConfig) {
        if (config.responseMode == TriggerResponseMode.NOTIFY_ONLY) return
        if (activeReactionJob?.isActive == true) return
        val resolvedDurMs = config.resolveDurationMs()
        activeReactionJob = serviceScope.launch(Dispatchers.Default) {
            try {
                when (config.responseMode) {
                    TriggerResponseMode.NOTIFY_ONLY -> Unit
                    TriggerResponseMode.EXTERNAL_MEDIA_APP -> {
                        TriggerActionExecutor.launchMediaTarget(
                            applicationContext,
                            config.mediaTarget,
                            focusApp = config.focusMediaApp
                        )
                    }
                    TriggerResponseMode.MASKING_PINK_NOISE -> {
                        TriggerActionExecutor.playMaskingBurstBlocking(
                            MaskingNoiseProfile.PINK,
                            resolvedDurMs,
                            config.safeVolumeFraction
                        )
                    }
                    else -> {
                        TriggerActionExecutor.playToneBlocking(
                            mode = config.responseMode,
                            highFreqHz = config.safeHighFreqHz,
                            waveform = config.hfWaveform,
                            durationMs = resolvedDurMs,
                            volumeFraction = config.safeVolumeFraction
                        )
                    }
                }
            } finally {
                val finishedMs = SystemClock.elapsedRealtime()
                beaconDetector.reset()
                ultrasonicQualifier.resetStreak()
                spectrumGate.onReactionFinished(nowMs = finishedMs, restartCooldown = false)
                ultrasonicGate.onReactionFinished(nowMs = finishedMs, restartCooldown = false)
            }
        }
    }

    private fun registerCameraCallback(store: MonitorConfigStore) {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val knownAvailable = hashSetOf<String>()
        var initialSyncDone = false
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.postDelayed({ initialSyncDone = true }, 1_200L)
        val cb = object : CameraManager.AvailabilityCallback() {
            override fun onCameraAvailable(cameraId: String) {
                knownAvailable += cameraId
                val cur = _state.value
                if (cameraId in cur.activeCameraIds) {
                    val nowMs = System.currentTimeMillis()
                    val msg = UiText.get(
                        applicationContext,
                        "Камера (ID $cameraId) освобождена",
                        "Camera (ID $cameraId) released"
                    )
                    _state.value = cur.copy(
                        activeCameraIds = cur.activeCameraIds - cameraId,
                        pendingCameraEvents = (cur.pendingCameraEvents + (nowMs to msg)).takeLast(32)
                    )
                }
            }

            override fun onCameraUnavailable(cameraId: String) {
                val cur = _state.value
                val nextBusy = cur.activeCameraIds + cameraId
                if (!initialSyncDone && cameraId !in knownAvailable) {
                    _state.value = cur.copy(activeCameraIds = nextBusy)
                    return
                }
                val nowMs = System.currentTimeMillis()
                val msg = UiText.get(
                    applicationContext,
                    "Камера (ID $cameraId) занята сторонним приложением",
                    "Camera (ID $cameraId) in use by another app"
                )
                _state.value = cur.copy(
                    activeCameraIds = nextBusy,
                    cameraAlerts = cur.cameraAlerts + 1,
                    lastAlertSummary = msg,
                    pendingCameraEvents = (cur.pendingCameraEvents + (nowMs to msg)).takeLast(32)
                )
                val monCfg = store.loadMonitor()
                if (monCfg.shouldPostAlert(monCfg.cameraAlertsNotify)) {
                    postAlertNotification(msg, monCfg)
                }
            }
        }
        cameraCallback = cb
        runCatching { cm.registerAvailabilityCallback(cb, mainHandler) }
    }

    private fun unregisterCameraCallback() {
        val cb = cameraCallback ?: return
        cameraCallback = null
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        runCatching { cm.unregisterAvailabilityCallback(cb) }
    }

    private fun startBackgroundCellularCheck(store: MonitorConfigStore) {
        cellMonitorJob?.cancel()
        cellMonitorJob = serviceScope.launch(Dispatchers.IO) {
            var previousSamples: List<CellularRiskAnalyzer.CellSample> = emptyList()
            val bgVerifiedKeys = LinkedHashSet<dev.sentinel.android.cell.CellTowerKey>()
            val policyStore = CellVerificationPolicyStore(applicationContext)
            val blacklistStore = EncryptedCellBlacklistStore(applicationContext)
            val keyStore = EncryptedApiKeyStore(applicationContext)
            val offlineStore = OfflineStorageConfigStore(applicationContext)
            val cellDb = dev.sentinel.android.cell.data.local.CellTowerDatabase.create(applicationContext)
            val limitsStore = StorageLimitsStore(applicationContext)
            val encryptedCellCache = EncryptedCellCacheStore(applicationContext)
            val hybridRepo = dev.sentinel.android.cell.data.HybridCellRepository(
                cellTowerDao = cellDb.cellTowerDao(),
                beaconDbApi = dev.sentinel.android.cell.data.remote.CellRemoteClientFactory.createBeaconDbApi(),
                unwiredLabsApi = dev.sentinel.android.cell.data.remote.CellRemoteClientFactory.createUnwiredLabsApi(),
                readEncryptedCache = { tower ->
                    encryptedCellCache.getVerified(tower, ttlMs = limitsStore.load().openCellIdCacheTtlMs)
                },
                writeEncryptedCache = { verified ->
                    encryptedCellCache.put(
                        tower = verified.tower,
                        latitude = verified.latitude,
                        longitude = verified.longitude,
                        accuracyMeters = verified.accuracyMeters,
                        provider = verified.source.name,
                        ttlMs = limitsStore.load().openCellIdCacheTtlMs
                    )
                }
            )
            while (true) {
                var nextDelayMs = 30_000L
                try {
                    val autoPolicy = policyStore.loadAutoVerify().effectiveForOffline(BuildConfig.OFFLINE_ONLY)
                    if (autoPolicy.autoScanNearbyCells) {
                        nextDelayMs = (autoPolicy.safeAutoScanIntervalSeconds * 1_000L).coerceIn(10_000L, 300_000L)
                    }
                    val hasLoc = ContextCompat.checkSelfPermission(
                        applicationContext,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasLoc) {
                        val res = CellularDiagnostics.read(applicationContext)
                        val currentSamples = res.cells.map { c ->
                            CellularRiskAnalyzer.CellSample(
                                technology = c.technology,
                                registered = c.registered,
                                identity = c.identity,
                                signalDbm = c.signalDbm,
                                mcc = c.mcc,
                                mnc = c.mnc,
                                areaCode = c.areaCode,
                                cellId = c.cellId,
                                ageSeconds = c.ageSeconds,
                                channelNumber = c.channelNumber
                            )
                        }
                        if (currentSamples.isNotEmpty()) {
                            val prevRegistered = previousSamples.firstOrNull { it.registered } ?: previousSamples.firstOrNull()
                            val curRegistered = currentSamples.firstOrNull { it.registered } ?: currentSamples.firstOrNull()
                            val nowWall = System.currentTimeMillis()
                            val handoverDetected = prevRegistered != null && curRegistered != null &&
                                (prevRegistered.cellId != curRegistered.cellId ||
                                    prevRegistered.areaCode != curRegistered.areaCode ||
                                    prevRegistered.technology != curRegistered.technology)
                            if (handoverDetected) {
                                synchronized(bgCellHandoverTimes) {
                                    bgCellHandoverTimes.addLast(nowWall)
                                    while (bgCellHandoverTimes.size > 32) bgCellHandoverTimes.removeFirst()
                                }
                                _state.value = _state.value.copy(
                                    lastBgCellHandoverEpochMs = nowWall,
                                    lastBgObservedCellCount = res.cells.size
                                )
                            } else if (_state.value.lastBgObservedCellCount != res.cells.size) {
                                _state.value = _state.value.copy(lastBgObservedCellCount = res.cells.size)
                            }
                            val findings = CellularRiskAnalyzer.evaluate(
                                current = currentSamples,
                                previous = previousSamples,
                                isRussian = UiText.isRussian(applicationContext)
                            )
                            val moderate = findings.filter { it.severity == CellularRiskAnalyzer.Severity.MODERATE }
                            if (moderate.isNotEmpty()) {
                                val nowMs = nowWall
                                lastBgCellAnomalyAtMs = nowMs
                                val msg = moderate.joinToString("; ") { it.title }
                                val cur = _state.value
                                _state.value = cur.copy(
                                    cellModerateAlerts = cur.cellModerateAlerts + 1,
                                    lastAlertSummary = msg,
                                    pendingCellEvents = (cur.pendingCellEvents + (nowMs to msg)).takeLast(32)
                                )
                                val monCfg = store.loadMonitor()
                                if (monCfg.shouldPostAlert(monCfg.cellAlertsNotify)) {
                                    postAlertNotification(msg, monCfg)
                                }
                            }

                            // Eagle-Security-style background auto-scan & handover verification:
                            // verify unseen serving/neighbor BS and persist confirmed towers into Room
                            // and fake/blacklisted towers into EncryptedCellBlacklistStore (GPS or triangulation).
                            if (autoPolicy.autoScanNearbyCells && autoPolicy.autoVerifyEachCell &&
                                (handoverDetected || bgVerifiedKeys.isEmpty() || res.cells.any { bgCellKey(it)?.let { k -> k !in bgVerifiedKeys } == true })
                            ) {
                                runBackgroundCellAutoVerify(
                                    cells = res.cells,
                                    prevRegisteredTech = prevRegistered?.technology,
                                    autoPolicy = autoPolicy,
                                    policyStore = policyStore,
                                    blacklistStore = blacklistStore,
                                    keyStore = keyStore,
                                    offlineStore = offlineStore,
                                    cellDb = cellDb,
                                    hybridRepo = hybridRepo,
                                    verifiedCache = bgVerifiedKeys,
                                    nowMs = nowWall,
                                    store = store
                                )
                            }
                            previousSamples = currentSamples
                        }
                    }
                } catch (_: Throwable) {
                    // Best-effort offline cellular guard
                }
                delay(nextDelayMs)
            }
        }
    }

    private fun bgCellKey(cell: CellularDiagnostics.CellObservation): dev.sentinel.android.cell.CellTowerKey? {
        val mcc = cell.mcc?.takeIf { it.isNotBlank() } ?: return null
        val mnc = cell.mnc?.takeIf { it.isNotBlank() } ?: return null
        val area = cell.areaCode?.takeIf { it >= 0L } ?: return null
        val cid = cell.cellId?.takeIf { it >= 0L } ?: return null
        return dev.sentinel.android.cell.CellTowerKey(cell.technology, mcc, mnc, area, cid)
    }

    private fun bgRadioType(tech: String): dev.sentinel.android.cell.CellRadioType = when (tech.uppercase()) {
        "GSM" -> dev.sentinel.android.cell.CellRadioType.GSM
        "WCDMA", "UMTS", "TD-SCDMA", "TDSCDMA" -> dev.sentinel.android.cell.CellRadioType.WCDMA
        "NR (5G)", "NR" -> dev.sentinel.android.cell.CellRadioType.NR
        "CDMA" -> dev.sentinel.android.cell.CellRadioType.CDMA
        else -> dev.sentinel.android.cell.CellRadioType.LTE
    }

    private suspend fun runBackgroundCellAutoVerify(
        cells: List<CellularDiagnostics.CellObservation>,
        prevRegisteredTech: String?,
        autoPolicy: dev.sentinel.android.cell.CellAutoVerifyConfig,
        policyStore: CellVerificationPolicyStore,
        blacklistStore: EncryptedCellBlacklistStore,
        keyStore: EncryptedApiKeyStore,
        offlineStore: OfflineStorageConfigStore,
        cellDb: dev.sentinel.android.cell.data.local.CellTowerDatabase,
        hybridRepo: dev.sentinel.android.cell.data.HybridCellRepository,
        verifiedCache: LinkedHashSet<dev.sentinel.android.cell.CellTowerKey>,
        nowMs: Long,
        store: MonitorConfigStore
    ) {
        val ordered = buildList {
            addAll(cells.filter { it.registered })
            if (autoPolicy.verifyNeighborCells) {
                addAll(cells.filterNot { it.registered })
            }
        }
        val cap = autoPolicy.safeMaxCellsPerRefresh
        val toInspect = if (cap != null) ordered.take(cap) else ordered
        if (toInspect.isEmpty()) return

        val allowNet = !BuildConfig.OFFLINE_ONLY && (autoPolicy.useBeaconDb || autoPolicy.useUnwiredLabs)
        val unwiredToken = if (allowNet && autoPolicy.useUnwiredLabs) {
            runCatching { keyStore.load().unwiredLabsToken.trim().takeIf { it.isNotEmpty() } }.getOrNull()
        } else null
        val rules = policyStore.loadBlacklistRules()
        val registry = runCatching { blacklistStore.load() }.getOrDefault(dev.sentinel.android.cell.CellBlacklistRegistry())
        val isRu = UiText.isRussian(applicationContext)
        val prevRadio = prevRegisteredTech?.let(::bgRadioType)

        val verifiedAnchors = mutableListOf<ObservedTowerAnchor>()
        val scanFakeKeys = linkedSetOf<dev.sentinel.android.cell.CellTowerKey>()
        var anyPersisted = false
        var registryDirty = false

        for (cell in toInspect) {
            val key = bgCellKey(cell) ?: continue
            val mccInt = key.mcc.toIntOrNull() ?: continue
            val mncInt = key.mnc.toIntOrNull() ?: continue
            val tower = dev.sentinel.android.cell.CellTower(
                mcc = mccInt,
                mnc = mncInt,
                lac = key.areaCode.toInt(),
                cid = key.cellId,
                radioType = bgRadioType(key.technology),
                dbm = cell.signalDbm
            )
            // If already verified in this service session, reuse Room coords as triangulation anchor without network call
            if (key in verifiedCache) {
                val cached = runCatching {
                    cellDb.cellTowerDao().findTower(mccInt, mncInt, key.areaCode.toInt(), key.cellId)
                }.getOrNull()
                if (cached != null) {
                    verifiedAnchors += ObservedTowerAnchor(
                        key = key,
                        latitude = cached.latitude,
                        longitude = cached.longitude,
                        signalDbm = cell.signalDbm,
                        accuracyMeters = cached.accuracyMeters,
                        isServing = cell.registered
                    )
                }
                continue
            }

            val result = hybridRepo.verifyTowerWithProviders(
                tower = tower,
                previousRadioType = if (cell.registered) prevRadio else null,
                unwiredLabsToken = unwiredToken,
                allowNetwork = allowNet,
                useLocalCache = autoPolicy.useLocalRoomCache,
                useBeaconDb = autoPolicy.useBeaconDb,
                useUnwiredLabs = autoPolicy.useUnwiredLabs
            )
            when (result) {
                is dev.sentinel.android.cell.CellVerificationResult.Verified -> {
                    verifiedCache += key
                    if (verifiedCache.size > 256) verifiedCache.remove(verifiedCache.first())
                    verifiedAnchors += ObservedTowerAnchor(
                        key = key,
                        latitude = result.latitude,
                        longitude = result.longitude,
                        signalDbm = cell.signalDbm,
                        accuracyMeters = result.accuracyMeters,
                        isServing = cell.registered
                    )
                    anyPersisted = true
                    if (registry.missCount(key) > 0 || registry.clearAutoBlacklistIfOnlyProviderMiss(key)) {
                        registry.clearProviderMisses(key)
                        registryDirty = true
                    }
                }
                is dev.sentinel.android.cell.CellVerificationResult.Downgrade2GAlert -> {
                    val under = result.underlyingResult as? dev.sentinel.android.cell.CellVerificationResult.Verified
                    val decision = dev.sentinel.android.cell.CellBlacklistEvaluator.evaluate(
                        input = dev.sentinel.android.cell.BlacklistEvaluationInput(
                            key = key,
                            technology = key.technology,
                            signalDbm = cell.signalDbm,
                            isServing = cell.registered,
                            notFoundInCheckedProviders = under == null,
                            downgrade2GDetected = true,
                            consecutiveProviderMisses = if (under == null) registry.recordProviderMiss(key) else registry.missCount(key)
                        ),
                        rules = rules,
                        alreadyBlacklisted = registry.isBlacklisted(key),
                        isTrusted = registry.isTrusted(key),
                        isRussian = isRu
                    )
                    if (decision.newlyBlacklisted) {
                        registry.addOrUpdate(
                            key = key,
                            reasonCodes = decision.matchedRuleCodes,
                            reasonSummary = decision.reasonSummary,
                            nowMs = nowMs,
                            manual = false,
                            latitude = under?.latitude,
                            longitude = under?.longitude,
                            accuracyMeters = under?.accuracyMeters,
                            locationSource = under?.source?.name
                        )
                        if (under == null) scanFakeKeys += key
                        registryDirty = true
                        anyPersisted = true
                    } else if (decision.isBlacklistedNow) {
                        registry.recordHit(
                            key = key,
                            nowMs = nowMs,
                            extraReasons = decision.matchedRuleCodes,
                            extraSummary = decision.reasonSummary,
                            latitude = under?.latitude,
                            longitude = under?.longitude,
                            accuracyMeters = under?.accuracyMeters,
                            locationSource = under?.source?.name
                        )
                        if (under == null) scanFakeKeys += key
                        registryDirty = true
                    }
                }
                is dev.sentinel.android.cell.CellVerificationResult.UnknownSuspicious -> {
                    val misses = registry.recordProviderMiss(key)
                    registryDirty = true
                    val decision = dev.sentinel.android.cell.CellBlacklistEvaluator.evaluate(
                        input = dev.sentinel.android.cell.BlacklistEvaluationInput(
                            key = key,
                            technology = key.technology,
                            signalDbm = cell.signalDbm,
                            isServing = cell.registered,
                            notFoundInCheckedProviders = true,
                            consecutiveProviderMisses = misses
                        ),
                        rules = rules,
                        alreadyBlacklisted = registry.isBlacklisted(key),
                        isTrusted = registry.isTrusted(key),
                        isRussian = isRu
                    )
                    if (decision.newlyBlacklisted) {
                        registry.addOrUpdate(
                            key = key,
                            reasonCodes = decision.matchedRuleCodes,
                            reasonSummary = decision.reasonSummary,
                            nowMs = nowMs,
                            manual = false
                        )
                        scanFakeKeys += key
                        anyPersisted = true
                        if (rules.notifyOnBlacklistHit) {
                            val monCfg = store.loadMonitor()
                            if (monCfg.shouldPostAlert(monCfg.cellAlertsNotify)) {
                                val msg = UiText.get(
                                    applicationContext,
                                    "Авто-ЧС (фон): БС ${key.technology} ${key.mcc}/${key.mnc} CID=${key.cellId}",
                                    "Auto-Blacklist (bg): BS ${key.technology} ${key.mcc}/${key.mnc} CID=${key.cellId}"
                                )
                                postAlertNotification(msg, monCfg)
                            }
                        }
                    } else if (decision.isBlacklistedNow) {
                        registry.recordHit(key = key, nowMs = nowMs, extraReasons = decision.matchedRuleCodes, extraSummary = decision.reasonSummary)
                        scanFakeKeys += key
                        anyPersisted = true
                    }
                }
            }
        }

        // Attach GPS or GPS-free RSSI triangulated coordinates to all fake/blacklisted BS seen in background
        if (scanFakeKeys.isNotEmpty()) {
            val anchor = resolveBackgroundFakeBsAnchor(verifiedAnchors, offlineStore, cellDb)
            if (anchor != null) {
                for (k in scanFakeKeys) {
                    if (registry.updateCoordinatesIfBetter(k, anchor.latitude, anchor.longitude, anchor.accuracyMeters, anchor.sourceLabel)) {
                        registryDirty = true
                        anyPersisted = true
                    }
                }
            }
        }

        if (registryDirty) {
            runCatching { blacklistStore.save(registry) }
        }
        if (anyPersisted) {
            _state.value = _state.value.copy(lastBgCellSyncEpochMs = nowMs)
        }
    }

    private suspend fun resolveBackgroundFakeBsAnchor(
        verifiedAnchors: List<ObservedTowerAnchor>,
        offlineStore: OfflineStorageConfigStore,
        cellDb: dev.sentinel.android.cell.data.local.CellTowerDatabase
    ): SightingCoordinate? {
        val posCfg = offlineStore.load().positioningFallback
        // 1. Primary GPS-free mode: offline RSSI-weighted triangulation across verified neighbors!
        if (posCfg.allowOfflineCellTriangulation && verifiedAnchors.isNotEmpty()) {
            CellTriangulationEngine.estimatePosition(verifiedAnchors)?.let { tri ->
                return SightingCoordinate(tri.latitude, tri.longitude, tri.accuracyMeters, "TRIANGULATION")
            }
        }
        val fine = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val lm = applicationContext.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
        // 2. Cellular/Wi-Fi OS network fallback (no GPS satellites)
        if ((fine || coarse) && lm != null && posCfg.allowOsNetworkFallback) {
            val net = listOf(
                android.location.LocationManager.NETWORK_PROVIDER,
                android.location.LocationManager.PASSIVE_PROVIDER
            ).mapNotNull { p ->
                try {
                    lm.getLastKnownLocation(p)
                } catch (_: SecurityException) {
                    null
                } catch (_: Throwable) {
                    null
                }
            }.maxByOrNull { it.time }
            if (net != null) {
                return SightingCoordinate(net.latitude, net.longitude, net.accuracy.toInt().coerceAtLeast(1), "NET")
            }
        }
        // 3. Optional GPS only if user explicitly enabled preferGps
        if ((fine || coarse) && lm != null && posCfg.preferGps &&
            runCatching { lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        ) {
            val gps = try {
                lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
            } catch (_: SecurityException) {
                null
            } catch (_: Throwable) {
                null
            }
            if (gps != null) {
                return SightingCoordinate(gps.latitude, gps.longitude, gps.accuracy.toInt().coerceAtLeast(1), "GPS")
            }
        }
        // 4. Last-resort purely offline Room cell area
        val recent = runCatching { cellDb.cellTowerDao().listRecent(1).firstOrNull() }.getOrNull()
        return recent?.let { SightingCoordinate(it.latitude, it.longitude, it.accuracyMeters, "ROOM_AREA") }
    }

    private fun registerMonitorConfigListener(store: MonitorConfigStore) {
        cachedMonitorConfig = store.loadMonitor()
        cachedTriggerConfig = store.loadTrigger()
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            cachedMonitorConfig = store.loadMonitor()
            cachedTriggerConfig = store.loadTrigger()
        }
        store.registerChangeListener(listener)
        monitorConfigStoreRef = store
        monitorConfigListener = listener
    }

    private fun unregisterMonitorConfigListener() {
        val store = monitorConfigStoreRef
        val listener = monitorConfigListener
        if (store != null && listener != null) {
            store.unregisterChangeListener(listener)
        }
        monitorConfigStoreRef = null
        monitorConfigListener = null
    }

    private fun registerBeaconRulesListener() {
        val prefs = applicationContext.getSharedPreferences(BEACON_RULES_PREFS, Context.MODE_PRIVATE)
        cachedBeaconRules = BeaconRuleEngine.deserialize(prefs.getString(KEY_BEACON_RULES, null))
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == KEY_BEACON_RULES || key == null) {
                cachedBeaconRules = BeaconRuleEngine.deserialize(sp.getString(KEY_BEACON_RULES, null))
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        rulesPrefs = prefs
        rulesListener = listener
    }

    private fun unregisterBeaconRulesListener() {
        val prefs = rulesPrefs
        val listener = rulesListener
        if (prefs != null && listener != null) {
            runCatching { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        rulesPrefs = null
        rulesListener = null
    }

    private fun startBackgroundAutoProfileLoop(store: MonitorConfigStore) {
        autoProfileJob?.cancel()
        autoProfileJob = serviceScope.launch(Dispatchers.IO) {
            delay(15_000L)
            while (true) {
                try {
                    runBackgroundAutoProfileTick(store)
                } catch (_: Throwable) {
                    // Best-effort background auto-profile tick
                }
                delay(AUTO_PROFILE_BG_POLL_MS)
            }
        }
    }

    private fun runBackgroundAutoProfileTick(store: MonitorConfigStore) {
        val profileStore = AppProfileStore(applicationContext)
        val autoCfg = profileStore.loadAutoConfig()
        if (!autoCfg.enabled || autoCfg.applyMode != AutoProfileApplyMode.AUTO_APPLY) return
        val nowMs = System.currentTimeMillis()
        if (autoCfg.isPaused(nowMs)) return

        val wifiState = ConnectedWifiInspector.inspect(applicationContext)
        val calmHistory = historyTracker.snapshot()
            .takeLast(12)
            .filter { !it.maskingActive && !it.ultrasonicDetected }
        val calmSamples = calmHistory.map { it.dbfs }
        val ambientDbfs = AmbientNoiseEstimator.estimateFloorDbfs(calmSamples, _state.value.lastDbfs)
        val barkBandFloor = AmbientNoiseEstimator.estimateFloorDbfs(
            calmHistory.mapNotNull { it.barkBandDbfs },
            _state.value.lastBarkBandDbfs
        )
        val hfFloor = AmbientNoiseEstimator.estimateFloorDbfs(
            calmHistory.mapNotNull { it.hfFloorDbfs },
            _state.value.lastHfFloorDbfs
        )
        val hfSpread = calmHistory.mapNotNull { it.hfSpreadDb }.sorted().let { list ->
            if (list.isEmpty()) null else list[list.size / 2]
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val peakLift = peakAntiSpam.evaluateLiftDb(nowElapsed)
        val barkLift = barkAntiSpam.evaluateLiftDb(nowElapsed)
        val cutoff = nowMs - CellTimelineWindowCounter.DEFAULT_WINDOW_MS
        val recentCellHandovers = synchronized(bgCellHandoverTimes) {
            while (bgCellHandoverTimes.isNotEmpty() && bgCellHandoverTimes.first() < cutoff) {
                bgCellHandoverTimes.removeFirst()
            }
            bgCellHandoverTimes.size
        }
        val hour24 = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val liveUs = (nowMs - lastBgUltrasonicAtMs) in 0L..60_000L
        val cellAnomaly = (nowMs - lastBgCellAnomalyAtMs) in 0L..300_000L
        val discreetStore = DiscreetModeStore(applicationContext)
        val currentDiscreet = discreetStore.load()

        val rec = AutoAdaptiveProfileEngine.evaluate(
            context = EnvironmentContextSnapshot(
                onWifi = wifiState.onWifi,
                openOrUnsecuredWifi = wifiState.connectedWifiOpen,
                connectedWifiHash = wifiState.connectedWifiHash,
                onCellularData = wifiState.onCellularData,
                ambientDbfs = ambientDbfs,
                barkBandFloorDbfs = barkBandFloor,
                hfFloorDbfs = hfFloor,
                hfSpreadDb = hfSpread,
                peakAntiSpamLiftDb = peakLift,
                barkAntiSpamLiftDb = barkLift,
                recentCellChanges = recentCellHandovers,
                hourOfDay24 = hour24,
                liveUltrasonicDetected = liveUs,
                cellAnomalyActive = cellAnomaly
            ),
            config = autoCfg,
            currentDiscreet = currentDiscreet,
            nowEpochMs = nowMs
        )
        if (rec.cooldownActive || rec.pausedActive) return

        val updatedAuto = autoCfg.copy(
            lastAutoSwitchEpochMs = nowMs,
            lastDetectedProfileId = rec.baseProfile.id,
            lastAmbientDbfs = rec.observedAmbientDbfs ?: autoCfg.lastAmbientDbfs,
            lastCalibratedThresholdDbfs = rec.calibratedThresholdDbfs,
            lastBarkFloorDbfs = rec.observedBarkFloorDbfs ?: autoCfg.lastBarkFloorDbfs,
            lastCalibratedBarkThresholdDbfs = rec.triggerPlan.barkThresholdDbfs,
            lastHfFloorDbfs = rec.observedHfFloorDbfs ?: autoCfg.lastHfFloorDbfs,
            lastCalibratedUsMinPeakDbfs = rec.triggerPlan.ultrasonicMinPeakDbfs,
            lastCalibratedUsMinSnrDb = rec.triggerPlan.ultrasonicMinSnrDb,
            antiSpamPeakLiftDb = rec.appliedPeakAntiSpamLiftDb,
            antiSpamBarkLiftDb = rec.appliedBarkAntiSpamLiftDb,
            lastAmbientCalibrationEpochMs = if (rec.observedAmbientDbfs != null || rec.observedHfFloorDbfs != null) nowMs else autoCfg.lastAmbientCalibrationEpochMs
        )
        profileStore.saveAutoConfig(updatedAuto)
        profileStore.saveActiveProfileId(rec.calibratedProfile.id)

        val currentMon = store.loadMonitor()
        val nextMon = if (autoCfg.autoAdaptTriggers) {
            rec.triggerPlan.applyToMonitor(
                current = rec.calibratedProfile.applyToMonitor(currentMon, preserveNotificationPrefs = true),
                preserveManualReactionTuning = autoCfg.preserveManualReactionTuning,
                adaptUltrasonicQualification = autoCfg.adaptUltrasonicQualification
            )
        } else {
            rec.calibratedProfile.applyToMonitor(currentMon, preserveNotificationPrefs = true)
        }
        store.saveMonitor(nextMon)

        if (autoCfg.autoAdaptTriggers) {
            val nextTrig = rec.triggerPlan.applyToTrigger(
                current = store.loadTrigger(),
                preserveManualReactionTuning = autoCfg.preserveManualReactionTuning
            )
            store.saveTrigger(nextTrig)
            val physStore = PhysicalSecurityConfigStore(applicationContext)
            physStore.saveUsb(rec.triggerPlan.applyToUsb(physStore.loadUsb()))
        }
        if (!autoCfg.keepDiscreetUntouched) {
            discreetStore.save(rec.calibratedProfile.applyToDiscreet(currentDiscreet))
        }

        val summary = UiText.get(
            applicationContext,
            "Авто-профиль (фон) → ${rec.reasonRu}",
            "Auto profile (bg) → ${rec.reasonEn}"
        )
        val cur = _state.value
        _state.value = cur.copy(
            lastAlertSummary = summary,
            lastAutoProfileSyncEpochMs = nowMs,
            pendingTriggerEvents = (cur.pendingTriggerEvents + Triple(nowMs, "PROFILE", summary)).takeLast(16)
        )
        if (_state.value.isRunning) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(ONGOING_NOTIFICATION_ID, buildOngoingNotification(summary, nextMon))
        }
    }

    private fun toggleQuietShieldFromNotification() {
        val store = MonitorConfigStore(applicationContext)
        val profileStore = AppProfileStore(applicationContext)
        val currentlyQuiet = profileStore.isQuietShieldOverrideActive()
        val nowMs = System.currentTimeMillis()
        val currentMon = store.loadMonitor()
        val autoCfg = profileStore.loadAutoConfig()
        val nextMon: BackgroundMonitorConfig
        val msg: String

        if (!currentlyQuiet) {
            TriggerActionExecutor.stopActivePlayback()
            activeReactionJob?.cancel()
            activeReactionJob = null
            profileStore.saveQuietShieldSnapshot(
                active = true,
                previousUsAction = currentMon.ultrasonicTrigger.reaction.action,
                previousPeakAction = currentMon.spectrumPeakTrigger.reaction.action,
                previousBarkEnabled = currentMon.monitorBarkTrigger,
                previousDefenseLevel = autoCfg.defenseLevel
            )
            nextMon = currentMon.copy(
                monitorBarkTrigger = false,
                ultrasonicTrigger = currentMon.ultrasonicTrigger.copy(
                    reaction = currentMon.ultrasonicTrigger.reaction.copy(action = SurveillanceReactionAction.NOTIFY_ONLY)
                ),
                spectrumPeakTrigger = currentMon.spectrumPeakTrigger.copy(
                    reaction = currentMon.spectrumPeakTrigger.reaction.copy(action = SurveillanceReactionAction.NOTIFY_ONLY)
                )
            )
            store.saveMonitor(nextMon)
            if (autoCfg.enabled) {
                profileStore.saveAutoConfig(
                    autoCfg.copy(
                        defenseLevel = AutoTriggerDefenseLevel.SILENT_NOTIFY,
                        pausedUntilEpochMs = nowMs + AutoProfileConfig.DEFAULT_PAUSE_DURATION_MS
                    )
                )
            }
            msg = UiText.get(
                applicationContext,
                "Шторка: включён режим «Тихо» (только уведомления, авто-пауза 1 ч)",
                "Shade toggle: Quiet mode enabled (notify-only, auto paused 1h)"
            )
        } else {
            val restoredUs = profileStore.loadQuietShieldPrevUsAction()
            val restoredPeak = profileStore.loadQuietShieldPrevPeakAction()
            val restoredBark = profileStore.loadQuietShieldPrevBarkEnabled()
            val restoredLevel = profileStore.loadQuietShieldPrevDefenseLevel()
            profileStore.saveQuietShieldSnapshot(active = false)
            nextMon = currentMon.copy(
                monitorBarkTrigger = restoredBark,
                ultrasonicTrigger = currentMon.ultrasonicTrigger.copy(
                    reaction = currentMon.ultrasonicTrigger.reaction.copy(action = restoredUs)
                ),
                spectrumPeakTrigger = currentMon.spectrumPeakTrigger.copy(
                    reaction = currentMon.spectrumPeakTrigger.reaction.copy(action = restoredPeak)
                )
            )
            store.saveMonitor(nextMon)
            if (autoCfg.enabled) {
                profileStore.saveAutoConfig(
                    autoCfg.copy(
                        defenseLevel = restoredLevel,
                        pausedUntilEpochMs = 0L
                    )
                )
            }
            msg = UiText.get(
                applicationContext,
                "Шторка: возвращён активный «Щит» (${restoredUs.label(true)})",
                "Shade toggle: Active Shield restored (${restoredUs.label(false)})"
            )
        }

        val cur = _state.value
        _state.value = cur.copy(
            quietShieldActive = !currentlyQuiet,
            lastAlertSummary = msg,
            lastAutoProfileSyncEpochMs = nowMs,
            pendingTriggerEvents = (cur.pendingTriggerEvents + Triple(nowMs, "PROFILE", msg)).takeLast(16)
        )
        if (_state.value.isRunning) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(ONGOING_NOTIFICATION_ID, buildOngoingNotification(msg, nextMon))
        }
    }

    private fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
        cellMonitorJob?.cancel()
        cellMonitorJob = null
        autoProfileJob?.cancel()
        autoProfileJob = null
        playbackMonitor?.stop()
        playbackMonitor = null
        unregisterBeaconRulesListener()
        unregisterMonitorConfigListener()
        unregisterCameraCallback()
        _latestSampleFlow.value = null
        _state.value = _state.value.copy(
            isRunning = false,
            activeCameraIds = emptySet(),
            activeSelfAudioFilterReason = null,
            micSilencedByOtherApp = false
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        stopMonitoring()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            UiText.get(this, "Фоновый мониторинг Sentinel", "Sentinel background monitor"),
            NotificationManager.IMPORTANCE_LOW
        )
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            UiText.get(this, "Предупреждения Sentinel", "Sentinel alerts"),
            NotificationManager.IMPORTANCE_HIGH
        )
        nm.createNotificationChannel(ongoing)
        nm.createNotificationChannel(alerts)
    }

    private fun buildOngoingNotification(detail: String?, config: BackgroundMonitorConfig): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openApp = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, SentinelMonitorService::class.java).setAction(ACTION_STOP),
            flags
        )
        val airplaneIntent = PendingIntent.getActivity(
            this,
            12,
            Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            flags
        )
        val musicIntent = PendingIntent.getService(
            this,
            13,
            Intent(this, SentinelMonitorService::class.java).setAction(ACTION_PLAY_MUSIC),
            flags
        )
        val toggleQuietIntent = PendingIntent.getService(
            this,
            14,
            Intent(this, SentinelMonitorService::class.java).setAction(ACTION_TOGGLE_QUIET_SHIELD),
            flags
        )
        val quietActive = AppProfileStore(this).isQuietShieldOverrideActive()
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ONGOING)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val isRu = UiText.isRussian(this)
        val discreet = DiscreetModeStore(this).load()
        val rawTitle = if (quietActive) {
            UiText.get(this, "Sentinel · тихий режим (только уведомл.)", "Sentinel · quiet mode (notify only)")
        } else {
            UiText.get(this, "Sentinel · мониторинг активен", "Sentinel · monitoring active")
        }
        val rawText = detail ?: UiText.get(this, "Микрофон работает в памяти (0 файлов). Нажмите «Стоп» для выключения.", "In-memory mic monitor (0 files). Tap Stop to disable.")
        val title = discreet.resolveOngoingTitle(rawTitle, isRu)
        val text = discreet.resolveOngoingText(rawText, isRu)
        builder
            .setSmallIcon(R.drawable.sentinel_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setVisibility(DiscreetModeStore.androidNotificationVisibility(discreet.lockscreenVisibility))
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, UiText.get(this, "Стоп", "Stop"), stopIntent).build())
        if (!(discreet.enabled && discreet.hideActionLabels)) {
            val toggleLabel = if (quietActive) {
                UiText.get(this, "Вкл Щит", "Shield ON")
            } else {
                UiText.get(this, "Тихо", "Quiet")
            }
            builder.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, toggleLabel, toggleQuietIntent).build())
        }
        if (config.alertAirplaneShortcut && !(discreet.enabled && discreet.hideActionLabels)) {
            builder.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, UiText.get(this, "Авиарежим", "Airplane"), airplaneIntent).build())
        } else if (config.alertMusicShortcut && !(discreet.enabled && discreet.hideActionLabels)) {
            builder.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, UiText.get(this, "Музыка", "Music"), musicIntent).build())
        }
        return builder.build()
    }

    private fun postAlertNotification(message: String, config: BackgroundMonitorConfig) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        // Prevent Sentinel's own notification chime from re-triggering acoustic detectors
        selfAudioGate.markEvent(SystemClock.elapsedRealtime(), DevicePlaybackCategory.SENTINEL_OWN_AUDIO.mask)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val appInForeground = runCatching {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }.getOrDefault(false)
        if (!config.shouldShowHeadsUp(appInForeground)) {
            // Silently update ongoing notification without dropping a heads-up banner over Sentinel UI
            if (_state.value.isRunning) {
                nm.notify(ONGOING_NOTIFICATION_ID, buildOngoingNotification(message, config))
            }
            return
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openApp = PendingIntent.getActivity(
            this,
            20,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags
        )
        val stopIntent = PendingIntent.getService(
            this,
            22,
            Intent(this, SentinelMonitorService::class.java).setAction(ACTION_STOP),
            flags
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ALERTS)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val isRu = UiText.isRussian(this)
        val discreet = DiscreetModeStore(this).load()
        val alertTitle = discreet.resolveAlertTitle(
            UiText.get(this, "Sentinel · обнаружено событие", "Sentinel · event detected"),
            isRu
        )
        val alertText = discreet.resolveAlertText(message, isRu)
        builder
            .setSmallIcon(R.drawable.sentinel_shield)
            .setContentTitle(alertTitle)
            .setContentText(alertText)
            .setStyle(Notification.BigTextStyle().bigText(alertText))
            .setVisibility(DiscreetModeStore.androidNotificationVisibility(discreet.lockscreenVisibility))
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .addAction(
                Notification.Action.Builder(
                    null as android.graphics.drawable.Icon?,
                    UiText.get(this, "Стоп", "Stop"),
                    stopIntent
                ).build()
            )
        if (config.alertAirplaneShortcut && !(discreet.enabled && discreet.hideActionLabels)) {
            val airplaneIntent = PendingIntent.getActivity(
                this,
                21,
                Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags
            )
            builder.addAction(
                Notification.Action.Builder(
                    null as android.graphics.drawable.Icon?,
                    UiText.get(this, "Авиарежим", "Airplane"),
                    airplaneIntent
                ).build()
            )
        }
        if (config.alertMusicShortcut && !(discreet.enabled && discreet.hideActionLabels)) {
            val musicIntent = PendingIntent.getService(
                this,
                23,
                Intent(this, SentinelMonitorService::class.java).setAction(ACTION_PLAY_MUSIC),
                flags
            )
            builder.addAction(
                Notification.Action.Builder(
                    null as android.graphics.drawable.Icon?,
                    UiText.get(this, "Музыка", "Music"),
                    musicIntent
                ).build()
            )
        }
        nm.notify(ALERT_NOTIFICATION_ID, builder.build())
    }

    companion object {
        const val ACTION_START = "dev.sentinel.android.action.START_MONITOR"
        const val ACTION_STOP = "dev.sentinel.android.action.STOP_MONITOR"
        const val ACTION_PLAY_MUSIC = "dev.sentinel.android.action.PLAY_MUSIC_SHORTCUT"
        const val ACTION_TOGGLE_QUIET_SHIELD = "dev.sentinel.android.action.TOGGLE_QUIET_SHIELD"
        const val ACTION_REFRESH_NOTIFICATION = "dev.sentinel.android.action.REFRESH_MONITOR_NOTIFICATION"
        private const val AUTO_PROFILE_BG_POLL_MS = 60_000L
        private const val CHANNEL_ONGOING = "sentinel_monitor_ongoing"
        private const val CHANNEL_ALERTS = "sentinel_monitor_alerts"
        private const val ONGOING_NOTIFICATION_ID = 4101
        private const val ALERT_NOTIFICATION_ID = 4102
        private const val ALERT_COOLDOWN_MS = 10_000L
        private const val BEACON_RULES_PREFS = "sentinel_acoustic_rules"
        private const val KEY_BEACON_RULES = "beacon_rules"

        private val _state = MutableStateFlow(MonitorServiceState())
        internal val state: StateFlow<MonitorServiceState> = _state.asStateFlow()
        private val _latestSampleFlow = MutableStateFlow<AudioDiagnostics.Sample?>(null)
        internal val latestSampleFlow: StateFlow<AudioDiagnostics.Sample?> = _latestSampleFlow.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, SentinelMonitorService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, SentinelMonitorService::class.java).setAction(ACTION_STOP))
            }
        }

        fun refreshNotification(context: Context) {
            if (!_state.value.isRunning) return
            runCatching {
                context.startService(
                    Intent(context, SentinelMonitorService::class.java).setAction(ACTION_REFRESH_NOTIFICATION)
                )
            }
        }
    }
}
