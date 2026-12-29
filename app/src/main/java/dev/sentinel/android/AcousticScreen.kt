package dev.sentinel.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun AcousticScreen(
    state: AcousticUiState,
    detailedView: Boolean,
    mainsHzHint: Int? = null,
    waterfallMaxFrames: Int = StorageBudgetCatalog.SPECTRUM_WATERFALL_MAX_FRAMES,
    ambientMonitorDbfs: Double? = null,
    onThresholdChanged: (Float) -> Unit,
    onApplyCalibratedTriggerThreshold: (Double) -> Unit = {},
    onPrimaryAction: () -> Unit,
    onCycleCalibrationDuration: () -> Unit = {},
    onToggleNoiseCalibration: () -> Unit = {},
    onClearNoiseCalibration: () -> Unit = {},
    onLogBeacon: (BeaconDetection) -> Unit = {},
    onIgnoreBeacon: (Double) -> Unit = {},
    onRemoveBeaconRule: (Double) -> Unit = {},
    onClearBeaconRules: () -> Unit = {},
    onTogglePeakHold: () -> Unit = {},
    onResetPeakHold: () -> Unit = {},
    onCycleFftWindow: () -> Unit = {},
    onCycleUltrasonicBand: () -> Unit = {},
    onCycleCalibrationTone: () -> Unit = {},
    onPlayCalibrationTone: () -> Unit = {},
    onSaveSpectrogramSnapshot: () -> Unit = {},
    onCopySpectrogramSnapshot: () -> Unit = {},
    onToggleMicHold: () -> Unit = {},
    onPreviewBeaconPitchDown: (BeaconDetection) -> Unit = {},
    onResetAcoustic: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val statusText = state.status ?: UiText.get(context, "Измерение не запущено")
    val measuredRate = state.sampleRate
    var autoCalibrating by remember { mutableStateOf(false) }
    var autoCalibCountdown by remember { mutableIntStateOf(0) }
    var autoCalibSummary by remember { mutableStateOf<String?>(null) }
    val ultrasonicHistory = remember { mutableStateListOf<UltrasonicPeakSample>() }

    LaunchedEffect(state.beaconScan) {
        val detected = (state.beaconScan as? BeaconScanResult.Detected)?.detection
        if (detected != null) {
            ultrasonicHistory.add(
                UltrasonicPeakSample(
                    frequencyHz = detected.frequencyHz,
                    snrDb = detected.snrDb,
                    timestampMs = System.currentTimeMillis()
                )
            )
            while (ultrasonicHistory.size > 12) {
                ultrasonicHistory.removeAt(0)
            }
        } else if (state.beaconScan == BeaconScanResult.Quiet) {
            if (ultrasonicHistory.size > 2) ultrasonicHistory.clear()
        }
    }

    val latestLiveDbfs by rememberUpdatedState(state.dbfs ?: ambientMonitorDbfs)
    val latestIsCapturing by rememberUpdatedState(state.isCapturing)
    val latestOnThresholdChanged by rememberUpdatedState(onThresholdChanged)
    val latestOnApplyCalibratedTriggerThreshold by rememberUpdatedState(onApplyCalibratedTriggerThreshold)

    LaunchedEffect(autoCalibrating) {
        if (!autoCalibrating) return@LaunchedEffect
        val collected = ArrayList<Double>(24)
        for (tick in 0 until 15) {
            autoCalibCountdown = 3 - (tick / 5)
            val live = latestLiveDbfs
            if (live != null && live.isFinite()) {
                collected.add(live)
            }
            delay(200L)
        }
        val res = AcousticAutoCalibrator.analyze(collected)
        autoCalibrating = false
        autoCalibCountdown = 0
        if (res != null) {
            if (!latestIsCapturing) {
                latestOnThresholdChanged(res.recommendedAcousticThresholdDbfs)
            }
            latestOnApplyCalibratedTriggerThreshold(res.recommendedTriggerThresholdDbfs)
            val roomLabel = res.roomCategory.label(isRussian)
            autoCalibSummary = UiText.get(
                context,
                "$roomLabel: фон ${"%.1f".format(Locale.US, res.medianFloorDbfs)} dBFS → порог ${res.recommendedAcousticThresholdDbfs.toInt()} dBFS (триггеры: ${res.recommendedTriggerThresholdDbfs.toInt()} dBFS).",
                "$roomLabel: floor ${"%.1f".format(Locale.US, res.medianFloorDbfs)} dBFS → threshold ${res.recommendedAcousticThresholdDbfs.toInt()} dBFS (triggers: ${res.recommendedTriggerThresholdDbfs.toInt()} dBFS)."
            )
        } else {
            autoCalibSummary = UiText.get(
                context,
                "Нет активного сигнала микрофона для автокалибровки — запустите измерение или фоновый мониторинг.",
                "No live microphone signal for auto-calibration — start measurement or background monitor first."
            )
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Акустическая диагностика", "Acoustic diagnostics"),
                helpTopicId = "acoustic"
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(statusText, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text(
                        UiText.audioReadout(context, state.permissionGranted, state.isMeasuringActive, state.dbfs),
                        style = if (state.dbfs == null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (measuredRate == null) UiText.get(context, "Уровень в dBFS · Частота в Гц", "Level in dBFS · Frequency in Hz")
                        else {
                            val srcLabel = state.selectedSource?.name?.let { " · $it" } ?: ""
                            UiText.get(context, "Частота дискретизации · $measuredRate Гц$srcLabel", "Sample rate · $measuredRate Hz$srcLabel")
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (state.micSilencedByOtherApp) {
                var micSpoilerExpanded by remember { mutableStateOf(false) }
                var micReport by remember { mutableStateOf<MicOccupancyReport?>(null) }
                LaunchedEffect(state.micSilencedByOtherApp, micSpoilerExpanded) {
                    micReport = if (micSpoilerExpanded) {
                        withContext(Dispatchers.IO) {
                            DeviceHygieneInspector.inspectMicOccupancy(context, micSilencedByOtherApp = true)
                        }
                    } else null
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            UiText.get(
                                context,
                                "Микрофон заглушён Android — другое приложение перехватило запись (в Sentinel приходят нули). Остановите конкурирующее приложение для честного анализа.",
                                "Microphone silenced by Android — another app took capture priority (Sentinel is receiving zeros). Stop the competing app for live analysis."
                            ),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = { micSpoilerExpanded = !micSpoilerExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                        ) {
                            Text(
                                if (micSpoilerExpanded) {
                                    UiText.get(context, "Скрыть разбор занятости микрофона ▲", "Hide microphone occupant details ▲")
                                } else {
                                    UiText.get(context, "Кто занял микрофон? (тип и кандидаты) ▼", "Who claimed the microphone? (type & candidates) ▼")
                                }
                            )
                        }
                        val currentMicReport = micReport
                        if (micSpoilerExpanded && currentMicReport != null) {
                            Text(
                                currentMicReport.headline(isRussian),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            for (line in currentMicReport.sessionLines(isRussian)) {
                                Text("• $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                            if (currentMicReport.candidates.isNotEmpty()) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Установленные приложения с правом микрофона (${currentMicReport.candidates.size}):",
                                        "Installed apps with granted microphone permission (${currentMicReport.candidates.size}):"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                for (cand in currentMicReport.candidates.take(6)) {
                                    val netTag = if (cand.hasInternet) UiText.get(context, " · +Интернет", " · +Internet") else ""
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${cand.label}$netTag",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = { AppPermissionAuditInspector.openAppPermissions(context, cand.packageName) },
                                            modifier = Modifier.heightIn(min = 36.dp)
                                        ) {
                                            Text(UiText.get(context, "Права", "Perms"))
                                        }
                                    }
                                }
                            }
                            Text(
                                currentMicReport.androidLimit(isRussian),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Button(
                                onClick = { AppPermissionAuditInspector.openPrivacyDashboard(context) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) {
                                Text(UiText.get(context, "Privacy Dashboard Android (точное имя ПП)", "Android Privacy Dashboard (exact app name)"))
                            }
                        }
                    }
                }
            }
            Text(
                UiText.get(
                    context,
                    "Звук обрабатывается на устройстве. Аудиофайлы не создаются.",
                    "Audio is processed on this device. No audio files are created."
                ),
                style = MaterialTheme.typography.bodySmall
            )
            if (detailedView) {
                mainsHzHint?.let { hz ->
                    Text(
                        UiText.get(
                            context,
                            "Сетевая наводка региона: $hz Гц (гармоники ${hz * 2}/${hz * 3} Гц)",
                            "Regional mains reference: $hz Hz (${hz * 2}/${hz * 3} Hz harmonics)"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                state.selectedSource?.let { source ->
                    Text(
                        UiText.get(context, "Выбранный источник записи: ${source.name}", "Selected recording source: ${source.name}"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(context, "Источник не гарантирует отсутствия аппаратной обработки.", "The source does not guarantee absence of hardware processing."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Text(UiText.get(context, "Порог уровня: ${state.thresholdDbfs.toInt()} dBFS", "Level threshold: ${state.thresholdDbfs.toInt()} dBFS"))
            val thresholdLabel = UiText.get(context, "Порог уровня", "Level threshold")
            val thresholdState = "${state.thresholdDbfs.toInt()} dBFS"
            Slider(
                value = state.thresholdDbfs,
                onValueChange = onThresholdChanged,
                valueRange = -60f..-10f,
                steps = 9,
                enabled = !state.isCapturing,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = thresholdLabel
                    stateDescription = thresholdState
                }
            )
            Text(
                UiText.get(
                    context,
                    "Настройте порог RMS до запуска. По уровню сигнала нельзя определить источник звука.",
                    "Set the RMS threshold before starting. The signal level cannot identify the sound source."
                ),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(
                onClick = { if (!autoCalibrating) autoCalibrating = true },
                enabled = !autoCalibrating,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
            ) {
                Text(
                    if (autoCalibrating) {
                        UiText.get(context, "Автокалибровка фона: ${autoCalibCountdown} с…", "Auto-calibrating room floor: ${autoCalibCountdown}s…")
                    } else {
                        UiText.get(context, "Автокалибровка фона комнаты (3 с)", "Auto-calibrate room noise floor (3s)")
                    }
                )
            }
            autoCalibSummary?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Button(
                onClick = onPrimaryAction,
                enabled = !state.isStopping && !state.isMicHoldActive,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    when {
                        state.isMeasuringActive || (state.isCapturing && !state.isMicHoldActive) -> UiText.get(context, "Остановить измерение")
                        !state.permissionGranted -> UiText.get(context, "Разрешить микрофон")
                        else -> UiText.get(context, "Начать измерение")
                    }
                )
            }
            if (detailedView || state.isMicHoldActive) {
                val micHoldAssessment = MicHoldEvaluator.evaluate(android.os.Build.VERSION.SDK_INT)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            UiText.get(context, "Удержание микрофона (opt-in)", "Microphone hold (opt-in)"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            micHoldAssessment.summary(isRussian),
                            style = MaterialTheme.typography.bodySmall
                        )
                        state.micHoldStatus?.let { holdMsg ->
                            Text(holdMsg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        Button(
                            onClick = onToggleMicHold,
                            enabled = !state.isStopping && !state.isMeasuringActive,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(
                                when {
                                    state.isMicHoldActive -> UiText.get(context, "Отпустить микрофон", "Release microphone")
                                    !state.permissionGranted -> UiText.get(context, "Разрешить микрофон", "Grant microphone")
                                    else -> UiText.get(context, "Удерживать микрофон", "Hold microphone")
                                }
                            )
                        }
                    }
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val locale = if (isRussian) Locale("ru", "RU") else Locale.US
                    Text(
                        UiText.get(context, "Калибровка фона комнаты", "Room noise-floor calibration"),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Button(
                        onClick = onCycleCalibrationDuration,
                        enabled = !state.noiseFloor.isCalibrating,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Длительность: ${state.noiseFloor.durationSec} с · изменить",
                                "Duration: ${state.noiseFloor.durationSec} s · change"
                            )
                        )
                    }
                    if (state.isMeasuringActive) {
                        Button(
                            onClick = onToggleNoiseCalibration,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            val pct = (state.noiseFloor.progress * 100).toInt()
                            Text(
                                if (state.noiseFloor.isCalibrating) {
                                    UiText.get(context, "Отмена калибровки ($pct%)", "Cancel calibration ($pct%)")
                                } else {
                                    UiText.get(
                                        context,
                                        "Замерить фон (${state.noiseFloor.durationSec} с)",
                                        "Calibrate floor (${state.noiseFloor.durationSec} s)"
                                    )
                                }
                            )
                        }
                    }
                    state.noiseFloor.baselineDbfs?.let { base ->
                        val baseText = "%.1f".format(locale, base)
                        Text(
                            UiText.get(context, "Базовый фон: $baseText dBFS", "Baseline floor: $baseText dBFS"),
                            style = MaterialTheme.typography.bodySmall
                        )
                        state.noiseFloor.deltaDb(state.dbfs)?.let { delta ->
                            val sign = if (delta >= 0.0) "+" else ""
                            val deltaText = "%.1f".format(locale, delta)
                            Text(
                                UiText.get(context, "Отклонение от фона: $sign$deltaText dB", "Delta from floor: $sign$deltaText dB"),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Button(
                            onClick = onClearNoiseCalibration,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Сбросить фон", "Reset baseline"))
                        }
                    }
                }
            }
            if (state.beaconScan != null || state.beaconRules.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val locale = if (isRussian) Locale("ru", "RU") else Locale.US
                        Text(
                            UiText.get(context, "Полоса УЗ-маяков (>= 17,5 кГц)", "Ultrasonic beacon band (>= 17.5 kHz)"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        when (val scan = state.beaconScan) {
                            is BeaconScanResult.UnsupportedSampleRate -> Text(
                                UiText.get(
                                    context,
                                    "Недоступно при текущей частоте ${scan.sampleRateHz} Гц (требуется >= 44,1 кГц).",
                                    "Unavailable at ${scan.sampleRateHz} Hz (requires >= 44.1 kHz)."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            BeaconScanResult.HardwareUnsupported -> Text(
                                UiText.get(
                                    context,
                                    "Анализ УЗ-маяков отключён: устройство сообщает об отсутствии аппаратной поддержки near-ultrasound на микрофоне.",
                                    "Ultrasonic beacon analysis is disabled: this device reports no hardware near-ultrasound microphone support."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            BeaconScanResult.Quiet -> Text(
                                UiText.get(
                                    context,
                                    "Анализируются только бины >= 17,5 кГц: устойчивых узких пиков нет.",
                                    "Evaluating bins >= 17.5 kHz only: no persistent narrowband peaks."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            is BeaconScanResult.Detected -> {
                                val d = scan.detection
                                val khz = "%.2f".format(locale, d.frequencyHz / 1000.0)
                                val snr = "%.1f".format(locale, d.snrDb)
                                val kindText = when (d.kind) {
                                    BeaconSignalKind.STEADY_TONE -> UiText.get(context, "ровный тон", "steady tone")
                                    BeaconSignalKind.MODULATED_BEACON -> UiText.get(context, "модулированный сигнал", "modulated signal")
                                }
                                val classification = UltrasonicSignalClassifier.classify(ultrasonicHistory.toList(), d.kind)
                                val matchedRule = state.beaconRules.firstOrNull { it.matches(d.frequencyHz) }
                                val attribution = UltrasonicBeaconIdentifier.identify(
                                    detection = d,
                                    classification = classification,
                                    history = ultrasonicHistory.toList(),
                                    matchedRule = matchedRule
                                )
                                var beaconDetailsExpanded by remember(detailedView) { mutableStateOf(detailedView) }
                                StatusPill(
                                    text = "${attribution.headline(isRussian)} (${attribution.confidencePercent}%)",
                                    tone = when {
                                        attribution.isLikelyThreat -> StatusTone.ALERT
                                        attribution.family == UltrasonicBeaconFamily.PSU_DISPLAY_CARRIER -> StatusTone.OK
                                        else -> StatusTone.WARN
                                    }
                                )
                                Text(
                                    text = attribution.summary(isRussian),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { beaconDetailsExpanded = !beaconDetailsExpanded },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                                ) {
                                    val count = attribution.reasons(isRussian).size
                                    Text(
                                        if (beaconDetailsExpanded) {
                                            UiText.get(context, "Скрыть идентификацию и параметры маяка ▲", "Hide beacon identification & parameters ▲")
                                        } else {
                                            UiText.get(context, "Подробный разбор маяка ($count парам.) ▼", "Beacon identification details ($count) ▼")
                                        }
                                    )
                                }
                                if (beaconDetailsExpanded) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            for (reason in attribution.reasons(isRussian)) {
                                                Text("• $reason", style = MaterialTheme.typography.bodySmall)
                                            }
                                            Text(
                                                UiText.get(context, "Что делать: ", "Next step: ") + attribution.advice(isRussian),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                attribution.honestLimit(isRussian),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (d.action == BeaconAction.IGNORE) {
                                    Text(
                                        UiText.get(
                                            context,
                                            "Игнорируется правилом: $khz кГц ($kindText · SNR $snr dB).",
                                            "Ignored by rule: $khz kHz ($kindText · SNR $snr dB)."
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                } else {
                                    Text(
                                        UiText.get(
                                            context,
                                            "Обнаружен ВЧ-пик: $khz кГц ($kindText · SNR $snr dB)",
                                            "HF peak detected: $khz kHz ($kindText · SNR $snr dB)"
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        UiText.get(
                                            context,
                                            "Узкий пик может исходить от блока питания или экрана, а не от маяка.",
                                            "A narrow peak may come from electronics or a display rather than a tracker."
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Button(
                                        onClick = { onPreviewBeaconPitchDown(d) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(UiText.get(context, "Прослушать пик (pitch-down)", "Audible preview (pitch-down)"))
                                    }
                                    Button(
                                        onClick = { onLogBeacon(d) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(UiText.get(context, "Записать пик в журнал", "Log peak to journal"))
                                    }
                                    Button(
                                        onClick = { onIgnoreBeacon(d.frequencyHz) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            UiText.get(
                                                context,
                                                "Запомнить помеху комнаты (игнор $khz кГц ±150 Гц)",
                                                "Remember room hum (ignore $khz kHz ±150 Hz)"
                                            )
                                        )
                                    }
                                }
                            }
                            null -> Unit
                        }
                        if (state.beaconRules.isNotEmpty()) {
                            Text(
                                UiText.get(
                                    context,
                                    "Сохранённые помехи комнаты (beacon_rules):",
                                    "Saved room interference rules (beacon_rules):"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            for (rule in state.beaconRules) {
                                val ruleKhz = "%.2f".format(locale, rule.frequencyHz / 1000.0)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$ruleKhz ${if (isRussian) "кГц" else "kHz"} ±${rule.toleranceHz.toInt()} ${if (isRussian) "Гц" else "Hz"} · ${rule.action.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = { onRemoveBeaconRule(rule.frequencyHz) },
                                        modifier = Modifier.heightIn(min = 36.dp)
                                    ) {
                                        Text(UiText.get(context, "Убрать", "Remove"))
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = onClearBeaconRules,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Сбросить все исключения (${state.beaconRules.size})",
                                        "Clear all ignored rules (${state.beaconRules.size})"
                                    )
                                )
                            }
                        }
                    }
                }
            }
            state.summary.peakDbfs?.let { value ->
                val peak = "%.1f".format(if (isRussian) Locale("ru", "RU") else Locale.US, value)
                Text(
                    UiText.get(
                        context,
                        "Пиковый RMS · $peak dBFS. Пересечений порога — ${state.summary.crossings}",
                        "Peak RMS · $peak dBFS. Threshold crossings · ${state.summary.crossings}"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (measuredRate != null && state.spectrum.isNotEmpty()) {
                val upperHz = SpectrumAnalyzer.maxFrequency(measuredRate)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        UiText.get(context, "История спектра · водопад", "Spectrum history · waterfall"),
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (state.maskingInterventionsCount > 0) {
                        StatusPill(
                            text = UiText.get(
                                context,
                                "Маскировок: ${state.maskingInterventionsCount}",
                                "Masked: ${state.maskingInterventionsCount}"
                            ),
                            tone = StatusTone.OK
                        )
                    }
                }
                SpectrumWaterfall(
                    history = state.waterfallHistory,
                    maxFrames = waterfallMaxFrames,
                    modes = state.waterfallModes
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WaterfallLegendDot(color = MaterialTheme.colorScheme.primary, label = UiText.get(context, "Фон", "Ambient"))
                    WaterfallLegendDot(color = androidx.compose.ui.graphics.Color(0xFFEF4444), label = UiText.get(context, "ВЧ/УЗ", "HF/US"))
                    WaterfallLegendDot(color = androidx.compose.ui.graphics.Color(0xFFF8FAFC), label = UiText.get(context, "Маскировка", "Masking"))
                    WaterfallLegendDot(color = androidx.compose.ui.graphics.Color(0xFFF59E0B), label = UiText.get(context, "Фильтр ОС", "OS filter"))
                }
                Text(
                    UiText.get(context, "Эквалайзер · 80–$upperHz Гц", "Spectrum · 80–$upperHz Hz"),
                    style = MaterialTheme.typography.labelLarge
                )
                SpectrumBars(state.spectrum)
                if (detailedView) {
                    val inputReport = AudioInputResponseReport.build(
                        sampleRateHz = measuredRate,
                        sourceLabel = state.selectedSource?.name ?: "N/A",
                        band = state.ultrasonicBand,
                        hardwareNearUltrasoundSupported = state.hardwareNearUltrasoundSupported
                    )
                    Text(inputReport.summary(isRussian), style = MaterialTheme.typography.bodySmall)
                    Text(inputReport.lowFrequencySummary(isRussian), style = MaterialTheme.typography.bodySmall)
                    val responseAssessment = MicrophoneResponseEvaluator.evaluate(
                        sampleRateHz = measuredRate,
                        bandLabels = SpectrumAnalyzer.bandLabels(measuredRate),
                        spectrumDbfs = state.spectrum,
                        hardwareNearUltrasoundSupported = state.hardwareNearUltrasoundSupported
                    )
                    Text(responseAssessment.summary(isRussian), style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = onCycleFftWindow,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Окно FFT: ${state.fftWindow.name} · изменить",
                                "FFT window: ${state.fftWindow.name} · change"
                            )
                        )
                    }
                    Button(
                        onClick = onCycleUltrasonicBand,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Полоса УЗ: ${state.ultrasonicBand.label(true)} · изменить",
                                "Ultrasonic band: ${state.ultrasonicBand.label(false)} · change"
                            )
                        )
                    }
                    Button(
                        onClick = onCycleCalibrationTone,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Тестовый тон (слышимый): ${state.selectedTone.label} · изменить",
                                "Test tone (audible): ${state.selectedTone.label} · change"
                            )
                        )
                    }
                    Button(
                        onClick = onPlayCalibrationTone,
                        enabled = !state.isStopping,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Воспроизвести тон ${state.selectedTone.label} (0,8 с)",
                                "Play ${state.selectedTone.label} tone (0.8 s)"
                            )
                        )
                    }
                    Button(
                        onClick = onSaveSpectrogramSnapshot,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Сохранить снимок спектрограммы (SAF)", "Save spectrogram snapshot (SAF)"))
                    }
                    Button(
                        onClick = onCopySpectrogramSnapshot,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Копировать снимок (защищённый буфер)", "Copy snapshot (sensitive clipboard)"))
                    }
                    state.snapshotStatus?.let { snapMsg ->
                        Text(snapMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Button(
                        onClick = onTogglePeakHold,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (state.peakHoldEnabled) UiText.get(context, "Peak Hold: ВКЛ", "Peak Hold: ON")
                            else UiText.get(context, "Peak Hold: ВЫКЛ", "Peak Hold: OFF")
                        )
                    }
                    if (state.peakHoldEnabled && state.peakHoldBands.isNotEmpty()) {
                        val peakSummary = state.peakHoldBands.joinToString(" · ") { "%.0f".format(Locale.US, it) }
                        Text(
                            UiText.get(context, "Максимумы полос (dB): $peakSummary", "Band peaks (dB): $peakSummary"),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(
                            onClick = onResetPeakHold,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Сбросить Peak Hold", "Reset Peak Hold"))
                        }
                    }
                }
                if (detailedView) {
                    Text(
                        UiText.get(context, "Верхняя граница зависит от микрофона и аудиотракта; 48 кГц не гарантируют чувствительность к ультразвуку."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    SpectrumAnalyzer.bandLabels(measuredRate).zip(state.spectrum).forEach { (band, level) ->
                        Text(
                            UiText.get(context, "$band Гц: ${"%.0f".format(level)} dBFS", "$band Hz: ${"%.0f".format(level)} dBFS"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onResetAcoustic,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить настройки акустики", "Reset acoustic settings"))
            }
        }
    }
}

@Composable
private fun WaterfallLegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.height(8.dp).width(8.dp)) {
            drawCircle(color = color)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SpectrumWaterfall(
    history: List<List<Double>>,
    maxFrames: Int = StorageBudgetCatalog.SPECTRUM_WATERFALL_MAX_FRAMES,
    modes: List<WaterfallFrameMode> = emptyList()
) {
    val context = LocalContext.current
    val signalColor = MaterialTheme.colorScheme.primary
    val threatColor = androidx.compose.ui.graphics.Color(0xFFEF4444)
    val maskingColor = androidx.compose.ui.graphics.Color(0xFFF8FAFC)
    val filteredColor = androidx.compose.ui.graphics.Color(0xFFF59E0B)
    val backgroundColor = MaterialTheme.colorScheme.surfaceVariant
    val bound = maxFrames.coerceAtLeast(1)
    val description = UiText.get(
        context,
        "История спектра: ${history.size} из $bound кадров",
        "Spectrum history: ${history.size} of $bound frames"
    )
    Canvas(modifier = Modifier.fillMaxWidth().height(152.dp).semantics { contentDescription = description }) {
        drawRect(color = backgroundColor, size = size)
        if (history.isEmpty()) return@Canvas
        val rowHeight = size.height / bound.toFloat()
        val modeOffset = history.size - modes.size
        for (rowIndex in history.indices) {
            val values = history[rowIndex]
            if (values.isNotEmpty()) {
                val modeIdx = rowIndex - modeOffset
                val mode = if (modeIdx in modes.indices) modes[modeIdx] else WaterfallFrameMode.NORMAL
                val rowColor = when (mode) {
                    WaterfallFrameMode.NORMAL -> signalColor
                    WaterfallFrameMode.THREAT_US -> threatColor
                    WaterfallFrameMode.MASKING_ACTIVE -> maskingColor
                    WaterfallFrameMode.DEVICE_FILTERED -> filteredColor
                }
                val cellWidth = size.width / values.size
                val y = size.height - (history.size - rowIndex) * rowHeight
                for (columnIndex in values.indices) {
                    val dbfs = values[columnIndex]
                    val intensity = ((dbfs + 100.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
                    val alpha = when (mode) {
                        WaterfallFrameMode.MASKING_ACTIVE -> 0.45f + intensity * 0.55f
                        WaterfallFrameMode.THREAT_US -> 0.25f + intensity * 0.75f
                        WaterfallFrameMode.DEVICE_FILTERED -> 0.14f + intensity * 0.46f
                        WaterfallFrameMode.NORMAL -> 0.08f + intensity * 0.92f
                    }
                    drawRect(
                        color = rowColor.copy(alpha = alpha),
                        topLeft = Offset(columnIndex * cellWidth, y),
                        size = Size(cellWidth + 0.5f, rowHeight + 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SpectrumBars(values: List<Double>) {
    val context = LocalContext.current
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val description = UiText.get(
        context,
        "График спектра: ${values.size} полос",
        "Spectrum chart: ${values.size} bands"
    )
    Canvas(modifier = Modifier.fillMaxWidth().height(104.dp).padding(vertical = 8.dp).semantics { contentDescription = description }) {
        if (values.isEmpty()) return@Canvas
        drawRect(color = trackColor, size = size)
        val gap = size.width * 0.012f
        val barWidth = (size.width - gap * (values.size - 1)) / values.size
        for (index in values.indices) {
            val dbfs = values[index]
            val normalized = ((dbfs + 100.0) / 100.0).coerceIn(0.03, 1.0).toFloat()
            val barHeight = size.height * normalized
            drawRect(
                color = barColor,
                topLeft = Offset(x = index * (barWidth + gap), y = size.height - barHeight),
                size = Size(width = barWidth, height = barHeight)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AcousticScreenIdleDarkPreview() {
    MaterialTheme(colorScheme = sentinelDark) {
        AcousticScreen(
            state = AcousticUiState(),
            detailedView = false,
            onThresholdChanged = {},
            onPrimaryAction = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AcousticScreenLastReadingLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        val bands = listOf(-65.0, -52.0, -40.0, -34.0, -48.0, -60.0, -72.0, -80.0, -88.0, -92.0)
        AcousticScreen(
            state = AcousticUiState(
                permissionGranted = true,
                status = "Measurement stopped",
                dbfs = -36.4,
                sampleRate = 48_000,
                selectedSource = DiagnosticAudioSource.MIC,
                spectrum = bands,
                waterfallHistory = listOf(bands, bands),
                summary = AudioLevelSummary(peakDbfs = -28.2, crossings = 1)
            ),
            detailedView = true,
            onThresholdChanged = {},
            onPrimaryAction = {}
        )
    }
}
