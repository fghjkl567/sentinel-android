package dev.sentinel.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SentinelApp() }
    }
}

@Composable
private fun SentinelApp() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("SENTINEL", style = MaterialTheme.typography.headlineMedium)
                Text("Локальная диагностика приватности", style = MaterialTheme.typography.bodyLarge)
                StatusCard("Acoustic Shield", "Аудиоанализ пока не запущен", "Запуск только по команде пользователя")
                StatusCard("Privacy Inspector", "Подготовка аудита разрешений", "Без скрытого сбора данных")
                StatusCard("Event log", "Локальный журнал", "События будут сохраняться на устройстве")
                Text(
                    "Важно: обычное приложение Android не может доказать, что динамик физически используется как микрофон. Sentinel сможет анализировать звук, поступающий через доступный аудиовход, и отдельно показывать ограничения измерений.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun StatusCard(title: String, status: String, detail: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(status, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
