package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun AcousticTriggerScreen(
    config: AcousticTriggerConfig,
    monitorConfig: BackgroundMonitorConfig,
    serviceState: MonitorServiceState,
    playbackState: ContinuousPlaybackState = ContinuousPlaybackState(),
    onUpdateConfig: (AcousticTriggerConfig) -> Unit,
    onToggleMonitorBarkInBackground: (Boolean) -> Unit,
    onToggleServiceRunning: () -> Unit,
    onTestResponseTone: () -> Unit,
    onToggleContinuousPlayback: () -> Unit = onTestResponseTone,
    onResetTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val stack = LocalDensity.current.fontScale > 1.3f
    val active = serviceState.isRunning && monitorConfig.monitorBarkTrigger

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Триггер: лай собаки / резкие импульсы", "Trigger: dog bark / sharp bursts"),
                helpTopicId = "trigger",
                trailing = {
                    StatusPill(
                        text = if (active) UiText.get(context, "Активен", "Active") else UiText.get(context, "Выкл", "Idle"),
                        tone = if (active) StatusTone.OK else StatusTone.NEUTRAL
                    )
                }
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val dbfsText = serviceState.lastDbfs?.let { String.format(Locale.US, "%.1f dBFS", it) }
                        ?: UiText.get(context, "нет данных", "idle")
                    Text(
                        UiText.get(
                            context,
                            "Срабатываний: ${serviceState.barkTriggers} · уровень: $dbfsText",
                            "Triggers: ${serviceState.barkTriggers} · level: $dbfsText"
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        UiText.get(
                            context,
                            "Отдельный детектор импульсов 300–2500 Гц (не смешивается с прослушкой и УЗ-маяками).",
                            "Dedicated 300–2500 Hz burst detector (independent from surveillance/ultrasonic triggers)."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            RowSwitch(
                label = UiText.get(
                    context,
                    "Включить триггер лая в фоновом мониторинге",
                    "Enable bark trigger in background monitor"
                ),
                checked = monitorConfig.monitorBarkTrigger,
                onCheckedChange = onToggleMonitorBarkInBackground
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Уведомления при срабатывании триггера",
                    "Notify when this trigger fires"
                ),
                checked = config.notifyOnTrigger,
                onCheckedChange = { onUpdateConfig(config.copy(notifyOnTrigger = it)) }
            )

            Text(
                UiText.get(
                    context,
                    "Порог срабатывания: ${config.thresholdDbfs.roundToInt()} dBFS",
                    "Trigger threshold: ${config.thresholdDbfs.roundToInt()} dBFS"
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = config.thresholdDbfs.toFloat(),
                onValueChange = { onUpdateConfig(config.copy(thresholdDbfs = it.toDouble())) },
                valueRange = -45f..-10f
            )

            Text(
                UiText.get(
                    context,
                    "Всплесков за 3 с: ${config.safeBursts} (1–10)",
                    "Bursts in 3s: ${config.safeBursts} (1–10)"
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = config.safeBursts.toFloat(),
                onValueChange = { onUpdateConfig(config.copy(minBurstsInWindow = it.roundToInt().coerceIn(1, 10))) },
                valueRange = 1f..10f,
                steps = 8
            )

            FlexibleTimingSlider(
                label = UiText.get(context, "Пауза (кулдаун)", "Cooldown"),
                spec = config.cooldownTiming,
                zeroButtonLabelRu = "Без паузы",
                zeroButtonLabelEn = "No pause",
                zeroSummaryRu = "Без паузы (0)",
                zeroSummaryEn = "No pause (0)",
                onChange = { nextSpec ->
                    onUpdateConfig(config.withCooldownTiming(nextSpec))
                }
            )

            SentinelDropdownButton(
                label = UiText.get(context, "Реакция", "Response"),
                options = TriggerResponseMode.entries.map { it to it.label(isRussian) },
                selected = config.responseMode,
                onSelect = { onUpdateConfig(config.copy(responseMode = it)) }
            )

            if (config.responseMode == TriggerResponseMode.EXTERNAL_MEDIA_APP) {
                SentinelDropdownButton(
                    label = UiText.get(context, "Источник музыки", "Media source"),
                    options = ExternalMediaTarget.entries.map { target ->
                        val installed = TriggerActionExecutor.isTargetAvailable(context, target)
                        val suffix = if (installed) "" else UiText.get(context, " (не найден)", " (not installed)")
                        target to (target.label(isRussian) + suffix)
                    },
                    selected = config.mediaTarget,
                    onSelect = { onUpdateConfig(config.copy(mediaTarget = it)) }
                )
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Переключаться на экран плеера (фокус)",
                        "Switch to music app window (focus)"
                    ),
                    checked = config.focusMediaApp,
                    onCheckedChange = { onUpdateConfig(config.copy(focusMediaApp = it)) }
                )
            }

            if (config.responseMode == TriggerResponseMode.HIGH_FREQ_TONE) {
                Text(
                    UiText.get(
                        context,
                        "Частота ВЧ/УЗ: ${String.format(Locale.US, "%.1f", config.safeHighFreqHz / 1000.0)} кГц (14,0–20,0 кГц)",
                        "HF/US frequency: ${String.format(Locale.US, "%.1f", config.safeHighFreqHz / 1000.0)} kHz (14.0–20.0 kHz)"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = config.safeHighFreqHz.toFloat(),
                    onValueChange = { hz ->
                        val stepped = ((hz / 100f).roundToInt() * 100).coerceIn(14_000, 20_000)
                        onUpdateConfig(config.copy(highFreqHz = stepped))
                    },
                    valueRange = 14_000f..20_000f
                )
                SentinelDropdownButton(
                    label = UiText.get(context, "Форма волны", "Waveform"),
                    options = HfWaveformMode.entries.map { it to it.label(isRussian) },
                    selected = config.hfWaveform,
                    onSelect = { onUpdateConfig(config.copy(hfWaveform = it)) }
                )
            }

            if (config.responseMode != TriggerResponseMode.NOTIFY_ONLY &&
                config.responseMode != TriggerResponseMode.EXTERNAL_MEDIA_APP
            ) {
                FlexibleTimingSlider(
                    label = UiText.get(context, "Длительность сигнала", "Signal duration"),
                    spec = config.durationTiming,
                    zeroButtonLabelRu = "∞ Бесконечно",
                    zeroButtonLabelEn = "∞ Infinite",
                    zeroSummaryRu = "Бесконечно (∞)",
                    zeroSummaryEn = "Continuous (∞)",
                    onChange = { nextSpec ->
                        onUpdateConfig(config.withDurationTiming(nextSpec))
                    }
                )
                Text(
                    UiText.get(
                        context,
                        "Громкость ответа: ${config.maxVolumePercent}% (макс. 85%)",
                        "Response volume: ${config.maxVolumePercent}% (max 85%)"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = config.maxVolumePercent.toFloat(),
                    onValueChange = { onUpdateConfig(config.copy(maxVolumePercent = it.roundToInt())) },
                    valueRange = 10f..85f
                )
                Button(
                    onClick = onToggleContinuousPlayback,
                    colors = if (playbackState.isPlaying) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        if (playbackState.isPlaying) {
                            UiText.get(context, "Остановить проигрывание", "Stop continuous playback")
                        } else {
                            UiText.get(context, "Включить постоянное проигрывание (∞)", "Start continuous playback (∞)")
                        }
                    )
                }
            }

            if (stack) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onToggleServiceRunning,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (serviceState.isRunning) UiText.get(context, "Остановить фоновый мониторинг", "Stop background monitor")
                            else UiText.get(context, "Запустить фоновый мониторинг", "Start background monitor")
                        )
                    }
                    if (config.responseMode != TriggerResponseMode.NOTIFY_ONLY) {
                        OutlinedButton(
                            onClick = onTestResponseTone,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Тест реакции", "Test reaction"))
                        }
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                ) {
                    Button(
                        onClick = onToggleServiceRunning,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (serviceState.isRunning) UiText.get(context, "Стоп мониторинг", "Stop monitor")
                            else UiText.get(context, "Старт в фоне", "Start monitor"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (config.responseMode != TriggerResponseMode.NOTIFY_ONLY) {
                        OutlinedButton(
                            onClick = onTestResponseTone,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                        ) {
                            Text(UiText.get(context, "Тест реакции", "Test"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onResetTrigger,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить триггер лая", "Reset bark trigger"))
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Text(
                    UiText.get(
                        context,
                        "Честное ограничение: динамик телефона ослабляет сигнал выше 16–18 кГц и не заменяет аппаратный отпугиватель. Не включайте высокую громкость рядом с ушами, детьми и спокойными животными.",
                        "Honest limit: smartphone speakers roll off above 16–18 kHz and cannot replace dedicated hardware. Avoid high volume near ears, children or calm pets."
                    ),
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
