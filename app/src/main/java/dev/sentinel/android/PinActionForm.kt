package dev.sentinel.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

internal enum class PinAction { Change, Disable }

@Composable
internal fun PinActionForm(
    action: PinAction,
    busy: Boolean,
    message: String,
    onCancel: () -> Unit,
    onSubmit: (CharArray, CharArray, CharArray) -> Unit
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val changing = action == PinAction.Change
    val matches = replacement == repeated && replacement != current &&
        replacement.length in AppLockStore.MIN_PIN_LENGTH..AppLockStore.MAX_PIN_LENGTH
    BackHandler { if (!busy) onCancel() }
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SentinelHeading()
        Text(
            if (changing) UiText.get(context, "Смена PIN", "Change PIN")
            else UiText.get(context, "Отключение PIN", "Disable PIN"),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            if (changing) UiText.get(context,
                "Введите действующий PIN и дважды новый PIN из 6–12 цифр. Выберите другой код. Записи сохранятся.",
                "Enter your current PIN and a different 6–12 digit PIN twice. Your records will be kept.")
            else UiText.get(context,
                "Введите действующий PIN. Вход по PIN (а также Гостевой и Duress PIN) будет отключён, а записи журнала сохранятся с шифрованием Android Keystore. Любой с доступом к разблокированному телефону сможет открыть приложение.",
                "Enter your current PIN. App PIN (plus Guest and Duress PINs) will be removed while your journal entries remain encrypted with Android Keystore. Anyone holding the unlocked device will be able to open the app.")
        )
        PinInput(current, UiText.get(context, "Действующий PIN", "Current PIN"), !busy) { current = it }
        if (changing) {
            PinInput(replacement, UiText.get(context, "Новый PIN"), !busy) { replacement = it }
            PinInput(repeated, UiText.get(context, "Повторите PIN"), !busy) { repeated = it }
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = {
                onSubmit(current.toCharArray(), replacement.toCharArray(), repeated.toCharArray())
                current = ""
                replacement = ""
                repeated = ""
            },
            enabled = !busy && current.isNotEmpty() && (!changing || matches),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(when {
                busy -> UiText.get(context, "Проверка…")
                changing -> UiText.get(context, "Сохранить новый PIN", "Save new PIN")
                else -> UiText.get(context, "Подтвердить отключение", "Confirm removal")
            })
        }
        Button(onClick = onCancel, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(UiText.get(context, "Отмена")) }
    }
}

@Composable
internal fun PinInput(value: String, title: String, enabled: Boolean, update: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { update(it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH)) },
        label = { Text(title) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        enabled = enabled, modifier = Modifier.fillMaxWidth()
    )
}
