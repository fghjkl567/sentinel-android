package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class AcousticViewModel(
    private val loadRules: () -> List<BeaconRule> = { emptyList() },
    private val saveRules: (List<BeaconRule>) -> Unit = {},
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val holdMic: suspend () -> Unit = {},
    private val waterfallMaxFramesProvider: () -> Int = { MAX_WATERFALL_FRAMES },
    private val hardwareNearUltrasoundProvider: () -> Boolean? = { null },
    private val selfAudioSuppressionProvider: () -> Boolean = { false },
    private val captureAudio: suspend (onSample: (AudioDiagnostics.Sample) -> Unit) -> Unit
) : ViewModel() {
    private val state = MutableStateFlow(
        AcousticUiState(
            beaconRules = loadRules(),
            hardwareNearUltrasoundSupported = hardwareNearUltrasoundProvider()
        )
    )
    val uiState: StateFlow<AcousticUiState> = state.asStateFlow()

    private val capture = CaptureOwner()
    private val calibrator = NoiseFloorCalibrator()
    private val beaconDetector = UltrasonicBeaconDetector()
    private val peakHold = SpectrumPeakHold()
    private val historyTracker = SpectrumHistoryTracker(maxEntries = 32)
    private val bandScratch = DoubleArray(BandNoiseExtractor.SCRATCH_CAPACITY)
    private val bandMetrics = BandNoiseExtractor.ReusableBandMetrics()
    private var sessionToken = Any()
    private var mirrorActive = false

    @MainThread
    fun cycleFftWindow() {
        val next = state.value.fftWindow.next()
        peakHold.reset()
        state.value = state.value.copy(
            fftWindow = next,
            peakHoldBands = emptyList()
        )
    }

    @MainThread
    fun cycleUltrasonicBand() {
        val next = state.value.ultrasonicBand.next()
        beaconDetector.reset()
        state.value = state.value.copy(ultrasonicBand = next)
    }

    @MainThread
    fun cycleCalibrationTone() {
        state.value = state.value.copy(selectedTone = state.value.selectedTone.next())
    }

    @MainThread
    fun onSnapshotStatus(status: String?) {
        state.value = state.value.copy(snapshotStatus = status)
    }

    @MainThread
    fun toggleMicHold(
        unlocked: Boolean,
        setupMode: Boolean,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        if (!unlocked || setupMode) return
        if (state.value.isMicHoldActive) {
            stopCapture(UiText.get(isRussian, "Удержание микрофона остановлено", "Microphone hold stopped"))
            onEvent.record("AUDIO", UiText.get(isRussian, "Удержание микрофона остановлено пользователем", "Microphone hold stopped by user"))
            return
        }
        if (capture.current != null || !state.value.permissionGranted) return

        val activeHoldStatus = UiText.get(
            isRussian,
            "Микрофон удерживается (аудио не сохраняется)",
            "Microphone held (audio is discarded)"
        )
        val stoppedHoldStatus = UiText.get(isRussian, "Удержание микрофона остановлено", "Microphone hold stopped")
        val errorHoldStatus = UiText.get(
            isRussian,
            "Не удалось запустить удержание микрофона.",
            "Could not start microphone hold."
        )
        val token = sessionToken
        onEvent.record("AUDIO", UiText.get(isRussian, "Пользователь включил удержание микрофона", "User enabled microphone hold"))

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                holdMic()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken && capture.current?.isCancelled != true) {
                    state.value = state.value.copy(micHoldStatus = errorHoldStatus)
                }
            }
        }
        if (!capture.claim(job)) {
            job.cancel()
            return
        }
        state.value = state.value.copy(
            isCapturing = true,
            isStopping = false,
            isMeasuringActive = false,
            isMicHoldActive = true,
            micHoldStatus = activeHoldStatus
        )
        job.invokeOnCompletion {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                if (capture.current === job) {
                    capture.release(job)
                    val current = state.value
                    val nextHoldStatus = if (token === sessionToken && current.micHoldStatus == activeHoldStatus) {
                        stoppedHoldStatus
                    } else current.micHoldStatus
                    state.value = current.copy(
                        isCapturing = false,
                        isStopping = false,
                        isMicHoldActive = false,
                        micHoldStatus = nextHoldStatus
                    )
                }
            }
        }
        job.start()
    }

    @MainThread
    fun togglePeakHold() {
        val nextEnabled = !state.value.peakHoldEnabled
        if (!nextEnabled) peakHold.reset()
        state.value = state.value.copy(
            peakHoldEnabled = nextEnabled,
            peakHoldBands = if (nextEnabled) peakHold.current() else emptyList()
        )
    }

    @MainThread
    fun resetPeakHold() {
        peakHold.reset()
        state.value = state.value.copy(peakHoldBands = emptyList())
    }

    @MainThread
    fun onPermissionGrantChanged(granted: Boolean) {
        if (state.value.permissionGranted != granted) {
            state.value = state.value.copy(permissionGranted = granted)
        }
    }

    @MainThread
    fun onPermissionResult(granted: Boolean, isRussian: Boolean) {
        state.value = state.value.copy(
            permissionGranted = granted,
            status = if (!granted) {
                UiText.get(isRussian, "Доступ к микрофону не предоставлен", "Microphone permission was not granted")
            } else {
                state.value.status
            }
        )
    }

    @MainThread
    fun onThresholdChanged(rawValue: Float) {
        if (capture.current != null) return
        val snapped = ((rawValue / 5f).roundToInt() * 5).toFloat().coerceIn(-60f, -10f)
        if (snapped == state.value.thresholdDbfs) return
        state.value = state.value.copy(
            thresholdDbfs = snapped,
            status = null,
            dbfs = null,
            sampleRate = null,
            selectedSource = null,
            spectrum = emptyList(),
            waterfallHistory = emptyList(),
            summary = AudioLevelSummary()
        )
    }

    @MainThread
    fun cycleCalibrationDuration() {
        if (state.value.noiseFloor.isCalibrating) return
        state.value = state.value.copy(noiseFloor = calibrator.cycleDuration())
    }

    @MainThread
    fun toggleNoiseCalibration() {
        if (!state.value.isMeasuringActive) return
        val next = if (state.value.noiseFloor.isCalibrating) calibrator.cancel() else calibrator.start(clockMs())
        state.value = state.value.copy(noiseFloor = next)
    }

    @MainThread
    fun clearNoiseCalibration() {
        state.value = state.value.copy(noiseFloor = calibrator.clearAll())
    }

    @MainThread
    fun ignoreDetectedBeacon(frequencyHz: Double) {
        val updated = BeaconRuleEngine.addOrUpdate(
            state.value.beaconRules,
            BeaconRule(frequencyHz = frequencyHz, action = BeaconAction.IGNORE)
        )
        saveRules(updated)
        val currentScan = state.value.beaconScan
        val nextScan = if (currentScan is BeaconScanResult.Detected &&
            BeaconRuleEngine.evaluate(currentScan.detection.frequencyHz, updated) == BeaconAction.IGNORE
        ) {
            BeaconScanResult.Detected(currentScan.detection.copy(action = BeaconAction.IGNORE))
        } else currentScan
        state.value = state.value.copy(beaconRules = updated, beaconScan = nextScan)
    }

    @MainThread
    fun logDetectedBeacon(detection: BeaconDetection, isRussian: Boolean, onEvent: EventSink) {
        val khz = "%.2f".format(if (isRussian) java.util.Locale("ru", "RU") else java.util.Locale.US, detection.frequencyHz / 1000.0)
        val snr = "%.1f".format(if (isRussian) java.util.Locale("ru", "RU") else java.util.Locale.US, detection.snrDb)
        onEvent.record(
            "BEACON",
            UiText.get(
                isRussian,
                "Зафиксирован ВЧ-пик: $khz кГц (SNR $snr dB)",
                "Logged HF peak: $khz kHz (SNR $snr dB)"
            )
        )
    }

    @MainThread
    fun removeBeaconRule(frequencyHz: Double) {
        val updated = state.value.beaconRules.filterNot {
            kotlin.math.abs(it.frequencyHz - frequencyHz) < 1.0
        }
        saveRules(updated)
        val currentScan = state.value.beaconScan
        val nextScan = if (currentScan is BeaconScanResult.Detected) {
            BeaconScanResult.Detected(
                currentScan.detection.copy(
                    action = BeaconRuleEngine.evaluate(currentScan.detection.frequencyHz, updated)
                )
            )
        } else currentScan
        state.value = state.value.copy(beaconRules = updated, beaconScan = nextScan)
    }

    @MainThread
    fun reloadBeaconRules() {
        val loaded = loadRules()
        val currentScan = state.value.beaconScan
        val nextScan = if (currentScan is BeaconScanResult.Detected) {
            BeaconScanResult.Detected(
                currentScan.detection.copy(
                    action = BeaconRuleEngine.evaluate(currentScan.detection.frequencyHz, loaded)
                )
            )
        } else currentScan
        state.value = state.value.copy(beaconRules = loaded, beaconScan = nextScan)
    }

    @MainThread
    fun clearBeaconRules() {
        saveRules(emptyList())
        val currentScan = state.value.beaconScan
        val nextScan = if (currentScan is BeaconScanResult.Detected) {
            BeaconScanResult.Detected(currentScan.detection.copy(action = BeaconAction.ASK))
        } else currentScan
        state.value = state.value.copy(beaconRules = emptyList(), beaconScan = nextScan)
    }

    @MainThread
    fun resetSettings(isRussian: Boolean) {
        stopIfRunning(isRussian)
        peakHold.reset()
        calibrator.clearAll()
        beaconDetector.reset()
        saveRules(emptyList())
        val granted = state.value.permissionGranted
        state.value = AcousticUiState(
            permissionGranted = granted,
            status = UiText.get(isRussian, "Настройки акустики сброшены по умолчанию.", "Acoustic settings reset to defaults.")
        )
    }

    @MainThread
    fun observeMonitorStream(
        isRunning: Boolean,
        sample: AudioDiagnostics.Sample?,
        monitorHistory: List<SpectrumHistoryEntry>,
        isRussian: Boolean,
        latestWaterfallMode: WaterfallFrameMode = WaterfallFrameMode.NORMAL,
        suppressedBySelfAudio: Boolean = false,
        maskingInterventionsCount: Int = 0
    ) {
        if (capture.current != null) return
        val current = state.value
        if (!isRunning) {
            if (mirrorActive) {
                mirrorActive = false
                state.value = current.copy(
                    isCapturing = false,
                    isMeasuringActive = false,
                    status = UiText.get(isRussian, "Фоновый мониторинг остановлен", "Background monitoring stopped"),
                    spectrumHistory = if (monitorHistory.isNotEmpty()) monitorHistory else current.spectrumHistory
                )
            } else if (monitorHistory.isNotEmpty() && monitorHistory != current.spectrumHistory) {
                state.value = current.copy(spectrumHistory = monitorHistory)
            }
            return
        }
        mirrorActive = true
        val activeBgStatus = UiText.get(
            isRussian,
            "Фоновый мониторинг активен — живой спектр",
            "Background monitoring active — live spectrum"
        )
        if (sample == null) {
            state.value = current.copy(
                isCapturing = true,
                isStopping = false,
                isMeasuringActive = true,
                status = activeBgStatus,
                spectrumHistory = if (monitorHistory.isNotEmpty()) monitorHistory else current.spectrumHistory
            )
            return
        }
        val threshold = current.thresholdDbfs.toDouble()
        val skipAnalysis = sample.isSilencedByOs ||
            suppressedBySelfAudio ||
            latestWaterfallMode == WaterfallFrameMode.MASKING_ACTIVE ||
            latestWaterfallMode == WaterfallFrameMode.DEVICE_FILTERED
        val nextNoiseFloor = if (current.noiseFloor.isCalibrating && !skipAnalysis) {
            calibrator.observe(sample.dbfs, clockMs())
        } else current.noiseFloor
        val hwNearUs = hardwareNearUltrasoundProvider()
        val nextBeacon = if (skipAnalysis) {
            current.beaconScan
        } else {
            sample.normalized?.let {
                beaconDetector.analyze(
                    spectrum = it,
                    rules = current.beaconRules,
                    bandOverride = current.ultrasonicBand,
                    hardwareNearUltrasoundSupported = hwNearUs
                )
            } ?: current.beaconScan
        }
        val nextPeakHold = if (current.peakHoldEnabled && !skipAnalysis) {
            peakHold.update(sample.spectrumDbfs)
        } else current.peakHoldBands
        val maxFrames = waterfallMaxFramesProvider().coerceIn(16, 512)
        val effectiveMode = if (latestWaterfallMode == WaterfallFrameMode.NORMAL &&
            nextBeacon is BeaconScanResult.Detected &&
            nextBeacon.detection.action != BeaconAction.IGNORE
        ) {
            WaterfallFrameMode.THREAT_US
        } else {
            latestWaterfallMode
        }
        state.value = current.copy(
            status = activeBgStatus,
            isCapturing = true,
            isStopping = false,
            isMeasuringActive = true,
            dbfs = sample.dbfs,
            sampleRate = sample.sampleRate,
            selectedSource = sample.selectedSource,
            spectrum = sample.spectrumDbfs,
            waterfallHistory = (current.waterfallHistory + listOf(sample.spectrumDbfs)).takeLast(maxFrames),
            waterfallModes = (current.waterfallModes + effectiveMode).takeLast(maxFrames),
            maskingInterventionsCount = maskingInterventionsCount,
            spectrumHistory = if (monitorHistory.isNotEmpty()) monitorHistory else current.spectrumHistory,
            summary = if (skipAnalysis) current.summary else current.summary.observe(sample.dbfs, threshold),
            noiseFloor = nextNoiseFloor,
            beaconScan = nextBeacon,
            peakHoldBands = nextPeakHold,
            micSilencedByOtherApp = sample.isSilencedByOs
        )
    }

    @MainThread
    fun toggleCapture(
        unlocked: Boolean,
        setupMode: Boolean,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        if (!unlocked || setupMode) return
        if (capture.current != null) {
            stopCapture(UiText.get(isRussian, "Измерение остановлено", "Measurement stopped"))
            onEvent.record("AUDIO", UiText.get(isRussian, "Измерение остановлено пользователем", "Measurement stopped by user"))
            return
        }
        if (!state.value.permissionGranted) return

        val startingStatus = UiText.get(isRussian, "Запуск измерения…", "Starting measurement…")
        val activeStatus = UiText.get(
            isRussian,
            "Микрофон активен — измерение в реальном времени",
            "Microphone active — measuring in real time"
        )
        val completedStatus = UiText.get(isRussian, "Измерение завершено", "Measurement completed")
        val errorStatus = UiText.get(
            isRussian,
            "Не удалось выполнить аудиоизмерение.",
            "The audio measurement could not be completed."
        )

        val threshold = state.value.thresholdDbfs.toDouble()
        val token = sessionToken
        beaconDetector.reset()
        state.value = state.value.copy(
            status = startingStatus,
            dbfs = null,
            sampleRate = null,
            selectedSource = null,
            spectrum = emptyList(),
            waterfallHistory = emptyList(),
            waterfallModes = emptyList(),
            summary = AudioLevelSummary(),
            beaconScan = null
        )
        onEvent.record("AUDIO", UiText.get(isRussian, "Пользователь запустил измерение", "User started a measurement"))

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                captureAudio { sample ->
                    if (token === sessionToken && capture.current?.isActive == true) {
                        val current = state.value
                        val sentinelMaskingNow = TriggerActionExecutor.playbackState.value.isPlaying
                        val suppressedByDeviceAudio = selfAudioSuppressionProvider()
                        val skipAnalysis = sample.isSilencedByOs || sentinelMaskingNow || suppressedByDeviceAudio
                        val nextNoiseFloor = if (current.noiseFloor.isCalibrating && !skipAnalysis) {
                            calibrator.observe(sample.dbfs, clockMs())
                        } else current.noiseFloor
                        val hwNearUs = hardwareNearUltrasoundProvider()
                        val nextBeacon = if (skipAnalysis) {
                            current.beaconScan
                        } else {
                            sample.normalized?.let {
                                beaconDetector.analyze(
                                    spectrum = it,
                                    rules = current.beaconRules,
                                    bandOverride = current.ultrasonicBand,
                                    hardwareNearUltrasoundSupported = hwNearUs
                                )
                            } ?: current.beaconScan
                        }
                        val nextPeakHold = if (current.peakHoldEnabled && !skipAnalysis) {
                            peakHold.update(sample.spectrumDbfs)
                        } else current.peakHoldBands
                        val frameMode = when {
                            sentinelMaskingNow -> WaterfallFrameMode.MASKING_ACTIVE
                            suppressedByDeviceAudio -> WaterfallFrameMode.DEVICE_FILTERED
                            nextBeacon is BeaconScanResult.Detected && nextBeacon.detection.action != BeaconAction.IGNORE ->
                                WaterfallFrameMode.THREAT_US
                            else -> WaterfallFrameMode.NORMAL
                        }
                        val histObs = if (suppressedByDeviceAudio && !sentinelMaskingNow) {
                            null
                        } else {
                            if (!skipAnalysis) {
                                BandNoiseExtractor.extractInto(sample.normalized, bandScratch, bandMetrics)
                            } else {
                                bandMetrics.reset()
                            }
                            historyTracker.observe(
                                timestampMs = clockMs(),
                                dbfs = sample.dbfs,
                                peakFreqHz = SpectrumHistoryTracker.dominantFrequencyHz(sample.normalized),
                                ultrasonicDetected = !skipAnalysis && nextBeacon is BeaconScanResult.Detected,
                                background = false,
                                uiIntervalMs = 3_000L,
                                journalIntervalMs = 15_000L,
                                maskingActive = sentinelMaskingNow,
                                hfFloorDbfs = bandMetrics.hfFloorDbfs.takeIf { it.isFinite() },
                                hfSpreadDb = bandMetrics.hfSpreadDb.takeIf { it.isFinite() },
                                barkBandDbfs = bandMetrics.barkBandDbfs.takeIf { it.isFinite() }
                            )
                        }
                        histObs?.journalEntryToLog?.let { entry ->
                            onEvent.record("SPECTRUM", entry.toJournalMessage(isRussian))
                        }
                        val maxFrames = waterfallMaxFramesProvider().coerceIn(16, 512)
                        val prevWasMask = current.waterfallModes.lastOrNull() == WaterfallFrameMode.MASKING_ACTIVE
                        state.value = current.copy(
                            status = activeStatus,
                            dbfs = sample.dbfs,
                            sampleRate = sample.sampleRate,
                            selectedSource = sample.selectedSource,
                            spectrum = sample.spectrumDbfs,
                            waterfallHistory = (current.waterfallHistory + listOf(sample.spectrumDbfs)).takeLast(maxFrames),
                            waterfallModes = (current.waterfallModes + frameMode).takeLast(maxFrames),
                            maskingInterventionsCount = current.maskingInterventionsCount + (if (sentinelMaskingNow && !prevWasMask) 1 else 0),
                            spectrumHistory = histObs?.history ?: current.spectrumHistory,
                            summary = if (skipAnalysis) current.summary else current.summary.observe(sample.dbfs, threshold),
                            noiseFloor = nextNoiseFloor,
                            beaconScan = nextBeacon,
                            peakHoldBands = nextPeakHold,
                            micSilencedByOtherApp = sample.isSilencedByOs
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken && capture.current?.isCancelled != true) {
                    state.value = state.value.copy(status = errorStatus)
                }
            }
        }
        if (!capture.claim(job)) {
            job.cancel()
            return
        }
        state.value = state.value.copy(
            isCapturing = true,
            isStopping = false,
            isMeasuringActive = true
        )
        job.invokeOnCompletion {
            // Runs even when cancellation happens before the coroutine body starts.
            viewModelScope.launch(Dispatchers.Main.immediate) {
                if (capture.current === job) {
                    capture.release(job)
                    val current = state.value
                    val nextStatus = if (token === sessionToken &&
                        (current.status == activeStatus || current.status == startingStatus)
                    ) completedStatus else current.status
                    state.value = current.copy(
                        isCapturing = false,
                        isStopping = false,
                        isMeasuringActive = false,
                        status = nextStatus
                    )
                }
            }
        }
        job.start()
    }

    @MainThread
    fun stopIfRunning(isRussian: Boolean) {
        if (capture.current != null) {
            stopCapture(UiText.get(isRussian, "Измерение остановлено", "Measurement stopped"))
        }
    }

    @MainThread
    fun onBackgrounded(isRussian: Boolean) {
        if (capture.current != null) {
            stopCapture(
                UiText.get(
                    isRussian,
                    "Измерение остановлено при сворачивании",
                    "Measurement stopped when the app went to the background"
                )
            )
        }
    }

    @MainThread
    fun onLocked(isRussian: Boolean) {
        sessionToken = Any()
        capture.stop()
        val stillStopping = capture.current != null
        beaconDetector.reset()
        peakHold.reset()
        state.value = AcousticUiState(
            permissionGranted = state.value.permissionGranted,
            status = UiText.get(isRussian, "Измерение остановлено при блокировке", "Measurement stopped on lock"),
            isCapturing = stillStopping,
            isStopping = stillStopping,
            isMeasuringActive = false,
            isMicHoldActive = false,
            micHoldStatus = null,
            fftWindow = state.value.fftWindow,
            ultrasonicBand = state.value.ultrasonicBand,
            selectedTone = state.value.selectedTone,
            snapshotStatus = null,
            thresholdDbfs = state.value.thresholdDbfs,
            noiseFloor = calibrator.clearAll(),
            beaconRules = state.value.beaconRules
        )
    }

    override fun onCleared() {
        sessionToken = Any()
        capture.stop()
        beaconDetector.reset()
        calibrator.clearAll()
        state.value = AcousticUiState()
        super.onCleared()
    }

    private fun stopCapture(status: String) {
        val wasHold = state.value.isMicHoldActive
        capture.stop()
        beaconDetector.reset()
        val updatedFloor = if (state.value.noiseFloor.isCalibrating) calibrator.cancel() else state.value.noiseFloor
        state.value = state.value.copy(
            status = if (wasHold) state.value.status else status,
            micHoldStatus = if (wasHold) status else state.value.micHoldStatus,
            isStopping = capture.current != null,
            isMeasuringActive = false,
            isMicHoldActive = false,
            noiseFloor = updatedFloor
        )
    }

    companion object {
        private const val MAX_WATERFALL_FRAMES = 48
    }
}
