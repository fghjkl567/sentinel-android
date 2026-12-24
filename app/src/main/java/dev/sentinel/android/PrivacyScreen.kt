package dev.sentinel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PrivacyScreen(
    state: PrivacyUiState,
    detailedView: Boolean,
    pinEnabled: Boolean,
    pinBoundJournal: Boolean,
    canDisablePin: Boolean,
    autoLockEnabled: Boolean,
    autoLockTimeoutMs: Long,
    stopMicOnBackground: Boolean,
    onOpenPrivacyDashboard: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onAutoLockEnabledChanged: (Boolean) -> Unit,
    onCycleAutoLockTimeout: () -> Unit,
    onStopMicOnBackgroundChanged: (Boolean) -> Unit,
    onLockNow: () -> Unit,
    onChangePin: () -> Unit,
    onProtectJournalWithPin: () -> Unit,
    onDisablePin: () -> Unit,
    onSetupPin: () -> Unit,
    exportStatus: String? = null,
    onExportRedactedReport: () -> Unit = {},
    onCopyRedactedReport: () -> Unit = {},
    storageLimits: StorageLimitsConfig = StorageLimitsConfig.Defaults,
    onCycleBaselineMaxEntries: () -> Unit = {},
    onCycleBaselineRetentionDays: () -> Unit = {},
    onCycleRoomImportMaxRows: () -> Unit = {},
    onCycleWaterfallMaxFrames: () -> Unit = {},
    onCycleOpenCellIdCacheTtl: () -> Unit = {},
    onResetStorageLimits: () -> Unit = {},
    journalWindow: JournalRetentionWindow = JournalRetentionWindow.ALL,
    onCycleJournalWindow: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val journalStatusText = state.journalStatus ?: UiText.get(context, "Зашифрованный локальный журнал")

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            UiText.get(context, "Приватность, блокировка и журнал", "Privacy, lock and journal"),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            UiText.get(
                context,
                "Разрешения Sentinel, блокировка входа и шифрование локального журнала сгруппированы ниже.",
                "Sentinel permissions, app-access lock and local journal encryption are grouped below."
            ),
            style = MaterialTheme.typography.bodySmall
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CardHeadingRow(
                    title = UiText.get(context, "Проверка приватности", "Privacy inspector"),
                    helpTopicId = "privacy"
                )
                val declared = state.permissions.filter { it.requested }
                val notRequested = state.permissions.filterNot { it.requested }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            UiText.get(context, "Разрешения самого Sentinel"),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            UiText.get(
                                context,
                                "Заявлено: ${declared.size} · выдано: ${declared.count { it.granted }}",
                                "Declared: ${declared.size} · granted: ${declared.count { it.granted }}"
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        for (entry in declared) {
                            val grantState = if (entry.granted) UiText.get(context, "Разрешено") else UiText.get(context, "Не разрешено")
                            Text("${entry.label}: $grantState", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            UiText.get(context, "Не запрашиваются Sentinel", "Not requested by Sentinel"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (detailedView) {
                            for (entry in notRequested) {
                                Text("${entry.label}: ${UiText.get(context, "Не запрашивается")}", style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Text(notRequested.joinToString { it.label }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(
                    UiText.get(context, "Этот экран проверяет разрешения Sentinel. Обзор остальных приложений ограничен Android; для полного списка используйте системную панель конфиденциальности."),
                    style = MaterialTheme.typography.bodySmall
                )
                if (detailedView) {
                    val isRussian = UiText.isRussian(context)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                UiText.get(context, "Памятка по панели приватности Android", "Android privacy & app-ops guidance"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            for (tip in AppPrivacyGuidanceCatalog.tips(android.os.Build.VERSION.SDK_INT)) {
                                Text(tip.format(isRussian), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Button(onClick = onOpenPrivacyDashboard, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(UiText.get(context, "Открыть панель конфиденциальности Android"))
                }
                Button(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(UiText.get(context, "Настройки разрешений Sentinel"))
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    UiText.get(context, "Защита приложения"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            UiText.get(context, "Вход в приложение (PIN)", "App access (PIN)"),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(UiText.appAccessStatus(context, pinEnabled), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            UiText.get(context, "Шифрование журнала", "Journal encryption"),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(UiText.journalEncryptionStatus(context, pinBoundJournal), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            UiText.get(
                                context,
                                "PIN закрывает доступ к интерфейсу Sentinel. Журнал по умолчанию зашифрован ключом Android Keystore; привязка ключа журнала к PIN включается отдельно.",
                                "The PIN gates access to the Sentinel interface. By default the journal uses an Android Keystore key; binding the journal key to your PIN is a separate step."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (pinEnabled) {
                    Text(
                        UiText.get(context, "Блокировка входа", "App lock"),
                        style = MaterialTheme.typography.titleSmall
                    )
                    RowSwitch(
                        label = UiText.get(context, "Автоблокировка PIN"),
                        checked = autoLockEnabled,
                        onCheckedChange = onAutoLockEnabledChanged
                    )
                    Text(UiText.get(context, "Блокировать после ухода из приложения"), style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = onCycleAutoLockTimeout,
                        enabled = autoLockEnabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            UiText.get(context, "Интервал: ", "Interval: ") + when (autoLockTimeoutMs) {
                                0L -> UiText.get(context, "сразу")
                                60_000L -> UiText.get(context, "1 минута")
                                300_000L -> UiText.get(context, "5 минут")
                                900_000L -> UiText.get(context, "15 минут")
                                1_800_000L -> UiText.get(context, "30 минут")
                                else -> UiText.get(context, "1 час")
                            } + UiText.get(context, " · изменить")
                        )
                    }
                    RowSwitch(
                        label = UiText.get(context, "Останавливать микрофон при сворачивании"),
                        checked = stopMicOnBackground,
                        onCheckedChange = onStopMicOnBackgroundChanged
                    )
                    Text(
                        UiText.get(context, "Если автоблокировка выключена, PIN всё ещё можно запросить вручную. При включённой защите новый запуск приложения блокируется, если период ожидания истёк."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = onLockNow, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(UiText.get(context, "Заблокировать сейчас"))
                    }
                    Button(onClick = onChangePin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(UiText.get(context, "Сменить PIN", "Change PIN"))
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                UiText.get(context, "Защита ключа журнала", "Journal key protection"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (!pinBoundJournal) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Перенос свяжет ключ журнала с PIN и Android Keystore. Отменить его нельзя.",
                                        "Migration binds the journal key to your PIN and Android Keystore. It cannot be undone."
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(onClick = onProtectJournalWithPin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text(UiText.get(context, "Защитить журнал PIN-кодом", "Protect journal with PIN"))
                                }
                                if (canDisablePin) {
                                    Button(onClick = onDisablePin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Text(UiText.get(context, "Отключить PIN", "Disable PIN"))
                                    }
                                }
                            } else {
                                Text(
                                    UiText.get(
                                        context,
                                        "Журнал защищён PIN и Android Keystore. После перезапуска потребуется PIN.",
                                        "Journal protected by PIN and Android Keystore. Restarting requires your PIN."
                                    )
                                )
                            }
                        }
                    }
                } else {
                    Button(onClick = onSetupPin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(UiText.get(context, "Настроить PIN-защиту"))
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    UiText.get(context, "Журнал событий", "Event journal"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (pinBoundJournal) UiText.get(context, "Ключ: PIN + Android Keystore", "Key: PIN + Android Keystore")
                            else UiText.get(context, "Ключ: Android Keystore", "Key: Android Keystore"),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        val nowMs = System.currentTimeMillis()
                        val filteredEvents = state.journalEvents.filter { journalWindow.includes(it.timestampMs, nowMs) }
                        Text(journalStatusText, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            UiText.get(
                                context,
                                "Показано: ${filteredEvents.takeLast(20).size} из ${filteredEvents.size} (всего в vault: ${state.journalEvents.size} / ${StorageBudgetCatalog.JOURNAL_MAX_ENTRIES})",
                                "Showing ${filteredEvents.takeLast(20).size} of ${filteredEvents.size} (vault total: ${state.journalEvents.size} / ${StorageBudgetCatalog.JOURNAL_MAX_ENTRIES})"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Button(
                    onClick = onCycleJournalWindow,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    val isRussian = UiText.isRussian(context)
                    Text(
                        UiText.get(
                            context,
                            "Период журнала: ${journalWindow.label(true)} · изменить",
                            "Journal window: ${journalWindow.label(false)} · change"
                        )
                    )
                }
                val visibleEvents = state.journalEvents.filter { journalWindow.includes(it.timestampMs, System.currentTimeMillis()) }
                if (visibleEvents.isEmpty()) {
                    Text(UiText.get(context, "Пока нет записей."), style = MaterialTheme.typography.bodySmall)
                } else {
                    for (event in visibleEvents.takeLast(20).asReversed()) {
                        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                            .format(Date(event.timestampMs))
                        Text("$time · ${event.category}", style = MaterialTheme.typography.labelLarge)
                        Text(event.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Button(
                    onClick = onExportRedactedReport,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Экспорт обезличенного отчёта", "Export redacted report"))
                }
                Button(
                    onClick = onCopyRedactedReport,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(
                        UiText.get(
                            context,
                            "Копировать отчёт (защищённый буфер)",
                            "Copy report (sensitive clipboard)"
                        )
                    )
                }
                exportStatus?.let { status ->
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    UiText.get(context, "История хранится локально в AES-GCM vault. Сырые аудиоданные, PIN, API-ключи и идентификаторы сот в журнал не записываются."),
                    style = MaterialTheme.typography.bodySmall
                )
                if (detailedView) {
                    val isRussian = UiText.isRussian(context)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                UiText.get(context, "Квоты хранения и буфер обмена", "Storage quotas & clipboard discipline"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            for (budget in StorageBudgetCatalog.entriesFor(storageLimits)) {
                                Text(budget.formatLine(isRussian), style = MaterialTheme.typography.bodySmall)
                            }
                            Button(
                                onClick = onCycleBaselineMaxEntries,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                val label = storageLimits.baselineMaxEntries?.toString()
                                    ?: UiText.get(context, "Без лимита", "Unlimited")
                                Text(UiText.get(context, "Лимит знакомых БС: $label · изменить", "Familiar-cell cap: $label · change"))
                            }
                            Button(
                                onClick = onCycleBaselineRetentionDays,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                val label = storageLimits.baselineRetentionDays?.let {
                                    UiText.get(context, "$it дн.", "$it d")
                                } ?: UiText.get(context, "Без срока", "No expiry")
                                Text(UiText.get(context, "Срок хранения БС: $label · изменить", "Cell retention: $label · change"))
                            }
                            Button(
                                onClick = onCycleRoomImportMaxRows,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                val label = storageLimits.roomImportMaxRows?.toString()
                                    ?: UiText.get(context, "Без лимита", "Unlimited")
                                Text(UiText.get(context, "Лимит CSV-импорта Room: $label · изменить", "Room CSV import cap: $label · change"))
                            }
                            Button(
                                onClick = onCycleWaterfallMaxFrames,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Кадры водопада спектра: ${storageLimits.waterfallMaxFrames} · изменить",
                                        "Spectrum waterfall frames: ${storageLimits.waterfallMaxFrames} · change"
                                    )
                                )
                            }
                            Button(
                                onClick = onCycleOpenCellIdCacheTtl,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                val label = storageLimits.openCellIdCacheTtlMinutes?.let {
                                    UiText.get(context, "$it мин", "$it min")
                                } ?: UiText.get(context, "До блокировки", "Until lock")
                                Text(UiText.get(context, "TTL кэша OpenCellID: $label · изменить", "OpenCellID cache TTL: $label · change"))
                            }
                            if (!storageLimits.isDefault) {
                                Button(
                                    onClick = onResetStorageLimits,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(UiText.get(context, "Сбросить лимиты по умолчанию", "Reset default limits"))
                                }
                            }
                            Text(
                                StorageBudgetCatalog.nonWipeDisclosure(isRussian),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RowSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Preview(showBackground = true)
@Composable
private fun PrivacyScreenLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        PrivacyScreen(
            state = PrivacyUiState(
                permissions = listOf(
                    PrivacyInspector.Entry("android.permission.RECORD_AUDIO", "Microphone", requested = true, granted = false),
                    PrivacyInspector.Entry("android.permission.CAMERA", "Camera", requested = false, granted = false)
                )
            ),
            detailedView = false,
            pinEnabled = false,
            pinBoundJournal = false,
            canDisablePin = false,
            autoLockEnabled = true,
            autoLockTimeoutMs = 300_000L,
            stopMicOnBackground = true,
            onOpenPrivacyDashboard = {},
            onOpenAppSettings = {},
            onAutoLockEnabledChanged = {},
            onCycleAutoLockTimeout = {},
            onStopMicOnBackgroundChanged = {},
            onLockNow = {},
            onChangePin = {},
            onProtectJournalWithPin = {},
            onDisablePin = {},
            onSetupPin = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PrivacyScreenProtectedDarkPreview() {
    MaterialTheme(colorScheme = sentinelDark) {
        PrivacyScreen(
            state = PrivacyUiState(
                permissions = listOf(
                    PrivacyInspector.Entry("android.permission.RECORD_AUDIO", "Microphone", requested = true, granted = true),
                    PrivacyInspector.Entry("android.permission.CAMERA", "Camera", requested = false, granted = false)
                ),
                journalEvents = listOf(
                    EventLogger.Event(1_700_000_000_000L, "CELL", "Snapshot updated; available observations: 2")
                ),
                journalStatus = "Event saved to the encrypted journal"
            ),
            detailedView = true,
            pinEnabled = true,
            pinBoundJournal = false,
            canDisablePin = true,
            autoLockEnabled = true,
            autoLockTimeoutMs = 60_000L,
            stopMicOnBackground = true,
            onOpenPrivacyDashboard = {},
            onOpenAppSettings = {},
            onAutoLockEnabledChanged = {},
            onCycleAutoLockTimeout = {},
            onStopMicOnBackgroundChanged = {},
            onLockNow = {},
            onChangePin = {},
            onProtectJournalWithPin = {},
            onDisablePin = {},
            onSetupPin = {}
        )
    }
}
