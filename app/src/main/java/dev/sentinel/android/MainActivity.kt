package dev.sentinel.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SentinelApp() }
    }
}

@Composable
private fun SentinelApp() {
    val context = LocalContext.current
    val lockStore = remember(context) { AppLockStore(context) }
    var unlocked by remember { mutableStateOf(!lockStore.isEnabled) }
    var setupMode by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            if (!unlocked) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("SENTINEL", style = MaterialTheme.typography.headlineMedium)
                    Text("Разблокировка", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH) },
                        label = { Text("PIN-код") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        when (val result = lockStore.verify(pin.toCharArray())) {
                            AppLockStore.VerifyResult.Success -> { unlocked = true; message = "" }
                            is AppLockStore.VerifyResult.RateLimited ->
                                message = "Слишком много попыток. Подождите ${(result.retryAfterMs + 999) / 1000} сек."
                            AppLockStore.VerifyResult.Invalid -> message = "Неверный PIN-код."
                            else -> message = "Не удалось проверить PIN-код."
                        }
                        pin = ""
                    }, modifier = Modifier.fillMaxWidth()) { Text("Разблокировать") }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            } else if (setupMode) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Настройка защиты", style = MaterialTheme.typography.headlineSmall)
                    Text("Создайте PIN из 6–12 цифр. Он защищает только Sentinel и не заменяет блокировку Android.")
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH) },
                        label = { Text("Новый PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH) },
                        label = { Text("Повторите PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        if (pin.length < AppLockStore.MIN_PIN_LENGTH || pin != confirmation) {
                            message = "Нужно минимум 6 цифр; оба PIN должны совпадать."
                        } else if (lockStore.configure(pin.toCharArray())) {
                            pin = ""; confirmation = ""; message = ""; setupMode = false
                        } else message = "Не удалось включить PIN-защиту."
                    }, modifier = Modifier.fillMaxWidth()) { Text("Включить PIN-защиту") }
                    Button(onClick = { setupMode = false; pin = ""; confirmation = ""; message = "" }) { Text("Отмена") }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            } else {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("SENTINEL", style = MaterialTheme.typography.headlineMedium)
                    Text("Локальная диагностика приватности", style = MaterialTheme.typography.bodyLarge)
                    StatusCard("Acoustic Shield", "Аудиоанализ пока не запущен", "Запуск только по команде пользователя")
                    StatusCard("Privacy Inspector", "Подготовка аудита разрешений", "Без скрытого сбора данных")
                    StatusCard("Event log", "Локальный журнал", "События будут сохраняться на устройстве")
                    if (!lockStore.isEnabled) {
                        Button(onClick = { setupMode = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Включить PIN-защиту")
                        }
                    }
                    Text(
                        "Важно: обычное приложение Android не может доказать, что динамик физически используется как микрофон. Sentinel анализирует звук через доступный аудиовход и показывает ограничения измерений.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCard(title: String, status: String, detail: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(status, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
