package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.sentinel.android.cell.CellAutoVerifyConfig
import dev.sentinel.android.cell.CellBlacklistEvaluator
import dev.sentinel.android.cell.CellBlacklistRulesConfig
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun AppearanceAndBehaviorCard(
    themeMode: SentinelThemeMode,
    palette: SentinelPalette,
    detailedView: Boolean,
    overviewHeaderStyle: OverviewHeaderStyle = OverviewHeaderStyle.TACTICAL_BAR,
    neighborSpoilerThreshold: Int?,
    onSelectThemeMode: (SentinelThemeMode) -> Unit,
    onSelectPalette: (SentinelPalette) -> Unit,
    onDetailedViewChanged: (Boolean) -> Unit,
    onSelectOverviewHeaderStyle: (OverviewHeaderStyle) -> Unit = {},
    onSelectNeighborSpoiler: (Int?) -> Unit,
    onResetAppearance: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val stack = LocalDensity.current.fontScale > 1.3f

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Оформление и темы", "Appearance & themes"),
                helpTopicId = "appearance"
            )

            Text(
                UiText.get(context, "Режим яркости", "Brightness mode"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (stack) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (mode in SentinelThemeMode.entries) {
                        ThemeModeChip(
                            label = mode.label(isRussian),
                            selected = themeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                ) {
                    for (mode in SentinelThemeMode.entries) {
                        ThemeModeChip(
                            label = mode.label(isRussian),
                            selected = themeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }

            Text(
                UiText.get(context, "Цветовая палитра", "Color palette"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val palettes = SentinelPalette.entries
            if (stack) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (item in palettes) {
                        PaletteSwatchCard(
                            palette = item,
                            selected = palette == item,
                            isRussian = isRussian,
                            onClick = { onSelectPalette(item) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (pair in palettes.chunked(2)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                        ) {
                            PaletteSwatchCard(
                                palette = pair[0],
                                selected = palette == pair[0],
                                isRussian = isRussian,
                                onClick = { onSelectPalette(pair[0]) },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            if (pair.size > 1) {
                                PaletteSwatchCard(
                                    palette = pair[1],
                                    selected = palette == pair[1],
                                    isRussian = isRussian,
                                    onClick = { onSelectPalette(pair[1]) },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            SentinelDropdownButton(
                label = UiText.get(context, "Стиль шапки «Обзора»", "Overview header style"),
                options = OverviewHeaderStyle.entries.map { it to it.label(isRussian) },
                selected = overviewHeaderStyle,
                onSelect = onSelectOverviewHeaderStyle
            )

            RowSwitch(
                label = UiText.get(
                    context,
                    "Подробный / инженерный вид (FFT, MCC, квоты)",
                    "Detailed / engineering view (FFT, MCC, quotas)"
                ),
                checked = detailedView,
                onCheckedChange = onDetailedViewChanged
            )

            RowSwitch(
                label = UiText.get(
                    context,
                    "Сворачивать соседние соты под спойлер",
                    "Collapse neighbor cells under a spoiler"
                ),
                checked = neighborSpoilerThreshold != null,
                onCheckedChange = { enabled ->
                    onSelectNeighborSpoiler(
                        if (enabled) StorageBudgetCatalog.DEFAULT_NEIGHBOR_SPOILER_THRESHOLD else null
                    )
                }
            )
            if (neighborSpoilerThreshold != null) {
                Text(
                    text = if (neighborSpoilerThreshold == 0) {
                        UiText.get(context, "Порог спойлера: всегда под спойлер (0)", "Spoiler threshold: always collapsed (0)")
                    } else {
                        UiText.get(context, "Порог спойлера: если больше $neighborSpoilerThreshold сот", "Spoiler threshold: collapse if > $neighborSpoilerThreshold cells")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = neighborSpoilerThreshold.coerceIn(0, 20).toFloat(),
                    onValueChange = { onSelectNeighborSpoiler(it.roundToInt().coerceIn(0, 20)) },
                    valueRange = 0f..20f
                )
            }

            OutlinedButton(
                onClick = onResetAppearance,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить оформление и вид", "Reset appearance & view"))
            }
        }
    }
}

@Composable
internal fun BackgroundMonitoringCard(
    monitorConfig: BackgroundMonitorConfig,
    serviceState: MonitorServiceState,
    offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    onUpdateConfig: (BackgroundMonitorConfig) -> Unit,
    onRequestAllPermissions: () -> Unit = {},
    onToggleServiceRunning: () -> Unit,
    onOpenAirplaneSettings: () -> Unit,
    onResetMonitoring: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val startup = monitorConfig.startupPermissions

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Фоновый мониторинг и старт", "Background monitor & startup"),
                helpTopicId = "monitoring",
                trailing = {
                    StatusPill(
                        text = when {
                            serviceState.micSilencedByOtherApp -> UiText.get(context, "Перехвачен", "Silenced")
                            serviceState.isRunning -> UiText.get(context, "Активен", "Running")
                            else -> UiText.get(context, "Выкл", "Off")
                        },
                        tone = when {
                            serviceState.micSilencedByOtherApp -> StatusTone.ALERT
                            serviceState.isRunning -> StatusTone.OK
                            else -> StatusTone.NEUTRAL
                        }
                    )
                }
            )

            if (serviceState.micSilencedByOtherApp) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Android заглушил микрофон Sentinel — другое приложение перехватило запись (приходят нули).",
                            "Android silenced Sentinel's microphone — another app holds capture priority (receiving zeros)."
                        ),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            SentinelDropdownButton(
                label = UiText.get(context, "Источник микрофона", "Microphone source"),
                options = AudioCaptureSourcePreference.entries.map { it to it.label(isRussian) },
                selected = monitorConfig.micCaptureSource,
                onSelect = { onUpdateConfig(monitorConfig.copy(micCaptureSource = it)) }
            )
            Text(
                UiText.get(
                    context,
                    "UNPROCESSED — честный сырой ВЧ без АРУ; MIC с предусилением — выше чувствительность к слабым ВЧ-пикам (+12…20 dB).",
                    "UNPROCESSED gives flat raw HF without AGC; MIC boosted increases sensitivity to weak HF peaks (+12..20 dB)."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            RowSwitch(
                label = UiText.get(
                    context,
                    "Спрашивать недостающие разрешения при старте",
                    "Prompt for missing permissions on startup"
                ),
                checked = startup.promptOnStartup && !startup.rememberChoice,
                onCheckedChange = { enabled ->
                    onUpdateConfig(
                        monitorConfig.copy(
                            startupPermissions = startup.copy(
                                promptOnStartup = enabled,
                                rememberChoice = !enabled
                            )
                        )
                    )
                }
            )

            if (startup.promptOnStartup && !startup.rememberChoice) {
                FlexibleTimingSlider(
                    label = UiText.get(context, "Задержка при старте", "Startup prompt delay"),
                    spec = startup.delayTiming,
                    zeroButtonLabelRu = "Сразу (0)",
                    zeroButtonLabelEn = "Now (0)",
                    zeroSummaryRu = "Сразу (0 с)",
                    zeroSummaryEn = "Immediately (0 s)",
                    onChange = { nextSpec ->
                        onUpdateConfig(
                            monitorConfig.copy(startupPermissions = startup.withDelayTiming(nextSpec))
                        )
                    }
                )
            }

            OutlinedButton(
                onClick = onRequestAllPermissions,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    UiText.get(
                        context,
                        "Запросить разрешения сейчас (Микрофон / Гео / Уведомления)",
                        "Request permissions now (Mic / Location / Notifications)"
                    )
                )
            }

            RowSwitch(
                label = UiText.get(
                    context,
                    "Автостарт спектра сразу при наличии / выдаче микрофона",
                    "Auto-start spectrum whenever mic permission is granted"
                ),
                checked = monitorConfig.autoStartSpectrumOnMicGrant,
                onCheckedChange = { onUpdateConfig(monitorConfig.copy(autoStartSpectrumOnMicGrant = it)) }
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Постоянная работа спектра и микрофона в фоне (по умолчанию)",
                    "Keep spectrum & microphone running in background (default)"
                ),
                checked = monitorConfig.backgroundMonitoringEnabled,
                onCheckedChange = { onUpdateConfig(monitorConfig.copy(backgroundMonitoringEnabled = it)) }
            )
            FlexibleTimingSlider(
                label = UiText.get(context, "Запись истории спектра в журнал", "Log spectrum history to journal"),
                spec = monitorConfig.spectrumJournalTiming,
                zeroButtonLabelRu = "Только пики",
                zeroButtonLabelEn = "Peaks only",
                zeroSummaryRu = "Только пики и ВЧ/УЗ",
                zeroSummaryEn = "Peaks & HF/US only",
                onChange = { nextSpec ->
                    onUpdateConfig(monitorConfig.withSpectrumJournalTiming(nextSpec))
                }
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Уведомления о тревогах и событиях (глобально)",
                    "Alert & event notifications (global master)"
                ),
                checked = monitorConfig.notificationsEnabled,
                onCheckedChange = { onUpdateConfig(monitorConfig.copy(notificationsEnabled = it)) }
            )
            if (monitorConfig.notificationsEnabled) {
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Уведомления о занятии камеры",
                        "Camera occupancy notifications"
                    ),
                    checked = monitorConfig.cameraAlertsNotify,
                    onCheckedChange = { onUpdateConfig(monitorConfig.copy(cameraAlertsNotify = it)) }
                )
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Уведомления об аномалиях базовых станций",
                        "Cell tower anomaly notifications"
                    ),
                    checked = monitorConfig.cellAlertsNotify,
                    onCheckedChange = { onUpdateConfig(monitorConfig.copy(cellAlertsNotify = it)) }
                )
                SentinelDropdownButton(
                    label = UiText.get(context, "Всплывающий баннер тревоги", "Alert popup banner"),
                    options = AlertPopupMode.entries.map { it to it.label(isRussian) },
                    selected = monitorConfig.alertPopupMode,
                    onSelect = { mode ->
                        onUpdateConfig(monitorConfig.copy(alertPopupMode = mode))
                    }
                )
            }
            RowSwitch(
                label = UiText.get(
                    context,
                    "Кнопка «Авиарежим» в уведомлении шторки",
                    "Airplane mode button in notification shade"
                ),
                checked = monitorConfig.alertAirplaneShortcut,
                onCheckedChange = { onUpdateConfig(monitorConfig.copy(alertAirplaneShortcut = it)) }
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Кнопка «Музыка / Шум» в уведомлении шторки",
                    "Music / Noise button in notification shade"
                ),
                checked = monitorConfig.alertMusicShortcut,
                onCheckedChange = { onUpdateConfig(monitorConfig.copy(alertMusicShortcut = it)) }
            )

            // Self-audio & system/app notification filter section
            val selfFilter = monitorConfig.selfAudioFilter
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (selfFilter.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Фильтр уведомлений и звуков телефона",
                                "Phone notification & self-audio filter"
                            ),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (serviceState.suppressedSelfAudioCount > 0) {
                                UiText.get(context, "Отфильтровано: ${serviceState.suppressedSelfAudioCount}", "Filtered: ${serviceState.suppressedSelfAudioCount}")
                            } else if (selfFilter.enabled) {
                                UiText.get(context, "ВКЛ", "ON")
                            } else {
                                UiText.get(context, "ВЫКЛ", "OFF")
                            },
                            tone = if (selfFilter.enabled) StatusTone.OK else StatusTone.NEUTRAL
                        )
                    }
                    Text(
                        UiText.get(
                            context,
                            "Исключает системные и прочие уведомления (мессенджеры, SMS, звонки, медиа и звуки самого Sentinel) из акустических проверок, калибровки и триггеров без лишних разрешений.",
                            "Excludes system/app notifications (messengers, SMS, calls, media, and Sentinel's own sounds) from acoustic checks, calibration, and triggers with zero extra permissions."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!serviceState.activeSelfAudioFilterReason.isNullOrBlank()) {
                        Text(
                            UiText.get(
                                context,
                                "Сейчас подавляется: ${serviceState.activeSelfAudioFilterReason}",
                                "Currently suppressing: ${serviceState.activeSelfAudioFilterReason}"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    RowSwitch(
                        label = UiText.get(
                            context,
                            "Исключать уведомления и звуки телефона из проверок",
                            "Exclude phone notifications & sounds from checks"
                        ),
                        checked = selfFilter.enabled,
                        onCheckedChange = {
                            onUpdateConfig(monitorConfig.copy(selfAudioFilter = selfFilter.copy(enabled = it)))
                        }
                    )
                    if (selfFilter.enabled) {
                        RowSwitch(
                            label = UiText.get(
                                context,
                                "Системные и app-уведомления (SMS, мессенджеры, UI)",
                                "System & app notifications (SMS, messengers, UI)"
                            ),
                            checked = selfFilter.ignoreSystemAndAppNotifications,
                            onCheckedChange = {
                                onUpdateConfig(
                                    monitorConfig.copy(
                                        selfAudioFilter = selfFilter.copy(ignoreSystemAndAppNotifications = it)
                                    )
                                )
                            }
                        )
                        RowSwitch(
                            label = UiText.get(
                                context,
                                "Звонки, рингтоны и будильники",
                                "Voice calls, ringtones & alarms"
                            ),
                            checked = selfFilter.ignoreRingtonesAlarmsAndCalls,
                            onCheckedChange = {
                                onUpdateConfig(
                                    monitorConfig.copy(
                                        selfAudioFilter = selfFilter.copy(ignoreRingtonesAlarmsAndCalls = it)
                                    )
                                )
                            }
                        )
                        RowSwitch(
                            label = UiText.get(
                                context,
                                "Медиа, музыка и видео на динамике телефона",
                                "Media, music & video on device speaker"
                            ),
                            checked = selfFilter.ignoreMediaPlayback,
                            onCheckedChange = {
                                onUpdateConfig(
                                    monitorConfig.copy(
                                        selfAudioFilter = selfFilter.copy(ignoreMediaPlayback = it)
                                    )
                                )
                            }
                        )
                        RowSwitch(
                            label = UiText.get(
                                context,
                                "Собственные звуки и алерты Sentinel",
                                "Sentinel's own alerts & masking sounds"
                            ),
                            checked = selfFilter.ignoreSentinelOwnAudio,
                            onCheckedChange = {
                                onUpdateConfig(
                                    monitorConfig.copy(
                                        selfAudioFilter = selfFilter.copy(ignoreSentinelOwnAudio = it)
                                    )
                                )
                            }
                        )
                        val graceSec = selfFilter.safeGraceMs / 1000.0
                        Text(
                            UiText.get(
                                context,
                                "Защитная пауза после уведомления (хвост эха): ${String.format(Locale.US, "%.1f", graceSec)} с",
                                "Post-notification grace tail (echo window): ${String.format(Locale.US, "%.1f", graceSec)} s"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = selfFilter.safeGraceMs.toFloat(),
                            onValueChange = { v ->
                                val rounded = ((v / 500f).roundToInt() * 500)
                                    .coerceIn(SelfAudioFilterConfig.MIN_GRACE_MS, SelfAudioFilterConfig.MAX_GRACE_MS)
                                onUpdateConfig(
                                    monitorConfig.copy(selfAudioFilter = selfFilter.copy(postSoundGraceMs = rounded))
                                )
                            },
                            valueRange = SelfAudioFilterConfig.MIN_GRACE_MS.toFloat()..SelfAudioFilterConfig.MAX_GRACE_MS.toFloat()
                        )
                    }
                }
            }
            if (!offlineOnly) {
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Онлайн-тайлы карт (OSM / Google / Яндекс)",
                        "Online map tiles (OSM / Google / Yandex)"
                    ),
                    checked = monitorConfig.onlineMapTilesEnabled,
                    onCheckedChange = { onUpdateConfig(monitorConfig.copy(onlineMapTilesEnabled = it)) }
                )
            }

            Button(
                onClick = onToggleServiceRunning,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(
                    if (serviceState.isRunning) UiText.get(context, "Остановить фоновый мониторинг", "Stop background monitoring")
                    else UiText.get(context, "Запустить фоновый мониторинг (уведомление)", "Start background monitoring (notification)")
                )
            }

            OutlinedButton(
                onClick = onOpenAirplaneSettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Быстрый переход в Авиарежим", "Quick open Airplane mode"))
            }

            OutlinedButton(
                onClick = onResetMonitoring,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить мониторинг и старт", "Reset monitor & startup"))
            }
        }
    }
}

@Composable
internal fun ReactionTriggerCard(
    title: String,
    subtitle: String,
    helpTopicId: String = "trigger_us",
    enabled: Boolean,
    notifyOnTrigger: Boolean = true,
    alertCount: Int,
    cooldownTiming: FlexibleTimingSpec,
    thresholdDbfs: Double? = null,
    ultrasonicFilterConfig: UltrasonicTriggerConfig? = null,
    suppressedElectronicsHumCount: Int = 0,
    suppressedIgnoredBeaconCount: Int = 0,
    reaction: SurveillanceReactionConfig,
    playbackState: ContinuousPlaybackState = ContinuousPlaybackState(),
    onEnabledChanged: (Boolean) -> Unit,
    onNotifyChanged: (Boolean) -> Unit = {},
    onThresholdChanged: ((Double) -> Unit)? = null,
    onUltrasonicFilterChanged: ((UltrasonicTriggerConfig) -> Unit)? = null,
    onCooldownTimingChanged: (FlexibleTimingSpec) -> Unit,
    onReactionChanged: (SurveillanceReactionConfig) -> Unit,
    onTestReaction: () -> Unit,
    onToggleContinuousPlayback: () -> Unit = onTestReaction,
    onResetCard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = title,
                helpTopicId = helpTopicId,
                trailing = {
                    StatusPill(
                        text = if (enabled) UiText.get(context, "ВКЛ · $alertCount", "ON · $alertCount") else UiText.get(context, "ВЫКЛ", "OFF"),
                        tone = if (enabled) StatusTone.OK else StatusTone.NEUTRAL
                    )
                }
            )

            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            RowSwitch(
                label = UiText.get(context, "Активировать этот триггер в фоне", "Enable this trigger in background"),
                checked = enabled,
                onCheckedChange = onEnabledChanged
            )
            RowSwitch(
                label = UiText.get(context, "Уведомления при срабатывании триггера", "Notify when this trigger fires"),
                checked = notifyOnTrigger,
                onCheckedChange = onNotifyChanged
            )

            if (thresholdDbfs != null && onThresholdChanged != null) {
                Text(
                    UiText.get(context, "Порог срабатывания: ${thresholdDbfs.roundToInt()} dBFS", "Threshold: ${thresholdDbfs.roundToInt()} dBFS"),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = thresholdDbfs.toFloat(),
                    onValueChange = { onThresholdChanged(it.toDouble()) },
                    valueRange = -50f..-10f
                )
            }

            if (ultrasonicFilterConfig != null && onUltrasonicFilterChanged != null) {
                if (suppressedElectronicsHumCount > 0 || suppressedIgnoredBeaconCount > 0) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            UiText.get(
                                context,
                                "Отфильтровано ложных ВЧ-пиков: БП/экраны — $suppressedElectronicsHumCount · по правилам — $suppressedIgnoredBeaconCount",
                                "Filtered false HF peaks: PSU/display — $suppressedElectronicsHumCount · ignored rules — $suppressedIgnoredBeaconCount"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Фильтровать ровный писк БП/экранов (оставить модулированные УЗ-маяки)",
                        "Filter steady PSU/display hum (keep modulated US beacons)"
                    ),
                    checked = ultrasonicFilterConfig.ignoreSteadyElectronicsHum,
                    onCheckedChange = {
                        onUltrasonicFilterChanged(ultrasonicFilterConfig.copy(ignoreSteadyElectronicsHum = it))
                    }
                )
                Text(
                    UiText.get(
                        context,
                        "Подтверждение: ${ultrasonicFilterConfig.safeMinConsecutiveFrames} кадр. подряд (1–10)",
                        "Confirmation: ${ultrasonicFilterConfig.safeMinConsecutiveFrames} consecutive frames (1–10)"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = ultrasonicFilterConfig.safeMinConsecutiveFrames.toFloat(),
                    onValueChange = {
                        onUltrasonicFilterChanged(
                            ultrasonicFilterConfig.copy(
                                minConsecutiveFrames = it.roundToInt().coerceIn(
                                    UltrasonicTriggerConfig.MIN_CONSECUTIVE_FRAMES,
                                    UltrasonicTriggerConfig.MAX_CONSECUTIVE_FRAMES
                                )
                            )
                        )
                    },
                    valueRange = UltrasonicTriggerConfig.MIN_CONSECUTIVE_FRAMES.toFloat()..UltrasonicTriggerConfig.MAX_CONSECUTIVE_FRAMES.toFloat(),
                    steps = 8
                )
                Text(
                    UiText.get(
                        context,
                        "Мин. SNR ВЧ-пика: ${ultrasonicFilterConfig.safeMinSnrDb.roundToInt()} dB (выше = строже)",
                        "Min HF peak SNR: ${ultrasonicFilterConfig.safeMinSnrDb.roundToInt()} dB (higher = stricter)"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = ultrasonicFilterConfig.safeMinSnrDb.toFloat(),
                    onValueChange = {
                        onUltrasonicFilterChanged(
                            ultrasonicFilterConfig.copy(
                                minSnrDb = it.roundToInt().toDouble().coerceIn(
                                    UltrasonicTriggerConfig.MIN_SNR_DB,
                                    UltrasonicTriggerConfig.MAX_SNR_DB
                                )
                            )
                        )
                    },
                    valueRange = UltrasonicTriggerConfig.MIN_SNR_DB.toFloat()..UltrasonicTriggerConfig.MAX_SNR_DB.toFloat()
                )
                Text(
                    UiText.get(
                        context,
                        "Мин. уровень ВЧ-пика: ${ultrasonicFilterConfig.safeMinPeakDbfs.roundToInt()} dBFS",
                        "Min HF peak level: ${ultrasonicFilterConfig.safeMinPeakDbfs.roundToInt()} dBFS"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = ultrasonicFilterConfig.safeMinPeakDbfs.toFloat(),
                    onValueChange = {
                        onUltrasonicFilterChanged(
                            ultrasonicFilterConfig.copy(
                                minPeakDbfs = it.roundToInt().toDouble().coerceIn(
                                    UltrasonicTriggerConfig.MIN_PEAK_DBFS,
                                    UltrasonicTriggerConfig.MAX_PEAK_DBFS
                                )
                            )
                        )
                    },
                    valueRange = UltrasonicTriggerConfig.MIN_PEAK_DBFS.toFloat()..UltrasonicTriggerConfig.MAX_PEAK_DBFS.toFloat()
                )
            }

            FlexibleTimingSlider(
                label = UiText.get(context, "Пауза (кулдаун)", "Cooldown"),
                spec = cooldownTiming,
                zeroButtonLabelRu = "Без паузы",
                zeroButtonLabelEn = "No pause",
                zeroSummaryRu = "Без паузы (0)",
                zeroSummaryEn = "No pause (0)",
                onChange = onCooldownTimingChanged
            )

            SentinelDropdownButton(
                label = UiText.get(context, "Действие", "Action"),
                options = SurveillanceReactionAction.entries.map { it to it.label(isRussian) },
                selected = reaction.action,
                onSelect = { onReactionChanged(reaction.copy(action = it)) }
            )

            if (reaction.action == SurveillanceReactionAction.EXTERNAL_MEDIA_APP) {
                SentinelDropdownButton(
                    label = UiText.get(context, "Приложение / радио", "App / FM radio"),
                    options = ExternalMediaTarget.entries.map { target ->
                        val installed = TriggerActionExecutor.isTargetAvailable(context, target)
                        val suffix = if (installed) "" else UiText.get(context, " (не найдено)", " (not installed)")
                        target to (target.label(isRussian) + suffix)
                    },
                    selected = reaction.mediaTarget,
                    onSelect = { onReactionChanged(reaction.copy(mediaTarget = it)) }
                )
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Переключаться на экран плеера (фокус)",
                        "Switch to music app window (focus)"
                    ),
                    checked = reaction.focusMediaApp,
                    onCheckedChange = { onReactionChanged(reaction.copy(focusMediaApp = it)) }
                )
            }

            if (reaction.action == SurveillanceReactionAction.HIGH_FREQ_SIGNAL) {
                Text(
                    UiText.get(
                        context,
                        "Частота ВЧ/УЗ: ${String.format(Locale.US, "%.1f", reaction.safeHighFreqHz / 1000.0)} кГц (14,0–20,0 кГц)",
                        "HF/US frequency: ${String.format(Locale.US, "%.1f", reaction.safeHighFreqHz / 1000.0)} kHz (14.0–20.0 kHz)"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = reaction.safeHighFreqHz.toFloat(),
                    onValueChange = { hz ->
                        val stepped = ((hz / 100f).roundToInt() * 100).coerceIn(14_000, 20_000)
                        onReactionChanged(reaction.copy(highFreqHz = stepped))
                    },
                    valueRange = 14_000f..20_000f
                )
                SentinelDropdownButton(
                    label = UiText.get(context, "Форма волны", "Waveform"),
                    options = HfWaveformMode.entries.map { it to it.label(isRussian) },
                    selected = reaction.hfWaveform,
                    onSelect = { onReactionChanged(reaction.copy(hfWaveform = it)) }
                )
            }

            if (reaction.action in setOf(
                    SurveillanceReactionAction.MASKING_PINK_NOISE,
                    SurveillanceReactionAction.MASKING_SPEECH_NOISE,
                    SurveillanceReactionAction.MASKING_WHITE_NOISE,
                    SurveillanceReactionAction.HIGH_FREQ_SIGNAL
                )
            ) {
                FlexibleTimingSlider(
                    label = UiText.get(context, "Длительность", "Duration"),
                    spec = reaction.durationTiming,
                    zeroButtonLabelRu = "∞ Бесконечно",
                    zeroButtonLabelEn = "∞ Infinite",
                    zeroSummaryRu = "Бесконечно (∞)",
                    zeroSummaryEn = "Continuous (∞)",
                    onChange = { nextSpec ->
                        onReactionChanged(reaction.withDurationTiming(nextSpec))
                    }
                )
                Text(
                    UiText.get(context, "Громкость реакции: ${reaction.maxVolumePercent}% (макс. 85%)", "Reaction volume: ${reaction.maxVolumePercent}% (max 85%)"),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = reaction.maxVolumePercent.toFloat(),
                    onValueChange = { onReactionChanged(reaction.copy(maxVolumePercent = it.roundToInt())) },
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

            if (reaction.action != SurveillanceReactionAction.NOTIFY_ONLY) {
                OutlinedButton(
                    onClick = onTestReaction,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        if (playbackState.isPlaying) UiText.get(context, "Остановить тест / звук", "Stop active audio")
                        else UiText.get(context, "Проверить реакцию", "Test reaction")
                    )
                }
            }

            OutlinedButton(
                onClick = onResetCard,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить этот триггер", "Reset this trigger"))
            }
        }
    }
}

