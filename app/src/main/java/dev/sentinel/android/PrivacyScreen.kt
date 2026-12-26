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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    duressPinConfigured: Boolean = false,
    guestPinConfigured: Boolean = false,
    emergencyContactConfig: EmergencyContactConfig = EmergencyContactConfig(),
    secondaryPinStatus: String? = null,
    onConfigureDuressPin: (currentPrimary: String, duress: String, confirm: String, accepted: Boolean) -> Unit = { _, _, _, _ -> },
    onDisableDuressPin: (currentPrimary: String) -> Unit = {},
    onConfigureGuestPin: (currentPrimary: String, guest: String, confirm: String) -> Unit = { _, _, _ -> },
    onDisableGuestPin: (currentPrimary: String) -> Unit = {},
    onSaveEmergencyContact: (enabled: Boolean, recipient: String, message: String) -> Unit = { _, _, _ -> },
    deviceWipeConfig: DeviceWipeConfig = DeviceWipeConfig(),
    deviceAdminActive: Boolean = false,
    onUpdateDeviceWipeConfig: (DeviceWipeConfig) -> Unit = {},
    onRequestDeviceAdmin: () -> Unit = {},
    onRevokeDeviceAdmin: () -> Unit = {},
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
                    if (canDisablePin) {
                        OutlinedButton(onClick = onDisablePin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(UiText.get(context, "Отключить / удалить PIN", "Disable / remove PIN"))
                        }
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
                                        "Перенос свяжет ключ журнала с PIN и Android Keystore. При отключении PIN журнал автоматически перешифруется обратно на ключ Android Keystore.",
                                        "Migration binds the journal key to your PIN and Android Keystore. If you disable PIN later, the journal is re-encrypted back to Android Keystore."
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(onClick = onProtectJournalWithPin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text(UiText.get(context, "Защитить журнал PIN-кодом", "Protect journal with PIN"))
                                }
                            } else {
                                Text(
                                    UiText.get(
                                        context,
                                        "Журнал защищён PIN и Android Keystore. После перезапуска потребуется PIN. При отключении PIN выше журнал сохранится и вернётся под ключ Android Keystore.",
                                        "Journal protected by PIN and Android Keystore. Restarting requires your PIN. Disabling PIN above keeps your entries under Android Keystore."
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    var emergencyExpanded by remember { mutableStateOf(false) }
                    var secPrimaryPin by remember { mutableStateOf("") }
                    var secDuressPin by remember { mutableStateOf("") }
                    var secDuressConfirm by remember { mutableStateOf("") }
                    var duressAccepted by remember { mutableStateOf(false) }
                    var secGuestPin by remember { mutableStateOf("") }
                    var secGuestConfirm by remember { mutableStateOf("") }
                    var contactEnabled by remember(emergencyContactConfig.enabled) { mutableStateOf(emergencyContactConfig.enabled) }
                    var contactRecipient by remember(emergencyContactConfig.recipient) { mutableStateOf(emergencyContactConfig.recipient) }
                    var contactMessage by remember(emergencyContactConfig.message) { mutableStateOf(emergencyContactConfig.message) }

                    OutlinedButton(
                        onClick = { emergencyExpanded = !emergencyExpanded },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (emergencyExpanded) {
                                UiText.get(context, "Скрыть Duress / Гостевой PIN / Контакт ▲", "Hide Duress / Guest PIN / Contact ▲")
                            } else {
                                UiText.get(
                                    context,
                                    "Duress PIN (${if (duressPinConfigured) "ВКЛ" else "ВЫКЛ"}) · Гостевой PIN (${if (guestPinConfigured) "ВКЛ" else "ВЫКЛ"}) ▼",
                                    "Duress PIN (${if (duressPinConfigured) "ON" else "OFF"}) · Guest PIN (${if (guestPinConfigured) "ON" else "OFF"}) ▼"
                                )
                            }
                        )
                    }
                    if (emergencyExpanded) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    UiText.get(context, "PIN принуждения (Duress) и Гостевой PIN", "Duress PIN & Guest PIN"),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    UiText.get(
                                        context,
                                        "Duress PIN необратимо отзывает ключи хранилища Sentinel, проверяет недоступность расшифровки и очищает файлы приложения (не стирает устройство и не обещает перезапись NAND). Настройка и проверка никогда не удаляют данные.",
                                        "Duress PIN irreversibly revokes Sentinel vault keys, verifies decryption is blocked, and cleans up app files (cannot wipe the device or guarantee NAND overwrite). Setup and verification never erase data."
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                PinInput(secPrimaryPin, UiText.get(context, "Текущий основной PIN", "Current primary PIN"), true) { secPrimaryPin = it }
                                PinInput(secDuressPin, UiText.get(context, "Новый Duress PIN (6–12 цифр)", "New Duress PIN (6–12 digits)"), true) { secDuressPin = it }
                                PinInput(secDuressConfirm, UiText.get(context, "Повторите Duress PIN", "Repeat Duress PIN"), true) { secDuressConfirm = it }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Checkbox(checked = duressAccepted, onCheckedChange = { duressAccepted = it })
                                    Text(
                                        UiText.get(
                                            context,
                                            "Понимаю необратимые последствия отзыва ключей при вводе Duress PIN",
                                            "I understand the irreversible key-revocation consequences of entering the Duress PIN"
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Button(
                                    onClick = {
                                        onConfigureDuressPin(secPrimaryPin, secDuressPin, secDuressConfirm, duressAccepted)
                                        secPrimaryPin = ""; secDuressPin = ""; secDuressConfirm = ""
                                    },
                                    enabled = duressAccepted && secPrimaryPin.isNotEmpty() && secDuressPin.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(UiText.get(context, "Сохранить Duress PIN", "Save Duress PIN"))
                                }
                                if (duressPinConfigured) {
                                    OutlinedButton(
                                        onClick = {
                                            onDisableDuressPin(secPrimaryPin)
                                            secPrimaryPin = ""
                                        },
                                        enabled = secPrimaryPin.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(UiText.get(context, "Отключить Duress PIN", "Disable Duress PIN"))
                                    }
                                }
                                Text(
                                    UiText.get(
                                        context,
                                        "Гостевой PIN открывает только разрешённый поднабор (профиль, гигиена, радио-периметр) без доступа к журналу/ключам и без дублирования хранилища.",
                                        "Guest PIN opens only an allowlisted view (profile, hygiene, radio perimeter) with no vault/key access and zero duplicate storage."
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                PinInput(secGuestPin, UiText.get(context, "Новый Гостевой PIN (6–12 цифр)", "New Guest PIN (6–12 digits)"), true) { secGuestPin = it }
                                PinInput(secGuestConfirm, UiText.get(context, "Повторите Гостевой PIN", "Repeat Guest PIN"), true) { secGuestConfirm = it }
                                Button(
                                    onClick = {
                                        onConfigureGuestPin(secPrimaryPin, secGuestPin, secGuestConfirm)
                                        secPrimaryPin = ""; secGuestPin = ""; secGuestConfirm = ""
                                    },
                                    enabled = secPrimaryPin.isNotEmpty() && secGuestPin.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(UiText.get(context, "Сохранить Гостевой PIN", "Save Guest PIN"))
                                }
                                if (guestPinConfigured) {
                                    OutlinedButton(
                                        onClick = {
                                            onDisableGuestPin(secPrimaryPin)
                                            secPrimaryPin = ""
                                        },
                                        enabled = secPrimaryPin.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(UiText.get(context, "Отключить Гостевой PIN", "Disable Guest PIN"))
                                    }
                                }
                                Text(
                                    EmergencyContactNotifier.honestDisclaimer(UiText.isRussian(context)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        UiText.get(context, "Уведомлять контакт при Duress (opt-in)", "Notify contact on Duress (opt-in)"),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(checked = contactEnabled, onCheckedChange = { contactEnabled = it })
                                }
                                OutlinedTextField(
                                    value = contactRecipient,
                                    onValueChange = { contactRecipient = it },
                                    label = { Text(UiText.get(context, "Контакт (номер/получатель)", "Contact (number/recipient)")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = contactMessage,
                                    onValueChange = { contactMessage = it },
                                    label = { Text(UiText.get(context, "Текст уведомления", "Notification message")) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = { onSaveEmergencyContact(contactEnabled, contactRecipient, contactMessage) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(UiText.get(context, "Сохранить настройки контакта", "Save contact settings"))
                                }
                                Text(
                                    UiText.get(
                                        context,
                                        "Полный заводской сброс устройства по Duress PIN (Android Device Admin)",
                                        "Full-device Factory Reset on Duress PIN (Android Device Admin)"
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    DeviceWipeCoordinator.honestWipeExplanation(UiText.isRussian(context)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    if (deviceAdminActive) {
                                        UiText.get(context, "Статус Android Device Admin: АКТИВЕН", "Android Device Admin status: ACTIVE")
                                    } else {
                                        UiText.get(context, "Статус Android Device Admin: НЕ ВЫДАН", "Android Device Admin status: NOT GRANTED")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (deviceAdminActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                RowSwitch(
                                    label = UiText.get(
                                        context,
                                        "Перезаписывать файлы Sentinel случайными байтами перед удалением (best-effort)",
                                        "Overwrite Sentinel files with random bytes before delete (best-effort)"
                                    ),
                                    checked = deviceWipeConfig.overwriteSentinelFilesBeforeDelete,
                                    onCheckedChange = {
                                        onUpdateDeviceWipeConfig(deviceWipeConfig.copy(overwriteSentinelFilesBeforeDelete = it))
                                    }
                                )
                                RowSwitch(
                                    label = UiText.get(
                                        context,
                                        "Выполнять системный заводской сброс всего телефона при вводе Duress PIN",
                                        "Trigger full Android Factory Reset when Duress PIN is entered"
                                    ),
                                    checked = deviceWipeConfig.factoryResetOnDuressEnabled,
                                    enabled = deviceAdminActive || !deviceWipeConfig.factoryResetOnDuressEnabled,
                                    onCheckedChange = { enabled ->
                                        if (enabled && !deviceAdminActive) {
                                            onRequestDeviceAdmin()
                                        } else {
                                            onUpdateDeviceWipeConfig(deviceWipeConfig.copy(factoryResetOnDuressEnabled = enabled))
                                        }
                                    }
                                )
                                if (deviceWipeConfig.factoryResetOnDuressEnabled) {
                                    RowSwitch(
                                        label = UiText.get(
                                            context,
                                            "Также очищать внешний накопитель (WIPE_EXTERNAL_STORAGE)",
                                            "Also wipe external storage (WIPE_EXTERNAL_STORAGE)"
                                        ),
                                        checked = deviceWipeConfig.wipeExternalStorage,
                                        onCheckedChange = {
                                            onUpdateDeviceWipeConfig(deviceWipeConfig.copy(wipeExternalStorage = it))
                                        }
                                    )
                                }
                                if (!deviceAdminActive) {
                                    OutlinedButton(
                                        onClick = onRequestDeviceAdmin,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(UiText.get(context, "Выдать права Android Device Admin", "Grant Android Device Admin"))
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = onRevokeDeviceAdmin,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(UiText.get(context, "Отозвать права Device Admin", "Revoke Device Admin"))
                                    }
                                }
                                Text(
                                    UiText.get(
                                        context,
                                        "Последний статус доставки: ${emergencyContactConfig.lastStatus.name}",
                                        "Last delivery status: ${emergencyContactConfig.lastStatus.name}"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                secondaryPinStatus?.let { msg ->
                                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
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
