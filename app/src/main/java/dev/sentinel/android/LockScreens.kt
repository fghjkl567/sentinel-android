package dev.sentinel.android

import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Composable
internal fun StorageBlockedScreen(
    recoveryState: StartupRecoveryState = StartupRecoveryState.AMBIGUOUS_MARKER_BLOCKED,
    statusMessage: String = "",
    onResumeCleanup: (() -> Unit)? = null,
    onConfirmExplicitReset: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val darkTheme = isSystemInDarkTheme()
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    var resetConfirmed by remember(recoveryState) { mutableStateOf(false) }
    MaterialTheme(colorScheme = if (darkTheme) sentinelDark else sentinelLight) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val detail = when (recoveryState) {
                    StartupRecoveryState.AMBIGUOUS_MARKER_BLOCKED -> UiText.get(
                        context,
                        "Не удалось подтвердить состояние данных. Доступ к приложению и автоматическая очистка приостановлены.",
                        "The data state could not be verified. Access and automatic cleanup are blocked."
                    )
                    StartupRecoveryState.CLEANUP_REQUIRED -> UiText.get(
                        context,
                        "Обнаружена незавершённая операция очистки локального хранилища. Завершите офлайн-очистку ключей и остаточных файлов.",
                        "An incomplete local storage cleanup operation was detected. Resume offline key revocation and cleanup."
                    )
                    StartupRecoveryState.READY_FOR_EXPLICIT_RESET -> UiText.get(
                        context,
                        "Ключи прежнего хранилища отозваны, локальные файлы очищены. Для создания нового независимого хранилища требуется явное подтверждение сброса.",
                        "Previous vault keys are revoked and local files are cleared. Explicit reset confirmation is required to initialize a fresh vault."
                    )
                    StartupRecoveryState.NORMAL -> UiText.get(
                        context,
                        "Состояние хранилища восстановлено.",
                        "Storage state recovered."
                    )
                }
                StatusCard(
                    title = "Sentinel",
                    status = UiText.get(context, "Хранилище недоступно", "Storage unavailable"),
                    detail = detail
                )
                if (recoveryState == StartupRecoveryState.CLEANUP_REQUIRED && onResumeCleanup != null) {
                    Button(
                        onClick = onResumeCleanup,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Завершить очистку (офлайн)", "Resume offline cleanup"))
                    }
                }
                if (recoveryState == StartupRecoveryState.READY_FOR_EXPLICIT_RESET && onConfirmExplicitReset != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(checked = resetConfirmed, onCheckedChange = { resetConfirmed = it })
                        Text(
                            UiText.get(
                                context,
                                "Я понимаю, что прежние записи необратимо недоступны, и хочу выполнить сброс для новой установки.",
                                "I understand previous records are irreversibly gone and want to reset for a fresh setup."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedButton(
                        onClick = onConfirmExplicitReset,
                        enabled = resetConfirmed,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Подтвердить явный сброс", "Confirm explicit reset"))
                    }
                }
                if (statusMessage.isNotBlank()) {
                    Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
internal fun UnlockScreen(
    enrollJournal: Boolean,
    pin: String,
    busy: Boolean,
    message: String,
    onPinChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancelEnroll: () -> Unit
) {
    val context = LocalContext.current
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SentinelHeading()
        if (enrollJournal) {
            Text(
                UiText.get(context, "Перенос журнала", "Migrate journal"),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                UiText.get(
                    context,
                    "Введите действующий PIN. После проверки копии прежний ключ будет удалён. Отменить перенос нельзя. При утрате PIN или ключа Android Keystore записи будут недоступны. После перезапуска потребуется PIN.",
                    "Enter your current PIN. After verifying the copy, Sentinel deletes the old key. Migration cannot be undone. Losing your PIN or Android Keystore key means losing access to the records. Restarting requires your PIN."
                )
            )
        } else {
            Text(
                UiText.get(context, "Разблокировать Sentinel", "Unlock Sentinel"),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
        }
        PinInput(pin, UiText.get(context, "PIN-код"), !busy, onPinChanged)
        Button(
            onClick = onSubmit,
            enabled = !busy && pin.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(
                when {
                    busy -> UiText.get(context, "Проверка…")
                    enrollJournal -> UiText.get(context, "Перенести и открыть", "Migrate and open")
                    else -> UiText.get(context, "Разблокировать")
                }
            )
        }
        if (enrollJournal) {
            Button(onClick = onCancelEnroll, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(UiText.get(context, "Отмена"))
            }
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun PinSetupScreen(
    pin: String,
    confirmation: String,
    busy: Boolean,
    message: String,
    onPinChanged: (String) -> Unit,
    onConfirmationChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SentinelHeading()
        Text(
            UiText.get(context, "Настройка защиты"),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            UiText.get(
                context,
                "Создайте PIN из 6–12 цифр. Он ограничивает доступ к интерфейсу Sentinel и не заменяет блокировку Android. Защита журнала этим PIN включается отдельно.",
                "Create a 6–12 digit PIN. It restricts access to the Sentinel interface and does not replace Android device lock. Protecting the journal with this PIN is a separate step."
            )
        )
        PinInput(pin, UiText.get(context, "Новый PIN"), !busy, onPinChanged)
        PinInput(confirmation, UiText.get(context, "Повторите PIN"), !busy, onConfirmationChanged)
        Button(
            onClick = onSubmit,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(if (busy) UiText.get(context, "Настройка…") else UiText.get(context, "Включить PIN-защиту"))
        }
        Button(onClick = onCancel, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(UiText.get(context, "Отмена"))
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun StatusCard(title: String, status: String, detail: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(status, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UnlockScreenDarkPreview() {
    MaterialTheme(colorScheme = sentinelDark) {
        Surface {
            UnlockScreen(
                enrollJournal = false,
                pin = "",
                busy = false,
                message = "",
                onPinChanged = {},
                onSubmit = {},
                onCancelEnroll = {}
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MigrateJournalLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        Surface {
            UnlockScreen(
                enrollJournal = true,
                pin = "123456",
                busy = false,
                message = "",
                onPinChanged = {},
                onSubmit = {},
                onCancelEnroll = {}
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PinSetupLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        Surface {
            PinSetupScreen(
                pin = "",
                confirmation = "",
                busy = false,
                message = "",
                onPinChanged = {},
                onConfirmationChanged = {},
                onSubmit = {},
                onCancel = {}
            )
        }
    }
}