@Composable
internal fun StartupPermissionsDialog(
    missingLabels: List<String>,
    onGrantNow: (rememberChoice: Boolean) -> Unit,
    onLater: (rememberChoice: Boolean) -> Unit
) {
    val context = LocalContext.current
    var rememberChoice by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { onLater(rememberChoice) },
        title = { Text(UiText.get(context, "Разрешения Sentinel", "Sentinel permissions")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    UiText.get(
                        context,
                        "Для работы спектра, локальных БС, карты и фоновых предупреждений требуются разрешения:",
                        "The following permissions are needed for spectrum, local cell info, map and background alerts:"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                for (item in missingLabels) {
                    Text("• $item", style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberChoice = !rememberChoice },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                    Text(
                        UiText.get(context, "Запомнить выбор (не спрашивать при старте)", "Remember choice (don't ask on startup)"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onGrantNow(rememberChoice) }) {
                Text(UiText.get(context, "Выдать", "Grant"))
            }
        },
        dismissButton = {
            TextButton(onClick = { onLater(rememberChoice) }) {
                Text(UiText.get(context, "Позже", "Later"))
            }
        }
    )
}

@Composable
internal fun GlobalResetCard(
    preserveApiKeysOnReset: Boolean = true,
    onConfirmResetAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showConfirm by remember { mutableStateOf(false) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Общий сброс настроек", "Reset all settings"),
                helpTopicId = "reset_all"
            )
            Text(
                if (preserveApiKeysOnReset) {
                    UiText.get(
                        context,
                        "Вернёт тему (AMOLED Кобальт), модули, карту, спойлер сот, триггеры, маскирование, квоты и фильтры журнала к значениям по умолчанию. PIN, зашифрованный журнал и API-ключи сохранятся.",
                        "Restores theme (AMOLED Cobalt), modules, map, cell spoiler, triggers, masking, quotas and journal filters to defaults. PIN, encrypted journal and API keys are preserved."
                    )
                } else {
                    UiText.get(
                        context,
                        "Вернёт все настройки к значениям по умолчанию и также очистит сохранённые API-ключи (по вашей настройке). PIN и зашифрованный журнал не удаляются.",
                        "Restores all settings to defaults and also clears saved API keys (per your retention policy). PIN and encrypted journal are preserved."
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { showConfirm = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить ВСЕ настройки", "Reset ALL settings"))
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(UiText.get(context, "Сбросить все настройки?", "Reset all settings?")) },
            text = {
                Text(
                    if (preserveApiKeysOnReset) {
                        UiText.get(
                            context,
                            "Все настройки интерфейса, модулей, карт, триггеров, реакций и лимитов вернутся по умолчанию. PIN-защита, зашифрованный журнал и сохранённые API-ключи останутся нетронутыми.",
                            "All UI, module, map, trigger, reaction and quota settings will return to defaults. Your PIN, encrypted journal and saved API keys will remain untouched."
                        )
                    } else {
                        UiText.get(
                            context,
                            "Все настройки и сохранённые API-ключи будут сброшены. PIN-защита и зашифрованный журнал останутся нетронутыми.",
                            "All settings and saved API keys will be cleared. Your PIN and encrypted journal will remain untouched."
                        )
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirm = false
                        onConfirmResetAll()
                    }
                ) {
                    Text(UiText.get(context, "Сбросить", "Reset"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text(UiText.get(context, "Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
internal fun ProviderKeysCard(
    openCellIdKey: String,
    unwiredLabsToken: String,
    mapProviderApiKey: String = "",
    openCellIdEnabled: Boolean,
    retentionConfig: ApiKeyRetentionConfig = ApiKeyRetentionConfig.Defaults,
    loadStatus: ApiKeyLoadStatus = ApiKeyLoadStatus.EMPTY,
    backupStatus: String? = null,
    onOpenCellIdKeyChanged: (String) -> Unit,
    onUnwiredLabsTokenChanged: (String) -> Unit,
    onMapProviderApiKeyChanged: (String) -> Unit = {},
    onRetentionConfigChanged: (ApiKeyRetentionConfig) -> Unit = {},
    onRequestExportBackup: (CharArray) -> Unit = {},
    onRequestImportBackup: () -> Unit = {},
    onClearSavedKeys: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasAnyKey = openCellIdKey.isNotBlank() || unwiredLabsToken.isNotBlank() || mapProviderApiKey.isNotBlank()
    var showExportDialog by remember { mutableStateOf(false) }
    var exportPass by remember { mutableStateOf("") }
    var exportConfirm by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }

    val statusPillText = when {
        loadStatus == ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE -> UiText.get(context, "Keystore недоступен", "Keystore unavailable")
        !hasAnyKey -> UiText.get(context, "Не заданы", "Empty")
        retentionConfig.persistAcrossUpdates -> "AES-256-GCM"
        else -> UiText.get(context, "Только ОЗУ", "RAM only")
    }
    val statusPillTone = when {
        loadStatus == ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE -> StatusTone.WARN
        !hasAnyKey -> StatusTone.NEUTRAL
        retentionConfig.persistAcrossUpdates -> StatusTone.OK
        else -> StatusTone.WARN
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "API-ключи провайдеров", "Provider API keys"),
                helpTopicId = "api_keys",
                trailing = {
                    StatusPill(text = statusPillText, tone = statusPillTone)
                }
            )
            Text(
                if (retentionConfig.persistAcrossUpdates) {
                    UiText.get(
                        context,
                        "Ключи сохраняются постоянно (AES-256-GCM / Android Keystore, без облака) и автоматически переживают обновления приложения поверх текущей версии. Для переустановки с нуля или смены подписи APK используйте зашифрованный экспорт (.skeys).",
                        "Keys persist encrypted (AES-256-GCM / Android Keystore, no cloud) and survive in-place app updates automatically. For clean reinstalls or signing switches, use encrypted export (.skeys)."
                    )
                } else {
                    UiText.get(
                        context,
                        "Режим «Только ОЗУ»: ключи не записываются на диск и стираются при закрытии приложения.",
                        "RAM-only mode: keys are not written to disk and vanish when the app exits."
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (loadStatus == ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        UiText.get(
                            context,
                            "На диске найден зашифрованный файл ключей, но системный Android Keystore не вернул ключ (например, после обновления прошивки). Восстановите ключи из файла .skeys или нажмите «Очистить».",
                            "Encrypted key vault found on disk, but Android Keystore could not read the key (e.g. after a firmware update). Restore from a .skeys backup or tap Clear."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            OutlinedTextField(
                value = openCellIdKey,
                onValueChange = onOpenCellIdKeyChanged,
                label = { Text(UiText.get(context, "API-ключ OpenCellID")) },
                singleLine = true,
                enabled = openCellIdEnabled,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = unwiredLabsToken,
                onValueChange = onUnwiredLabsTokenChanged,
                label = { Text(UiText.get(context, "Токен Unwired Labs (резерв, опционально)", "Unwired Labs token (fallback, optional)")) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = mapProviderApiKey,
                onValueChange = onMapProviderApiKeyChanged,
                label = { Text(UiText.get(context, "API-ключ карт-провайдера (опционально)", "Map provider API key (optional)")) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                UiText.get(context, "Политика сохранения ключей", "Key retention policy"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Сохранять ключи при обновлениях и перезапуске (AES-256-GCM)",
                    "Keep keys across app updates & restarts (AES-256-GCM)"
                ),
                checked = retentionConfig.persistAcrossUpdates,
                onCheckedChange = { onRetentionConfigChanged(retentionConfig.copy(persistAcrossUpdates = it)) }
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Не удалять ключи при общем сбросе настроек",
                    "Preserve keys on 'Reset ALL settings'"
                ),
                checked = retentionConfig.preserveOnSettingsReset,
                onCheckedChange = { onRetentionConfigChanged(retentionConfig.copy(preserveOnSettingsReset = it)) }
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Очищать ключи из ОЗУ при блокировке экрана",
                    "Clear keys from RAM when screen locks"
                ),
                checked = retentionConfig.clearFromRamOnLock,
                onCheckedChange = { onRetentionConfigChanged(retentionConfig.copy(clearFromRamOnLock = it)) }
            )

            Text(
                UiText.get(
                    context,
                    "Переносимый зашифрованный бэкап (переживает переустановку и смену подписи APK)",
                    "Portable encrypted backup (survives clean reinstalls & signature switches)"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        exportPass = ""
                        exportConfirm = ""
                        exportError = null
                        showExportDialog = true
                    },
                    enabled = hasAnyKey,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(context, "Экспорт (.skeys)", "Export (.skeys)"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onRequestImportBackup,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(context, "Импорт (.skeys)", "Import (.skeys)"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (retentionConfig.lastEncryptedBackupEpochMs != null) {
                val formatted = remember(retentionConfig.lastEncryptedBackupEpochMs) {
                    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                        .format(java.util.Date(retentionConfig.lastEncryptedBackupEpochMs!!))
                }
                Text(
                    UiText.get(
                        context,
                        "Последний зашифрованный экспорт: $formatted",
                        "Last encrypted backup: $formatted"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (!backupStatus.isNullOrBlank()) {
                Text(
                    backupStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (hasAnyKey || loadStatus == ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE) {
                OutlinedButton(
                    onClick = onClearSavedKeys,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Очистить сохранённые ключи", "Clear saved API keys"))
                }
            }
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = {
                exportPass = ""
                exportConfirm = ""
                showExportDialog = false
            },
            title = { Text(UiText.get(context, "Зашифрованный экспорт ключей (.skeys)", "Encrypted key export (.skeys)")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        UiText.get(
                            context,
                            "Задайте пароль (минимум ${ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH} символов). Файл шифруется PBKDF2-HMAC-SHA256 (310 000 итераций) + AES-256-GCM и не зависит от Android Keystore.",
                            "Choose a passphrase (at least ${ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH} characters). Encrypted with PBKDF2-HMAC-SHA256 (310,000 iterations) + AES-256-GCM, independent of Android Keystore."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = exportPass,
                        onValueChange = { exportPass = it; exportError = null },
                        label = { Text(UiText.get(context, "Пароль бэкапа", "Backup passphrase")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = exportConfirm,
                        onValueChange = { exportConfirm = it; exportError = null },
                        label = { Text(UiText.get(context, "Повторите пароль", "Confirm passphrase")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (exportError != null) {
                        Text(
                            exportError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            exportPass.length < ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH ->
                                exportError = UiText.get(
                                    context,
                                    "Минимум ${ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH} символов.",
                                    "At least ${ApiKeyRetentionConfig.MIN_BACKUP_PASSPHRASE_LENGTH} characters required."
                                )
                            exportPass != exportConfirm ->
                                exportError = UiText.get(context, "Пароли не совпадают.", "Passphrases do not match.")
                            else -> {
                                val chars = exportPass.toCharArray()
                                exportPass = ""
                                exportConfirm = ""
                                showExportDialog = false
                                onRequestExportBackup(chars)
                            }
                        }
                    }
                ) {
                    Text(UiText.get(context, "Сохранить файл", "Save file"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        exportPass = ""
                        exportConfirm = ""
                        showExportDialog = false
                    }
                ) {
                    Text(UiText.get(context, "Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
internal fun ImportApiKeyBackupDialog(
    errorText: String?,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {
            pass = ""
            onDismiss()
        },
        title = { Text(UiText.get(context, "Импорт API-ключей (.skeys)", "Import API keys (.skeys)")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    UiText.get(
                        context,
                        "Введите пароль, который использовался при экспорте файла .skeys.",
                        "Enter the passphrase used when exporting this .skeys file."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text(UiText.get(context, "Пароль бэкапа", "Backup passphrase")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = pass.toCharArray()
                    pass = ""
                    onConfirm(chars)
                }
            ) {
                Text(UiText.get(context, "Восстановить", "Restore"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pass = ""
                    onDismiss()
                }
            ) {
                Text(UiText.get(context, "Отмена", "Cancel"))
            }
        }
    )
}

@Composable
internal fun ProfileBackupImportDialog(
    errorText: String?,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {
            pass = ""
            onDismiss()
        },
        title = { Text(UiText.get(context, "Импорт профилей и правил (.sprofile)", "Import profiles & rules (.sprofile)")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    UiText.get(
                        context,
                        "Введите пароль, который использовался при экспорте файла .sprofile.",
                        "Enter the passphrase used when exporting this .sprofile file."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text(UiText.get(context, "Пароль бэкапа", "Backup passphrase")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = pass.toCharArray()
                    pass = ""
                    onConfirm(chars)
                }
            ) {
                Text(UiText.get(context, "Восстановить", "Restore"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pass = ""
                    onDismiss()
                }
            ) {
                Text(UiText.get(context, "Отмена", "Cancel"))
            }
        }
    )
}

@Composable
internal fun CellVerificationAndBlacklistCard(
    autoVerify: CellAutoVerifyConfig,
    blacklistRules: CellBlacklistRulesConfig,
    blacklistedCount: Int,
    trustedCount: Int,
    offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    onUpdateAutoVerify: (CellAutoVerifyConfig) -> Unit,
    onUpdateBlacklistRules: (CellBlacklistRulesConfig) -> Unit,
    onClearBlacklist: () -> Unit = {},
    onResetCellPolicies: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Проверка БС и Чёрный список (ЧС)", "Cell verification & Blacklist"),
                helpTopicId = "cell_blacklist",
                trailing = {
                    StatusPill(
                        text = if (autoVerify.autoVerifyEachCell) UiText.get(context, "Авто", "Auto") else UiText.get(context, "Вручную", "Manual"),
                        tone = if (autoVerify.autoVerifyEachCell) StatusTone.OK else StatusTone.NEUTRAL
                    )
                }
            )
            Text(
                UiText.get(
                    context,
                    "Активная цепочка: ${autoVerify.activeProviderSummary(true, offlineOnly)} · в ЧС: $blacklistedCount · доверенных: $trustedCount",
                    "Active chain: ${autoVerify.activeProviderSummary(false, offlineOnly)} · blacklisted: $blacklistedCount · trusted: $trustedCount"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            RowSwitch(
                label = UiText.get(
                    context,
                    "Автосканирование БС рядом и обновление карты",
                    "Auto-scan nearby base stations & update map"
                ),
                checked = autoVerify.autoScanNearbyCells,
                onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(autoScanNearbyCells = it)) }
            )
            if (autoVerify.autoScanNearbyCells) {
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Мгновенно проверять при переподключении к другой БС (handover)",
                        "Scan immediately on base-station handover"
                    ),
                    checked = autoVerify.autoScanOnHandover,
                    onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(autoScanOnHandover = it)) }
                )
                if (!offlineOnly) {
                    RowSwitch(
                        label = UiText.get(
                            context,
                            "Автоподгрузка БС района (~1.7 км) при перемещении (OpenCellID, без GPS)",
                            "Auto-load nearby area BS (~1.7 km) when moving (OpenCellID, no GPS)"
                        ),
                        checked = autoVerify.autoLoadNearbyAreaTowers,
                        onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(autoLoadNearbyAreaTowers = it)) }
                    )
                }
                Text(
                    UiText.get(
                        context,
                        "Интервал автоскана БС: ${autoVerify.safeAutoScanIntervalSeconds} сек",
                        "BS auto-scan interval: ${autoVerify.safeAutoScanIntervalSeconds} sec"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = autoVerify.safeAutoScanIntervalSeconds.toFloat(),
                    onValueChange = {
                        onUpdateAutoVerify(
                            autoVerify.copy(
                                autoScanIntervalSeconds = it.roundToInt().coerceIn(
                                    CellAutoVerifyConfig.MIN_AUTO_SCAN_INTERVAL_SECONDS,
                                    CellAutoVerifyConfig.MAX_AUTO_SCAN_INTERVAL_SECONDS
                                )
                            )
                        )
                    },
                    valueRange = CellAutoVerifyConfig.MIN_AUTO_SCAN_INTERVAL_SECONDS.toFloat()..
                        CellAutoVerifyConfig.MAX_AUTO_SCAN_INTERVAL_SECONDS.toFloat()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 30, 60, 120).forEach { sec ->
                        val active = autoVerify.safeAutoScanIntervalSeconds == sec
                        OutlinedButton(
                            onClick = { onUpdateAutoVerify(autoVerify.copy(autoScanIntervalSeconds = sec)) },
                            modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Text(
                                UiText.get(context, "${sec}с", "${sec}s"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            RowSwitch(
                label = UiText.get(
                    context,
                    "Автоматически проверять каждую БС при обновлении (по умолчанию)",
                    "Automatically verify every base station on refresh (default)"
                ),
                checked = autoVerify.autoVerifyEachCell,
                onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(autoVerifyEachCell = it)) }
            )
            if (autoVerify.autoVerifyEachCell) {
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Проверять также соседние базовые станции",
                        "Also verify neighbor base stations"
                    ),
                    checked = autoVerify.verifyNeighborCells,
                    onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(verifyNeighborCells = it)) }
                )
                RowSwitch(
                    label = UiText.get(
                        context,
                        "Ограничивать число БС за один проход",
                        "Cap number of towers checked per refresh"
                    ),
                    checked = autoVerify.maxCellsPerRefresh != null,
                    onCheckedChange = { capped ->
                        onUpdateAutoVerify(
                            autoVerify.copy(
                                maxCellsPerRefresh = if (capped) CellAutoVerifyConfig.DEFAULT_MAX_CELLS_PER_REFRESH else null
                            )
                        )
                    }
                )
                autoVerify.safeMaxCellsPerRefresh?.let { cap ->
                    Text(
                        UiText.get(context, "Лимит за проход: $cap БС", "Batch cap: $cap towers"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = cap.coerceIn(1, 24).toFloat(),
                        onValueChange = {
                            onUpdateAutoVerify(autoVerify.copy(maxCellsPerRefresh = it.roundToInt().coerceIn(1, 24)))
                        },
                        valueRange = 1f..24f
                    )
                }
            }

            Text(
                UiText.get(context, "Провайдеры проверки БС", "Cell lookup providers"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            RowSwitch(
                label = UiText.get(context, "Локальная база Room / зашифрованный кэш", "Local Room DB / encrypted cache"),
                checked = autoVerify.useLocalRoomCache,
                onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(useLocalRoomCache = it)) }
            )
            if (!offlineOnly) {
                RowSwitch(
                    label = UiText.get(context, "BeaconDB (международный, без API-ключа)", "BeaconDB (international, no API key)"),
                    checked = autoVerify.useBeaconDb,
                    onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(useBeaconDb = it)) }
                )
                RowSwitch(
                    label = UiText.get(context, "OpenCellID (при наличии API-ключа)", "OpenCellID (when API key is set)"),
                    checked = autoVerify.useOpenCellId,
                    onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(useOpenCellId = it)) }
                )
                RowSwitch(
                    label = UiText.get(context, "Unwired Labs (резерв, при наличии токена)", "Unwired Labs (fallback, when token is set)"),
                    checked = autoVerify.useUnwiredLabs,
                    onCheckedChange = { onUpdateAutoVerify(autoVerify.copy(useUnwiredLabs = it)) }
                )
            } else {
                Text(
                    UiText.get(context, "Офлайн-сборка: сетевые провайдеры отключены на уровне манифеста.", "Offline build: network providers are disabled at manifest level."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                UiText.get(context, "Правила чёрного списка БС (ЧС)", "Cell Blacklist rules"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                CellBlacklistEvaluator.platformBoundaryNotice(isRussian),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RowSwitch(
                label = UiText.get(context, "Включить чёрный список БС (ЧС)", "Enable Cell Blacklist"),
                checked = blacklistRules.blacklistEnabled,
                onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(blacklistEnabled = it)) }
            )
            if (blacklistRules.blacklistEnabled) {
                RowSwitch(
                    label = UiText.get(context, "Автоматически добавлять подозрительные БС в ЧС", "Automatically add suspicious towers to Blacklist"),
                    checked = blacklistRules.autoBlacklistEnabled,
                    onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(autoBlacklistEnabled = it)) }
                )
                if (blacklistRules.autoBlacklistEnabled) {
                    RowSwitch(
                        label = UiText.get(context, "Правило: БС не найдена у провайдеров", "Rule: tower not found in providers"),
                        checked = blacklistRules.ruleNotFoundInProviders,
                        onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(ruleNotFoundInProviders = it)) }
                    )
                    if (blacklistRules.ruleNotFoundInProviders) {
                        Text(
                            UiText.get(
                                context,
                                "Добавлять в ЧС после ${blacklistRules.safeMinMisses} пропусков подряд",
                                "Blacklist after ${blacklistRules.safeMinMisses} consecutive misses"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = blacklistRules.safeMinMisses.coerceIn(1, 5).toFloat(),
                            onValueChange = {
                                onUpdateBlacklistRules(blacklistRules.copy(minMissesBeforeBlacklist = it.roundToInt().coerceIn(1, 5)))
                            },
                            valueRange = 1f..5f,
                            steps = 3
                        )
                    }
                    RowSwitch(
                        label = UiText.get(context, "Правило: сброс 4G/5G → 2G (сразу в ЧС)", "Rule: 4G/5G → 2G downgrade (immediate)"),
                        checked = blacklistRules.ruleDowngrade2G,
                        onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(ruleDowngrade2G = it)) }
                    )
                    RowSwitch(
                        label = UiText.get(context, "Правило: аномально сильный 2G-сигнал", "Rule: abnormally strong 2G signal"),
                        checked = blacklistRules.ruleUnusuallyStrong2G,
                        onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(ruleUnusuallyStrong2G = it)) }
                    )
                    if (blacklistRules.ruleUnusuallyStrong2G) {
                        Text(
                            UiText.get(
                                context,
                                "Порог сильного 2G: ≥ ${blacklistRules.safeStrong2GThresholdDbm} dBm",
                                "Strong 2G threshold: ≥ ${blacklistRules.safeStrong2GThresholdDbm} dBm"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = blacklistRules.safeStrong2GThresholdDbm.coerceIn(-65, -30).toFloat(),
                            onValueChange = {
                                onUpdateBlacklistRules(blacklistRules.copy(strong2GThresholdDbm = it.roundToInt().coerceIn(-65, -30)))
                            },
                            valueRange = -65f..-30f
                        )
                    }
                    RowSwitch(
                        label = UiText.get(context, "Правило: скачок сигнала (+22 dB) или обнуление соседей", "Rule: signal spike (+22 dB) or neighbor wipeout"),
                        checked = blacklistRules.ruleSignalSpikeOrIsolation,
                        onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(ruleSignalSpikeOrIsolation = it)) }
                    )
                    RowSwitch(
                        label = UiText.get(context, "Правило: 2G в регионе с отключённым 2G", "Rule: 2G in 2G-sunset region"),
                        checked = blacklistRules.ruleUnexpected2GInRegion,
                        onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(ruleUnexpected2GInRegion = it)) }
                    )
                }
                RowSwitch(
                    label = UiText.get(context, "Уведомлять при появлении БС из ЧС", "Notify when a blacklisted tower appears"),
                    checked = blacklistRules.notifyOnBlacklistHit,
                    onCheckedChange = { onUpdateBlacklistRules(blacklistRules.copy(notifyOnBlacklistHit = it)) }
                )
            }

            if (blacklistedCount > 0) {
                OutlinedButton(
                    onClick = onClearBlacklist,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Очистить чёрный список БС ($blacklistedCount)", "Clear Cell Blacklist ($blacklistedCount)"))
                }
            }
            OutlinedButton(
                onClick = onResetCellPolicies,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить правила проверки и ЧС", "Reset cell verification & Blacklist rules"))
            }
        }
    }
}

@Composable
internal fun AppProfilesCard(
    activeProfileId: String?,
    customProfiles: List<AppEnvironmentProfile>,
    autoProfileConfig: AutoProfileConfig = AutoProfileConfig.Defaults,
    statusMessage: String? = null,
    selfTestReport: TriggerSelfTestReport? = null,
    roomCalibSecondsLeft: Int = 0,
    roomCalibResult: TriggerBandCalibrationResult? = null,
    onApplyProfile: (AppEnvironmentProfile) -> Unit,
    onUpdateAutoProfileConfig: (AutoProfileConfig) -> Unit = {},
    onCalibrateAutoProfileNow: () -> Unit = {},
    onStart10sTriggerCalibration: () -> Unit = {},
    onIgnoreDetectedRoomHums: (List<Double>) -> Unit = {},
    onPauseAutoProfile1h: () -> Unit = {},
    onResumeAutoProfile: () -> Unit = {},
    onMarkCurrentWifiZone: (TrustedWifiZone) -> Unit = {},
    onRemoveTrustedWifi: (String) -> Unit = {},
    onRunTriggerSelfTest: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onRequestExportProfileBackup: (CharArray) -> Unit = {},
    onRequestImportProfileBackup: () -> Unit = {},
    onSaveCustomProfile: (String) -> Unit,
    onDeleteCustomProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var newProfileName by remember { mutableStateOf("") }
    var showProfileExportDialog by remember { mutableStateOf(false) }
    var exportPass by remember { mutableStateOf("") }
    var exportPassConfirm by remember { mutableStateOf("") }
    var exportPassError by remember { mutableStateOf<String?>(null) }
    var showAutoTuning by remember { mutableStateOf(false) }
    var showZeroTrustWifi by remember { mutableStateOf(false) }
    var showSelfTest by remember { mutableStateOf(selfTestReport != null) }
    var showProfileBackup by remember { mutableStateOf(false) }
    var showManualProfiles by remember(autoProfileConfig.enabled) { mutableStateOf(!autoProfileConfig.enabled) }
    val allProfiles = remember(customProfiles) {
        AppEnvironmentProfileCatalog.builtIns + customProfiles
    }
    val activeProfile = allProfiles.firstOrNull { it.id == activeProfileId }
    val nowMs = System.currentTimeMillis()
    val autoPaused = autoProfileConfig.enabled && autoProfileConfig.isPaused(nowMs)
    val pauseRemainMin = autoProfileConfig.remainingPauseMinutes(nowMs)

    @Composable
    fun SubSectionHeader(
        title: String,
        badge: String,
        tone: StatusTone,
        expanded: Boolean,
        onToggle: () -> Unit
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(onClick = onToggle),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (expanded) "▴" else "▾"} $title",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(text = badge, tone = tone)
            }
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Профили среды по всему приложению", "Whole-app environment profiles"),
                helpTopicId = "app_profiles",
                trailing = {
                    StatusPill(
                        text = activeProfile?.displayName(isRussian) ?: UiText.get(context, "Свой", "Custom"),
                        tone = if (activeProfile != null) StatusTone.OK else StatusTone.NEUTRAL
                    )
                }
            )
            Text(
                UiText.get(
                    context,
                    "Переключайте все режимы Sentinel в один тап: мониторинг, пороги шума, триггер лая, проверку БС, ЧС, триангуляцию без GPS и скрытный режим.",
                    "Switch coordinated Sentinel modes in one tap: monitoring, noise thresholds, bark trigger, per-BS checks, blacklist strictness, GPS-free triangulation and discreet mode."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Auto-Adaptive Profile section
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(
                    1.dp,
                    if (autoProfileConfig.enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(context, "Авто-профиль (самокалибровка)", "Auto-Adaptive Profile"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        StatusPill(
                            text = if (autoProfileConfig.enabled) UiText.get(context, "Активен", "Active") else UiText.get(context, "Выкл", "Off"),
                            tone = if (autoProfileConfig.enabled) StatusTone.OK else StatusTone.NEUTRAL
                        )
                    }
                    Text(
                        UiText.get(
                            context,
                            "Локально анализирует Wi-Fi (Zero-Trust/открытый/улица), 3 полосы звука (общий фон, лай 300–2500 Гц, ВЧ 17.5–21.5 кГц), смену БС и ночные часы — сам калибрует и подстраивает все триггеры.",
                            "Locally evaluates Wi-Fi (Zero-Trust/open/mobile), 3 audio bands (broadband, 300–2500 Hz bark, 17.5–21.5 kHz HF), cell handovers and night hours — calibrating and tuning all triggers."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    RowSwitch(
                        label = UiText.get(context, "Включить Авто-профиль", "Enable Auto-Adaptive Profile"),
                        checked = autoProfileConfig.enabled,
                        onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(enabled = it)) }
                    )
                    if (autoProfileConfig.enabled && autoProfileConfig.autoCalibrateNoiseThreshold) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val floorLabel = autoProfileConfig.lastAmbientDbfs?.let {
                                    "${it.roundToInt()} dBFS"
                                } ?: UiText.get(context, "нет замера", "not sampled")
                                val thrLabel = autoProfileConfig.lastCalibratedThresholdDbfs?.let {
                                    "${it.roundToInt()} dBFS"
                                } ?: "—"
                                val barkFloorLabel = autoProfileConfig.lastBarkFloorDbfs?.let {
                                    "${it.roundToInt()} dBFS"
                                } ?: "—"
                                val barkThrLabel = autoProfileConfig.lastCalibratedBarkThresholdDbfs?.let {
                                    "${it.roundToInt()} dBFS"
                                } ?: "—"
                                val hfFloorLabel = autoProfileConfig.lastHfFloorDbfs?.let {
                                    "${it.roundToInt()} dBFS"
                                } ?: "—"
                                val usPeakLabel = autoProfileConfig.lastCalibratedUsMinPeakDbfs?.let {
                                    "${it.roundToInt()} dBFS"
                                } ?: "—"
                                val usSnrLabel = autoProfileConfig.lastCalibratedUsMinSnrDb?.let {
                                    "${it.roundToInt()} ${if (isRussian) "дБ" else "dB"}"
                                } ?: "—"
                                val tsLabel = if (autoProfileConfig.lastAmbientCalibrationEpochMs > 0L) {
                                    java.text.SimpleDateFormat("HH:mm:ss", Locale.US)
                                        .format(java.util.Date(autoProfileConfig.lastAmbientCalibrationEpochMs))
                                } else {
                                    UiText.get(context, "ещё не было", "never yet")
                                }
                                Text(
                                    UiText.get(
                                        context,
                                        "Общий фон: $floorLabel → Пик: $thrLabel",
                                        "Broadband: $floorLabel → Peak: $thrLabel"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    UiText.get(
                                        context,
                                        "Полоса лая (300–2500 Гц): $barkFloorLabel → Лай: $barkThrLabel",
                                        "Bark band (300–2500 Hz): $barkFloorLabel → Bark: $barkThrLabel"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    UiText.get(
                                        context,
                                        "ВЧ-пол (17,5–21,5 кГц): $hfFloorLabel → УЗ: $usPeakLabel / SNR $usSnrLabel",
                                        "HF floor (17.5–21.5 kHz): $hfFloorLabel → US: $usPeakLabel / SNR $usSnrLabel"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val maxLift = maxOf(autoProfileConfig.antiSpamPeakLiftDb, autoProfileConfig.antiSpamBarkLiftDb)
                                if (maxLift >= 1.0) {
                                    Text(
                                        UiText.get(
                                            context,
                                            "Анти-спам сдвиг активен: Пик +${autoProfileConfig.antiSpamPeakLiftDb.roundToInt()} дБ · Лай +${autoProfileConfig.antiSpamBarkLiftDb.roundToInt()} дБ",
                                            "Anti-spam lift active: Peak +${autoProfileConfig.antiSpamPeakLiftDb.roundToInt()} dB · Bark +${autoProfileConfig.antiSpamBarkLiftDb.roundToInt()} dB"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                Text(
                                    UiText.get(
                                        context,
                                        "Последняя калибровка: $tsLabel · 40-й перцентиль по 3 полосам",
                                        "Last calibration: $tsLabel · robust 40th percentile across 3 bands"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onCalibrateAutoProfileNow,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            Text(UiText.get(context, "Калибровать", "Calibrate"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onStart10sTriggerCalibration,
                            enabled = roomCalibSecondsLeft <= 0,
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            Text(
                                if (roomCalibSecondsLeft > 0) {
                                    UiText.get(context, "Тишина: ${roomCalibSecondsLeft}с…", "Quiet: ${roomCalibSecondsLeft}s…")
                                } else {
                                    UiText.get(context, "Мастер 10 с", "10s wizard")
                                },
                                maxLines = 1
                            )
                        }
                    }
                    if (autoProfileConfig.enabled) {
                        SubSectionHeader(
                            title = UiText.get(context, "Тонкие настройки авто-профиля", "Auto-Profile fine tuning"),
                            badge = autoProfileConfig.defenseLevel.shortLabel(isRussian),
                            tone = if (autoPaused) StatusTone.WARN else StatusTone.OK,
                            expanded = showAutoTuning,
                            onToggle = { showAutoTuning = !showAutoTuning }
                        )
                    }
                    if (autoProfileConfig.enabled && showAutoTuning) {
                        RowSwitch(
                            label = UiText.get(context, "Применять автоматически (иначе только подсказка)", "Auto-apply switches (otherwise suggest only)"),
                            checked = autoProfileConfig.applyMode == AutoProfileApplyMode.AUTO_APPLY,
                            onCheckedChange = {
                                onUpdateAutoProfileConfig(
                                    autoProfileConfig.copy(
                                        applyMode = if (it) AutoProfileApplyMode.AUTO_APPLY else AutoProfileApplyMode.SUGGEST_ONLY
                                    )
                                )
                            }
                        )
                        RowSwitch(
                            label = UiText.get(context, "Автокалибровать порог звука под текущий фон", "Auto-calibrate acoustic threshold to room floor"),
                            checked = autoProfileConfig.autoCalibrateNoiseThreshold,
                            onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(autoCalibrateNoiseThreshold = it)) }
                        )
                        if (autoProfileConfig.autoCalibrateNoiseThreshold) {
                            val intervalMin = autoProfileConfig.safeAmbientRecalibrateMinutes
                            val intervalText = if (intervalMin <= 0) {
                                UiText.get(context, "Частота автокалибровки фона: только вручную", "Ambient auto-calibration: manual only")
                            } else {
                                UiText.get(context, "Частота автокалибровки фона среды: каждые $intervalMin мин", "Ambient floor auto-calibration: every $intervalMin min")
                            }
                            Text(intervalText, style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = intervalMin.toFloat(),
                                onValueChange = {
                                    onUpdateAutoProfileConfig(
                                        autoProfileConfig.copy(ambientRecalibrateIntervalMinutes = it.roundToInt())
                                    )
                                },
                                valueRange = 0f..AutoProfileConfig.MAX_AMBIENT_RECALIBRATE_MINUTES.toFloat()
                            )
                            RowSwitch(
                                label = UiText.get(
                                    context,
                                    "Анти-спам автоподстройка при серии ложняков (+2..+8 дБ)",
                                    "Anti-spam auto-lift on repeated false triggers (+2..+8 dB)"
                                ),
                                checked = autoProfileConfig.autoAntiSpamLiftEnabled,
                                onCheckedChange = {
                                    onUpdateAutoProfileConfig(autoProfileConfig.copy(autoAntiSpamLiftEnabled = it))
                                }
                            )
                        }
                        RowSwitch(
                            label = UiText.get(context, "Автоподстройка всех триггеров (УЗ, пик, лай, USB/БС)", "Auto-adapt all triggers (US, peak, bark, USB/BS)"),
                            checked = autoProfileConfig.autoAdaptTriggers,
                            onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(autoAdaptTriggers = it)) }
                        )
                        if (autoProfileConfig.autoAdaptTriggers) {
                            SentinelDropdownButton(
                                label = UiText.get(context, "Уровень автозащиты триггеров", "Auto trigger defense level"),
                                options = AutoTriggerDefenseLevel.entries.map { it to it.label(isRussian) },
                                selected = autoProfileConfig.defenseLevel,
                                onSelect = { onUpdateAutoProfileConfig(autoProfileConfig.copy(defenseLevel = it)) }
                            )
                            SentinelDropdownButton(
                                label = UiText.get(context, "Шум маскировки при УЗ-атаке", "Ultrasonic masking noise"),
                                options = AutoUltrasonicMaskingNoise.entries.map { it to it.label(isRussian) },
                                selected = autoProfileConfig.preferredUltrasonicNoise,
                                onSelect = { onUpdateAutoProfileConfig(autoProfileConfig.copy(preferredUltrasonicNoise = it)) }
                            )
                            SentinelDropdownButton(
                                label = UiText.get(context, "Политика триггера лая (собак)", "Dog-bark trigger policy"),
                                options = AutoBarkPolicy.entries.map { it to it.label(isRussian) },
                                selected = autoProfileConfig.barkPolicy,
                                onSelect = { onUpdateAutoProfileConfig(autoProfileConfig.copy(barkPolicy = it)) }
                            )
                            RowSwitch(
                                label = UiText.get(context, "Автоподстройка квалификации УЗ и микрофона", "Auto-tune US qualification & mic source"),
                                checked = autoProfileConfig.adaptUltrasonicQualification,
                                onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(adaptUltrasonicQualification = it)) }
                            )
                            RowSwitch(
                                label = UiText.get(context, "Сохранять мои громкость / длительность / тип реакции", "Keep my manual reaction volume / duration / type"),
                                checked = autoProfileConfig.preserveManualReactionTuning,
                                onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(preserveManualReactionTuning = it)) }
                            )
                        }
                        RowSwitch(
                            label = UiText.get(context, "Не менять маскировку/ярлык (Discreet) автоматически", "Keep Discreet Mode / launcher icon untouched"),
                            checked = autoProfileConfig.keepDiscreetUntouched,
                            onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(keepDiscreetUntouched = it)) }
                        )
                        RowSwitch(
                            label = UiText.get(
                                context,
                                "Ночной тихий режим (${autoProfileConfig.safeNightStartHour.toString().padStart(2, '0')}:00–${autoProfileConfig.safeNightEndHour.toString().padStart(2, '0')}:00)",
                                "Night quiet hours (${autoProfileConfig.safeNightStartHour.toString().padStart(2, '0')}:00–${autoProfileConfig.safeNightEndHour.toString().padStart(2, '0')}:00)"
                            ),
                            checked = autoProfileConfig.respectNightQuietHours,
                            onCheckedChange = { onUpdateAutoProfileConfig(autoProfileConfig.copy(respectNightQuietHours = it)) }
                        )
                        if (autoProfileConfig.respectNightQuietHours) {
                            val hourOptions = remember { (0..23).map { h -> h to "${h.toString().padStart(2, '0')}:00" } }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.weight(1f)) {
                                    SentinelDropdownButton(
                                        label = UiText.get(context, "Начало ночи", "Night start"),
                                        options = hourOptions,
                                        selected = autoProfileConfig.safeNightStartHour,
                                        onSelect = { onUpdateAutoProfileConfig(autoProfileConfig.copy(nightStartHour = it)) }
                                    )
                                }
                                Box(Modifier.weight(1f)) {
                                    SentinelDropdownButton(
                                        label = UiText.get(context, "Конец ночи", "Night end"),
                                        options = hourOptions,
                                        selected = autoProfileConfig.safeNightEndHour,
                                        onSelect = { onUpdateAutoProfileConfig(autoProfileConfig.copy(nightEndHour = it)) }
                                    )
                                }
                            }
                            SentinelDropdownButton(
                                label = UiText.get(context, "Реакция в ночные часы", "Night reaction mode"),
                                options = AutoNightReactionMode.entries.map { it to it.label(isRussian) },
                                selected = autoProfileConfig.nightReactionMode,
                                onSelect = { onUpdateAutoProfileConfig(autoProfileConfig.copy(nightReactionMode = it)) }
                            )
                        }
                        Text(
                            UiText.get(
                                context,
                                "Пауза (кулдаун) между автопереключениями: ${autoProfileConfig.safeCooldownMinutes} мин",
                                "Cooldown between auto switches: ${autoProfileConfig.safeCooldownMinutes} min"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = autoProfileConfig.safeCooldownMinutes.toFloat(),
                            onValueChange = {
                                onUpdateAutoProfileConfig(autoProfileConfig.copy(switchCooldownMinutes = it.roundToInt()))
                            },
                            valueRange = AutoProfileConfig.MIN_COOLDOWN_MINUTES.toFloat()..AutoProfileConfig.MAX_COOLDOWN_MINUTES.toFloat()
                        )
                        OutlinedButton(
                            onClick = { if (autoPaused) onResumeAutoProfile() else onPauseAutoProfile1h() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text(
                                if (autoPaused) {
                                    UiText.get(context, "Снять паузу Авто-профиля (ост. $pauseRemainMin мин)", "Resume Auto profile ($pauseRemainMin min left)")
                                } else {
                                    UiText.get(context, "Поставить Авто-профиль на паузу (1 час)", "Pause Auto profile (1 hour)")
                                }
                            )
                        }
                    }
                    roomCalibResult?.let { res ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Итог 10-сек калибровки (${res.sampleCount} кадров):",
                                        "10s room calibration (${res.sampleCount} frames):"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    UiText.get(
                                        context,
                                        "Пик: ${res.recommendedPeakThresholdDbfs.roundToInt()} dBFS · Лай: ${res.recommendedBarkThresholdDbfs.roundToInt()} dBFS · УЗ: ${res.recommendedUsMinPeakDbfs.roundToInt()} dBFS / SNR ${res.recommendedUsMinSnrDb.roundToInt()} дБ",
                                        "Peak: ${res.recommendedPeakThresholdDbfs.roundToInt()} dBFS · Bark: ${res.recommendedBarkThresholdDbfs.roundToInt()} dBFS · US: ${res.recommendedUsMinPeakDbfs.roundToInt()} dBFS / SNR ${res.recommendedUsMinSnrDb.roundToInt()} dB"
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (res.detectedSteadyHumFrequenciesHz.isNotEmpty()) {
                                    val locale = if (isRussian) Locale("ru", "RU") else Locale.US
                                    val freqLabels = res.detectedSteadyHumFrequenciesHz.joinToString(", ") { hz ->
                                        "%.2f ${if (isRussian) "кГц" else "kHz"}".format(locale, hz / 1000.0)
                                    }
                                    Text(
                                        UiText.get(
                                            context,
                                            "Обнаружены постоянные ВЧ-помехи комнаты (БП/дисплей): $freqLabels",
                                            "Steady room HF hum detected (PSU/display): $freqLabels"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                    Button(
                                        onClick = { onIgnoreDetectedRoomHums(res.detectedSteadyHumFrequenciesHz) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                                    ) {
                                        Text(
                                            UiText.get(
                                                context,
                                                "Добавить помехи комнаты в IGNORE (beacon_rules)",
                                                "Add room hums to IGNORE (beacon_rules)"
                                            )
                                        )
                                    }
                                } else {
                                    Text(
                                        UiText.get(
                                            context,
                                            "Стационарных ВЧ-помех БП/дисплеев в комнате не обнаружено.",
                                            "No steady PSU/display HF interference detected in the room."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    SubSectionHeader(
                        title = UiText.get(context, "Zero-Trust Wi-Fi", "Zero-Trust Wi-Fi"),
                        badge = if (autoProfileConfig.zeroTrustWifi) "Zero-Trust" else UiText.get(context, "Зоны", "Zones"),
                        tone = if (autoProfileConfig.zeroTrustWifi) StatusTone.OK else StatusTone.WARN,
                        expanded = showZeroTrustWifi,
                        onToggle = { showZeroTrustWifi = !showZeroTrustWifi }
                    )
                    if (showZeroTrustWifi) {
                        Text(
                            UiText.get(
                                context,
                                "По умолчанию Sentinel не доверяет ни одному Wi-Fi (даже WPA2/WPA3): ЧС БС остаётся строгим (1 пропуск), а УЗ/USB-защита не ослабляется.",
                                "By default Sentinel never trusts any Wi-Fi (even WPA2/WPA3): BS blacklist stays strict (1 miss) and US/USB defense never relaxes."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        RowSwitch(
                            label = UiText.get(context, "Режим Zero-Trust Wi-Fi (не доверять сетям)", "Zero-Trust Wi-Fi mode (trust no networks)"),
                            checked = autoProfileConfig.zeroTrustWifi,
                            onCheckedChange = {
                                onUpdateAutoProfileConfig(autoProfileConfig.copy(zeroTrustWifi = it))
                            }
                        )
                        if (!autoProfileConfig.zeroTrustWifi) {
                            Text(
                                UiText.get(
                                    context,
                                    "Опциональные акустические зоны (SHA-256, без имён сетей): только подсказка акустики помещения.",
                                    "Optional acoustic room zones (SHA-256 only, zero plaintext): room acoustics hint only."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onMarkCurrentWifiZone(TrustedWifiZone.HOME) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Text(UiText.get(context, "Зона → Дом", "Zone → Home"), maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onMarkCurrentWifiZone(TrustedWifiZone.OFFICE) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Text(UiText.get(context, "Зона → Офис", "Zone → Office"), maxLines = 1)
                                }
                            }
                        }
                        for (entry in autoProfileConfig.trustedWifiZones) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${entry.zone.label(isRussian)} · ${entry.shortTag}" + if (autoProfileConfig.zeroTrustWifi) UiText.get(context, " (игнор: Zero-Trust)", " (ignored: Zero-Trust)") else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { onRemoveTrustedWifi(entry.hashHex) },
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) {
                                    Text(UiText.get(context, "Убрать", "Remove"))
                                }
                            }
                        }
                    }

                    SubSectionHeader(
                        title = UiText.get(context, "Самотест триггеров (Dry-Run)", "Trigger self-test (Dry-Run)"),
                        badge = selfTestReport?.let { "${it.passedCount}/${it.items.size} OK" } ?: "Dry-Run",
                        tone = when (selfTestReport?.overallStatus) {
                            SelfTestStatus.PASS -> StatusTone.OK
                            SelfTestStatus.WARN -> StatusTone.WARN
                            SelfTestStatus.FAIL -> StatusTone.ALERT
                            null -> StatusTone.NEUTRAL
                        },
                        expanded = showSelfTest,
                        onToggle = { showSelfTest = !showSelfTest }
                    )
                    if (showSelfTest) {
                        OutlinedButton(
                            onClick = onRunTriggerSelfTest,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                        ) {
                            Text(UiText.get(context, "Запустить самотест (FSK + БП + Лай + ОС)", "Run self-test (FSK + PSU + Bark + OS)"))
                        }
                        selfTestReport?.let { report ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            UiText.get(
                                                context,
                                                "Итог: ${report.passedCount}/${report.items.size} ОК",
                                                "Summary: ${report.passedCount}/${report.items.size} PASS"
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        StatusPill(
                                            text = when (report.overallStatus) {
                                                SelfTestStatus.PASS -> UiText.get(context, "Готово", "Ready")
                                                SelfTestStatus.WARN -> UiText.get(context, "Внимание", "Attention")
                                                SelfTestStatus.FAIL -> UiText.get(context, "Требует правок", "Action needed")
                                            },
                                            tone = when (report.overallStatus) {
                                                SelfTestStatus.PASS -> StatusTone.OK
                                                SelfTestStatus.WARN -> StatusTone.WARN
                                                SelfTestStatus.FAIL -> StatusTone.ALERT
                                            }
                                        )
                                    }
                                    for (item in report.items) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = item.title(isRussian),
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                StatusPill(
                                                    text = when (item.status) {
                                                        SelfTestStatus.PASS -> "OK"
                                                        SelfTestStatus.WARN -> if (isRussian) "Вним." else "Warn"
                                                        SelfTestStatus.FAIL -> if (isRussian) "Сбой" else "Fail"
                                                    },
                                                    tone = when (item.status) {
                                                        SelfTestStatus.PASS -> StatusTone.OK
                                                        SelfTestStatus.WARN -> StatusTone.WARN
                                                        SelfTestStatus.FAIL -> StatusTone.ALERT
                                                    }
                                                )
                                            }
                                            Text(
                                                text = item.detail(isRussian),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (report.items.any { it.id == "battery_doze" && it.status != SelfTestStatus.PASS }) {
                                        OutlinedButton(
                                            onClick = onOpenBatterySettings,
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                                        ) {
                                            Text(UiText.get(context, "Открыть настройки батареи Android", "Open Android battery settings"))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SubSectionHeader(
                        title = UiText.get(context, "Бэкап профилей и правил (.sprofile)", "Profiles & rules backup (.sprofile)"),
                        badge = "AES-256",
                        tone = StatusTone.NEUTRAL,
                        expanded = showProfileBackup,
                        onToggle = { showProfileBackup = !showProfileBackup }
                    )
                    if (showProfileBackup) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    exportPass = ""
                                    exportPassConfirm = ""
                                    exportPassError = null
                                    showProfileExportDialog = true
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text(UiText.get(context, "Экспорт (.sprofile)", "Export (.sprofile)"), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onRequestImportProfileBackup,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text(UiText.get(context, "Импорт (.sprofile)", "Import (.sprofile)"), maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (showProfileExportDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showProfileExportDialog = false
                        exportPass = ""
                        exportPassConfirm = ""
                        exportPassError = null
                    },
                    title = { Text(UiText.get(context, "Экспорт профилей и правил (.sprofile)", "Export profiles & rules (.sprofile)")) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                UiText.get(
                                    context,
                                    "Файл шифруется AES-256-GCM (PBKDF2) и включает кастомные профили, настройки Авто-профиля, хэши Wi-Fi и beacon_rules. Придумайте пароль (мин. 8 символов).",
                                    "Encrypted with AES-256-GCM (PBKDF2). Includes custom profiles, Auto-Profile settings, hashed Wi-Fi zones and beacon_rules. Choose a passphrase (min 8 chars)."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            OutlinedTextField(
                                value = exportPass,
                                onValueChange = { exportPass = it.take(64); exportPassError = null },
                                label = { Text(UiText.get(context, "Пароль шифрования", "Encryption passphrase")) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = exportPassConfirm,
                                onValueChange = { exportPassConfirm = it.take(64); exportPassError = null },
                                label = { Text(UiText.get(context, "Повторите пароль", "Confirm passphrase")) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            exportPassError?.let { err ->
                                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                when {
                                    exportPass.length < ProfileBackupCrypto.MIN_PASSPHRASE_LENGTH -> {
                                        exportPassError = UiText.get(
                                            context,
                                            "Минимум ${ProfileBackupCrypto.MIN_PASSPHRASE_LENGTH} символов.",
                                            "Minimum ${ProfileBackupCrypto.MIN_PASSPHRASE_LENGTH} characters."
                                        )
                                    }
                                    exportPass != exportPassConfirm -> {
                                        exportPassError = UiText.get(context, "Пароли не совпадают.", "Passphrases do not match.")
                                    }
                                    else -> {
                                        val chars = exportPass.toCharArray()
                                        showProfileExportDialog = false
                                        exportPass = ""
                                        exportPassConfirm = ""
                                        exportPassError = null
                                        onRequestExportProfileBackup(chars)
                                    }
                                }
                            }
                        ) {
                            Text(UiText.get(context, "Сохранить .sprofile", "Save .sprofile"))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                showProfileExportDialog = false
                                exportPass = ""
                                exportPassConfirm = ""
                                exportPassError = null
                            }
                        ) {
                            Text(UiText.get(context, "Отмена", "Cancel"))
                        }
                    }
                )
            }
            SubSectionHeader(
                title = UiText.get(context, "Готовые и свои профили (${allProfiles.size})", "Built-in & custom profiles (${allProfiles.size})"),
                badge = activeProfile?.displayName(isRussian) ?: UiText.get(context, "Свой", "Custom"),
                tone = if (activeProfile != null) StatusTone.OK else StatusTone.NEUTRAL,
                expanded = showManualProfiles,
                onToggle = { showManualProfiles = !showManualProfiles }
            )
            if (showManualProfiles) {
                for (profile in allProfiles) {
                    val selected = profile.id == activeProfileId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onApplyProfile(profile) },
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = profile.displayName(isRussian),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    StatusPill(text = UiText.get(context, "Активен", "Active"), tone = StatusTone.OK)
                                }
                            }
                            Text(
                                text = profile.displayDescription(isRussian),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!profile.builtIn) {
                                OutlinedButton(
                                    onClick = { onDeleteCustomProfile(profile.id) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
                                ) {
                                    Text(UiText.get(context, "Удалить профиль", "Delete profile"))
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = newProfileName,
                    onValueChange = { newProfileName = it.take(48) },
                    label = { Text(UiText.get(context, "Название нового профиля (например: Дача / Кафе)", "New profile name (e.g. Cafe / Meeting)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val trimmed = newProfileName.trim()
                        if (trimmed.isNotEmpty()) {
                            onSaveCustomProfile(trimmed)
                            newProfileName = ""
                        }
                    },
                    enabled = newProfileName.trim().isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Сохранить текущие настройки как профиль", "Save current settings as profile"))
                }
            }
            statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun DiscreetModeCard(
    config: DiscreetModeConfig,
    onUpdate: (DiscreetModeConfig) -> Unit,
    onReset: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Маскировка уведомлений и ярлыка", "Discreet notifications & app alias"),
                helpTopicId = "discreet_mode",
                trailing = {
                    StatusPill(
                        text = if (config.enabled) UiText.get(context, "Скрытный", "Discreet") else UiText.get(context, "Обычный", "Standard"),
                        tone = if (config.enabled) StatusTone.OK else StatusTone.NEUTRAL
                    )
                }
            )
            Text(
                UiText.get(
                    context,
                    "Заменяет слова про УЗ/прослушку/ЧС БС в уведомлениях, шапке и ярлыке на нейтральные. Уведомление фоновой службы Android остаётся видимым по правилам ОС.",
                    "Replaces surveillance/ultrasonic/blacklist wording in notifications, top header and launcher shortcut with neutral text. Required Android foreground notifications stay visible per OS rules."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RowSwitch(
                label = UiText.get(context, "Включить незаметный режим (нейтральная маскировка)", "Enable discreet mode (neutral wording)"),
                checked = config.enabled,
                onCheckedChange = { onUpdate(config.copy(enabled = it)) }
            )
            if (config.enabled) {
                SentinelDropdownButton(
                    label = UiText.get(context, "Пресет текста уведомлений", "Notification wording preset"),
                    options = DiscreetNotificationPreset.entries.map { it to it.label(isRussian) },
                    selected = config.notificationPreset,
                    onSelect = { onUpdate(config.copy(notificationPreset = it)) }
                )
                if (config.notificationPreset == DiscreetNotificationPreset.CUSTOM) {
                    OutlinedTextField(
                        value = config.customOngoingTitle,
                        onValueChange = { onUpdate(config.copy(customOngoingTitle = it.take(80))) },
                        label = { Text(UiText.get(context, "Свой заголовок фонового уведомления", "Custom ongoing title")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = config.customOngoingText,
                        onValueChange = { onUpdate(config.copy(customOngoingText = it.take(140))) },
                        label = { Text(UiText.get(context, "Свой текст фонового уведомления", "Custom ongoing body")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = config.customAlertTitle,
                        onValueChange = { onUpdate(config.copy(customAlertTitle = it.take(80))) },
                        label = { Text(UiText.get(context, "Свой заголовок тревоги", "Custom alert title")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = config.customAlertText,
                        onValueChange = { onUpdate(config.copy(customAlertText = it.take(140))) },
                        label = { Text(UiText.get(context, "Свой текст тревоги", "Custom alert body")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                SentinelDropdownButton(
                    label = UiText.get(context, "Видимость на экране блокировки", "Lockscreen visibility"),
                    options = LockscreenNotificationVisibility.entries.map { it to it.label(isRussian) },
                    selected = config.lockscreenVisibility,
                    onSelect = { onUpdate(config.copy(lockscreenVisibility = it)) }
                )
                RowSwitch(
                    label = UiText.get(context, "Скрывать кнопки «Авиарежим / Музыка» в шторке", "Hide Airplane / Music buttons in shade"),
                    checked = config.hideActionLabels,
                    onCheckedChange = { onUpdate(config.copy(hideActionLabels = it)) }
                )
                SentinelDropdownButton(
                    label = UiText.get(context, "Название ярлыка в меню приложений", "Launcher shortcut name"),
                    options = DiscreetLauncherAlias.entries.map { it to it.label(isRussian) },
                    selected = config.launcherAlias,
                    onSelect = { onUpdate(config.copy(launcherAlias = it)) }
                )
                RowSwitch(
                    label = UiText.get(context, "Скрывать слово Sentinel в заголовке приложения", "Use neutral title inside app header"),
                    checked = config.disguiseAppHeader,
                    onCheckedChange = { onUpdate(config.copy(disguiseAppHeader = it)) }
                )
                Text(
                    UiText.get(
                        context,
                        "Примечание: смена ярлыка может занять 2–5 сек в лаунчере. В системных «Настройках → Приложения» пакет dev.sentinel.android остаётся видимым.",
                        "Note: launcher alias refresh can take 2–5 s. Android Settings → Apps still lists package dev.sentinel.android."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить маскировку", "Reset discreet mode"))
            }
        }
    }
}

@Composable
internal fun OfflineStorageAndPositioningCard(
    config: OfflineStorageConfig,
    stats: OfflineCacheStats,
    statusMessage: String? = null,
    offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    onUpdate: (OfflineStorageConfig) -> Unit,
    onPreloadCurrentArea: () -> Unit = {},
    onImportMbtiles: () -> Unit = {},
    onClearMapCache: () -> Unit = {},
    onReset: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Офлайн-карты, базы БС и триангуляция", "Offline maps, cell DB & triangulation"),
                helpTopicId = "offline_storage",
                trailing = {
                    StatusPill(
                        text = stats.formatSize(stats.mapCacheBytes + stats.mbtilesBytes),
                        tone = StatusTone.OK
                    )
                }
            )
            Text(
                UiText.get(
                    context,
                    "Тайлов на диске: ${stats.mapTileCount} (${stats.formatSize(stats.mapCacheBytes)}) · MBTiles: ${stats.mbtilesCount} (${stats.formatSize(stats.mbtilesBytes)}) · БС в Room: ${stats.roomTowerCount}",
                    "Cached tiles: ${stats.mapTileCount} (${stats.formatSize(stats.mapCacheBytes)}) · MBTiles: ${stats.mbtilesCount} (${stats.formatSize(stats.mbtilesBytes)}) · Room towers: ${stats.roomTowerCount}"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            SentinelDropdownButton(
                label = UiText.get(context, "Что открывать на карте в разделе «Сеть»", "Default map focus in Network tab"),
                options = MapInitialFocusMode.entries.map { it to it.label(isRussian) },
                selected = config.mapInitialFocusMode,
                onSelect = { onUpdate(config.copy(mapInitialFocusMode = it)) }
            )
            RowSwitch(
                label = UiText.get(context, "Хранить тайлы карт офлайн на диске (OSM/Google/Яндекс)", "Persist map tiles offline on disk (OSM/Google/Yandex)"),
                checked = config.mapDiskCacheEnabled,
                onCheckedChange = { onUpdate(config.copy(mapDiskCacheEnabled = it)) }
            )
            if (config.mapDiskCacheEnabled) {
                SentinelDropdownButton(
                    label = UiText.get(context, "Лимит кэша карт на диске", "Offline map cache size limit"),
                    options = OfflineStorageConfig.MAP_CACHE_MB_OPTIONS.map { mb ->
                        mb to (mb?.let { "$it MB" } ?: if (isRussian) "Без лимита" else "Unlimited")
                    },
                    selected = config.mapCacheMaxMb,
                    onSelect = { onUpdate(config.copy(mapCacheMaxMb = it)) }
                )
                SentinelDropdownButton(
                    label = UiText.get(context, "Срок хранения тайлов (TTL)", "Offline tile retention (TTL)"),
                    options = OfflineStorageConfig.MAP_CACHE_TTL_DAY_OPTIONS.map { days ->
                        days to (days?.let { if (isRussian) "$it дн." else "$it days" } ?: if (isRussian) "Без срока" else "No expiry")
                    },
                    selected = config.mapCacheTtlDays,
                    onSelect = { onUpdate(config.copy(mapCacheTtlDays = it)) }
                )
            }
            RowSwitch(
                label = UiText.get(context, "Сохранять ответы OpenCellID и провайдеров офлайн в Room", "Persist OpenCellID & provider hits offline in Room"),
                checked = config.persistOpenCellIdToRoom,
                onCheckedChange = { onUpdate(config.copy(persistOpenCellIdToRoom = it, persistAllProvidersOffline = it)) }
            )
            if (!offlineOnly && config.mapDiskCacheEnabled) {
                Button(
                    onClick = onPreloadCurrentArea,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Сохранить текущий район карты офлайн (z${config.safePreloadMinZoom}–${config.safePreloadMaxZoom})", "Cache current map area offline (z${config.safePreloadMinZoom}–${config.safePreloadMaxZoom})"))
                }
            }
            OutlinedButton(
                onClick = onImportMbtiles,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Импорт офлайн-карты .mbtiles (SAF)", "Import offline .mbtiles map (SAF)"))
            }
            if (stats.mapTileCount > 0 || stats.mbtilesCount > 0) {
                OutlinedButton(
                    onClick = onClearMapCache,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Очистить дисковый кэш карт", "Clear offline map cache"))
                }
            }
            statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            Text(
                UiText.get(context, "Позиционирование без GPS (резервные методы)", "Positioning fallback when GPS is off/unavailable"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            val pos = config.positioningFallback
            RowSwitch(
                label = UiText.get(context, "1. GPS / GNSS (если включён)", "1. GPS / GNSS (when enabled)"),
                checked = pos.preferGps,
                onCheckedChange = { onUpdate(config.copy(positioningFallback = pos.copy(preferGps = it))) }
            )
            RowSwitch(
                label = UiText.get(context, "2. Сетевой провайдер ОС (Wi-Fi / БС)", "2. OS Network provider (Wi-Fi / Cell)"),
                checked = pos.allowOsNetworkFallback,
                onCheckedChange = { onUpdate(config.copy(positioningFallback = pos.copy(allowOsNetworkFallback = it))) }
            )
            RowSwitch(
                label = UiText.get(context, "3. Офлайн-триангуляция по БС (Room / OpenCellID / BeaconDB)", "3. Offline cell-tower trilateration (Room / OpenCellID / BeaconDB)"),
                checked = pos.allowOfflineCellTriangulation,
                onCheckedChange = { onUpdate(config.copy(positioningFallback = pos.copy(allowOfflineCellTriangulation = it))) }
            )
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Сбросить офлайн-кэш и позиционирование", "Reset offline storage & positioning"))
            }
        }
    }
}

@Composable
internal fun SettingsCategoryDirectory(
    useCategorizedMode: Boolean,
    selectedCategory: SettingsCategory?,
    availableCardIds: Set<String> = ReorderableTab.SETTINGS.defaultCardIds().toSet(),
    onToggleCategorizedMode: (Boolean) -> Unit,
    onSelectCategory: (SettingsCategory?) -> Unit,
    onJumpToCard: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchHits = remember(searchQuery, isRussian, availableCardIds) {
        SettingsSearchCatalog.search(searchQuery, isRussian, availableCardIds)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!useCategorizedMode || selectedCategory == null) {
            // Top live search bar (Material 3 Settings best practice)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { raw ->
                    searchQuery = if (searchQuery.isEmpty() && raw.isBlank()) "" else raw.take(128)
                },
                singleLine = true,
                placeholder = {
                    Text(UiText.get(context, "Поиск по настройкам (PIN, карта, фон, журнал…)", "Search settings (PIN, map, floor, journal…)"))
                },
                trailingIcon = if (searchQuery.isNotBlank()) {
                    {
                        TextButton(onClick = { searchQuery = "" }) {
                            Text("✕")
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (searchQuery.isNotBlank() && (!useCategorizedMode || selectedCategory == null)) {
            if (searchHits.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Text(
                        UiText.get(context, "Ничего не найдено по запросу «$searchQuery».", "No settings match “$searchQuery”."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        searchHits.forEachIndexed { idx, hit ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        searchQuery = ""
                                        onJumpToCard(hit.cardId)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = hit.title(isRussian),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = hit.category.title(isRussian),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "›",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (idx < searchHits.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            }
                        }
                    }
                }
            }
        } else if (useCategorizedMode && selectedCategory != null) {
            // Level-2 Category sticky-style header + horizontal quick-jump pills
            val cardsInCat = selectedCategory.cardIds.filter { it in availableCardIds }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onSelectCategory(null) },
                            modifier = Modifier.heightIn(min = 42.dp)
                        ) {
                            Text(UiText.get(context, "← Настройки", "← Settings"))
                        }
                        Text(
                            text = selectedCategory.title(isRussian),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (cardsInCat.size > 1) {
                        val chipScroll = rememberScrollState()
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(chipScroll)
                                    .padding(end = if (chipScroll.canScrollForward) 24.dp else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (cid in cardsInCat) {
                                    OutlinedButton(
                                        onClick = { onJumpToCard(cid) },
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    ) {
                                        Text(
                                            text = CardOrderConfig.cardTitle(ReorderableTab.SETTINGS, cid, isRussian),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (chipScroll.canScrollForward) {
                                Surface(
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "›",
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (useCategorizedMode) {
            // Level-1 Grouped Material 3 Settings directory
            for (group in SettingsGroup.entries) {
                val cats = SettingsCategory.inGroup(group)
                Text(
                    text = group.label(isRussian),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        cats.forEachIndexed { idx, cat ->
                            val visibleCount = cat.cardIds.count { it in availableCardIds }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectCategory(cat) }
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = cat.title(isRussian),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = cat.subtitle(isRussian),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (visibleCount > 1) {
                                        StatusPill(
                                            text = "$visibleCount",
                                            tone = StatusTone.NEUTRAL
                                        )
                                    }
                                    Text(
                                        text = "›",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (idx < cats.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                            }
                        }
                    }
                }
            }

            // Clean version footer + subtle flat-list toggle at the bottom
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Sentinel ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = UiText.get(
                                context,
                                "Сборка ${BuildConfig.VERSION_CODE} · The Unlicense",
                                "Build ${BuildConfig.VERSION_CODE} · The Unlicense"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        text = if (BuildConfig.OFFLINE_ONLY) "Offline" else "Full",
                        tone = StatusTone.OK
                    )
                }
            }
            TextButton(
                onClick = { onToggleCategorizedMode(false) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(UiText.get(context, "Показать все настройки одним списком", "Show all settings as a flat list"))
            }
        } else {
            // Flat-list mode header with 1-tap return to clean grouped categories
            OutlinedButton(
                onClick = { onToggleCategorizedMode(true) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
            ) {
                Text(UiText.get(context, "← Свернуть в аккуратные категории", "← Group into clean categories"))
            }
        }
    }
}

@Composable
internal fun JournalSettingsCard(
    prefs: JournalPreferencesConfig,
    totalEventsCount: Int,
    onUpdatePrefs: (JournalPreferencesConfig) -> Unit,
    onResetFilters: () -> Unit,
    onClearJournalEntries: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var confirmClearOpen by remember { mutableStateOf(false) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Настройки журнала и фильтров", "Journal & filter settings"),
                helpTopicId = "journal_prefs",
                trailing = {
                    val hidden = prefs.safeHiddenCategories.size
                    StatusPill(
                        text = if (hidden > 0) UiText.get(context, "Скрыто: $hidden", "Hidden: $hidden")
                        else UiText.get(context, "$totalEventsCount зап.", "$totalEventsCount entries"),
                        tone = if (hidden > 0) StatusTone.WARN else StatusTone.OK
                    )
                }
            )
            Text(
                UiText.get(
                    context,
                    "Выбранные фильтры, период и скрытые типы событий запоминаются после перезапуска. На вкладке «Журнал» остаются только быстрые чипы и лента.",
                    "Selected filters, time window and hidden event types persist across restarts. The Journal tab stays clean with quick chips and the feed."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SentinelDropdownButton(
                label = UiText.get(context, "Активный фильтр по типу (сохраняется)", "Active type filter (persisted)"),
                options = prefs.visibleCategories().map { it to it.label(isRussian) },
                selected = prefs.safeSelectedCategory,
                onSelect = { onUpdatePrefs(prefs.copy(selectedCategory = it)) }
            )

            SentinelDropdownButton(
                label = UiText.get(context, "Период просмотра журнала (сохраняется)", "Journal time window (persisted)"),
                options = JournalRetentionWindow.entries.map { it to it.label(isRussian) },
                selected = prefs.retentionWindow,
                onSelect = { onUpdatePrefs(prefs.copy(retentionWindow = it)) }
            )

            RowSwitch(
                label = UiText.get(context, "Показывать быстрые чипы-фильтры в «Журнале»", "Show quick filter chips on Journal tab"),
                checked = prefs.showFilterChipsInJournal,
                onCheckedChange = { onUpdatePrefs(prefs.copy(showFilterChipsInJournal = it)) }
            )

            Text(
                UiText.get(
                    context,
                    "Лимит отображаемых записей в ленте: ${prefs.safeMaxVisibleEntries}",
                    "Max entries shown in Journal feed: ${prefs.safeMaxVisibleEntries}"
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = prefs.safeMaxVisibleEntries.toFloat(),
                onValueChange = { v ->
                    val stepped = ((v / 20f).roundToInt() * 20)
                        .coerceIn(JournalPreferencesConfig.MIN_MAX_VISIBLE, JournalPreferencesConfig.MAX_MAX_VISIBLE)
                    onUpdatePrefs(prefs.copy(maxVisibleEntries = stepped))
                },
                valueRange = JournalPreferencesConfig.MIN_MAX_VISIBLE.toFloat()..JournalPreferencesConfig.MAX_MAX_VISIBLE.toFloat()
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        UiText.get(context, "Какие типы событий показывать в ленте", "Event types visible in feed"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        UiText.get(
                            context,
                            "Отключённые типы скрываются из ленты журнала, но не удаляются из зашифрованного хранилища.",
                            "Disabled types are hidden from the Journal feed while remaining safely stored in the encrypted vault."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    for (cat in JournalCategoryFilter.entries) {
                        if (cat == JournalCategoryFilter.ALL) continue
                        val visible = cat !in prefs.safeHiddenCategories
                        RowSwitch(
                            label = cat.label(isRussian),
                            checked = visible,
                            onCheckedChange = { show ->
                                onUpdatePrefs(prefs.toggleCategoryHidden(cat, hide = !show))
                            }
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onResetFilters,
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Text(UiText.get(context, "Сбросить фильтры журнала по умолчанию", "Reset journal filters to defaults"))
            }

            if (totalEventsCount > 0) {
                OutlinedButton(
                    onClick = { confirmClearOpen = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Text(UiText.get(context, "Очистить записи журнала ($totalEventsCount)", "Clear journal entries ($totalEventsCount)"))
                }
            }
        }
    }

    if (confirmClearOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearOpen = false },
            title = { Text(UiText.get(context, "Очистить журнал?", "Clear journal?")) },
            text = {
                Text(
                    UiText.get(
                        context,
                        "Будут удалены все $totalEventsCount записей журнала. Ключи шифрования Android Keystore и PIN-защита останутся нетронутыми.",
                        "All $totalEventsCount journal entries will be removed. Android Keystore keys and PIN protection remain intact."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearOpen = false
                        onClearJournalEntries()
                    }
                ) {
                    Text(UiText.get(context, "Очистить", "Clear"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearOpen = false }) {
                    Text(UiText.get(context, "Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
internal fun CardOrderEditorCard(
    config: CardOrderConfig,
    onToggleInlineButtons: (Boolean) -> Unit,
    onMoveUp: (ReorderableTab, String) -> Unit,
    onMoveDown: (ReorderableTab, String) -> Unit,
    onMoveToTab: (ReorderableTab, ReorderableTab, String) -> Unit = { _, _, _ -> },
    onToggleCollapsed: (ReorderableTab, String) -> Unit = { _, _ -> },
    onCollapseAllInTab: (ReorderableTab) -> Unit = {},
    onExpandAllInTab: (ReorderableTab) -> Unit = {},
    onResetTab: (ReorderableTab) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var selectedTab by remember { mutableStateOf(ReorderableTab.OVERVIEW) }
    val cards = config.forTab(selectedTab)

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Порядок карточек в меню", "Card order in menus"),
                helpTopicId = "card_order"
            )
            Text(
                UiText.get(
                    context,
                    "Меняйте порядок карточек (↑ / ↓), сворачивайте любую плитку (▴ / ▾) и переносите модульные карточки между «Обзором», «Звуком» и «Сетью» кнопкой ⇄.",
                    "Reorder cards (↑ / ↓), collapse any card (▴ / ▾), and move module cards across Overview, Audio and Network using ⇄."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RowSwitch(
                label = UiText.get(context, "Кнопки ⇄ / ↑ / ↓ прямо на карточках во всех меню", "Inline ⇄ / ↑ / ↓ buttons on cards in all tabs"),
                checked = config.showInlineReorderButtons,
                onCheckedChange = onToggleInlineButtons
            )
            SentinelDropdownButton(
                label = UiText.get(context, "Раздел меню", "Menu tab"),
                options = ReorderableTab.entries.map { it to it.label(isRussian) },
                selected = selectedTab,
                onSelect = { selectedTab = it }
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                cards.forEachIndexed { idx, cardId ->
                    val targets = config.movableTargetsFor(selectedTab, cardId)
                    val collapsed = config.isCollapsed(selectedTab, cardId)
                    var moveMenuOpen by remember(selectedTab, cardId) { mutableStateOf(false) }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildString {
                                    append("${idx + 1}. ${CardOrderConfig.cardTitle(selectedTab, cardId, isRussian)}")
                                    if (collapsed) {
                                        append(if (isRussian) " (свёрнуто)" else " (collapsed)")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (collapsed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            CardCollapseButton(
                                collapsed = collapsed,
                                onClick = { onToggleCollapsed(selectedTab, cardId) },
                                compact = true
                            )
                            if (targets.isNotEmpty()) {
                                Box {
                                    OutlinedButton(
                                        onClick = { moveMenuOpen = true },
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Text("⇄")
                                    }
                                    DropdownMenu(
                                        expanded = moveMenuOpen,
                                        onDismissRequest = { moveMenuOpen = false }
                                    ) {
                                        for (dest in targets) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        UiText.get(
                                                            context,
                                                            "Перенести в «${dest.label(true)}»",
                                                            "Move to ${dest.label(false)}"
                                                        )
                                                    )
                                                },
                                                onClick = {
                                                    moveMenuOpen = false
                                                    onMoveToTab(selectedTab, dest, cardId)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { onMoveUp(selectedTab, cardId) },
                                enabled = idx > 0,
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text("↑")
                            }
                            OutlinedButton(
                                onClick = { onMoveDown(selectedTab, cardId) },
                                enabled = idx < cards.lastIndex,
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text("↓")
                            }
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
            ) {
                OutlinedButton(
                    onClick = { onCollapseAllInTab(selectedTab) },
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                ) {
                    Text(
                        UiText.get(context, "Свернуть все", "Collapse all"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { onExpandAllInTab(selectedTab) },
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                ) {
                    Text(
                        UiText.get(context, "Развернуть все", "Expand all"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)
            ) {
                OutlinedButton(
                    onClick = { onResetTab(selectedTab) },
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(context, "Сбросить вкладку", "Reset tab"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onResetAll,
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(context, "Сбросить везде", "Reset all"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PaletteSwatchCard(
    palette: SentinelPalette,
    selected: Boolean,
    isRussian: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(palette.swatchLight),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(palette.swatchDark)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = palette.label(isRussian),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = palette.subtitle(isRussian),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AppearanceCardPreview() {
    MaterialTheme(colorScheme = sentinelAmoledCobaltDark, shapes = sentinelShapes) {
        AppearanceAndBehaviorCard(
            themeMode = SentinelThemeMode.DARK,
            palette = SentinelPalette.AMOLED_COBALT,
            detailedView = false,
            neighborSpoilerThreshold = 4,
            onSelectThemeMode = {},
            onSelectPalette = {},
            onDetailedViewChanged = {},
            onSelectNeighborSpoiler = {}
        )
    }
}
