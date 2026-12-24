package dev.sentinel.android

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun ProfileScreen(
    state: ProfileUiState,
    detailedView: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profile = state.profile

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardHeadingRow(
                title = UiText.get(
                    context,
                    "Профиль возможностей устройства",
                    "Device capability profile"
                ),
                helpTopicId = "profile"
            )
            Text(
                text = UiText.get(
                    context,
                    "Локальный снимок характеристик Android, разрешений и аудиотракта этого устройства.",
                    "Local snapshot of this device's Android parameters, permissions, and audio capabilities."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = if (profile == null) {
                        UiText.get(
                            context,
                            "Проверяем локальный профиль устройства…",
                            "Checking local device profile…"
                        )
                    } else {
                        UiText.get(
                            context,
                            "Обновляем локальный профиль устройства…",
                            "Refreshing local device profile…"
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (profile == null && !state.refreshFailed) {
                Text(
                    text = UiText.get(
                        context,
                        "Ожидание локального профиля устройства…",
                        "Waiting for local device profile…"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (state.refreshFailed) {
                Text(
                    text = if (profile == null) {
                        UiText.get(
                            context,
                            "Не удалось загрузить профиль устройства.",
                            "Failed to load device profile."
                        )
                    } else {
                        UiText.get(
                            context,
                            "Не удалось обновить профиль устройства. Показан последний успешный результат.",
                            "Failed to refresh device profile. Showing the last successful result."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (profile != null) {
                Text(
                    UiText.get(
                        context,
                        "Android ${profile.androidVersion} · API ${profile.apiLevel}",
                        "Android ${profile.androidVersion} · API ${profile.apiLevel}"
                    )
                )
                Text(
                    UiText.get(
                        context,
                        "Устройство: ${profile.deviceName}",
                        "Device: ${profile.deviceName}"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                if (detailedView) {
                    Text(
                        UiText.get(
                            context,
                            "Телефония: ${if (profile.hasTelephony) "доступна" else "не обнаружена"} · микрофон: ${if (profile.hasMicrophone) "есть" else "не обнаружен"}",
                            "Telephony: ${if (profile.hasTelephony) "available" else "not detected"} · microphone: ${if (profile.hasMicrophone) "present" else "not detected"}"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(
                            context,
                            "Разрешения: микрофон ${if (profile.microphonePermission) "выдано" else "не выдано"} · точная геолокация ${if (profile.fineLocationPermission) "выдана" else "не выдана"}",
                            "Permissions: microphone ${if (profile.microphonePermission) "granted" else "not granted"} · precise location ${if (profile.fineLocationPermission) "granted" else "not granted"}"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    val rates = profile.supportedSampleRates.joinToString {
                        DiagnosticsDisplay.rate(it, UiText.isRussian(context))
                    }
                    Text(
                        UiText.get(
                            context,
                            "AudioRecord: ${rates.ifBlank { "нет доступных частот" }}",
                            "AudioRecord: ${rates.ifBlank { "no available rates" }}"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(
                            context,
                            "Android Keystore: ${if (profile.androidKeystoreAvailable) "доступен" else "недоступен"}",
                            "Android Keystore: ${if (profile.androidKeystoreAvailable) "available" else "unavailable"}"
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    val hardware = profile.audioHardware
                    Text(
                        UiText.get(context, "Микрофон 18–21 кГц: ", "Microphone 18–21 kHz: ") +
                            hardwareSupportLabel(context, hardware.microphoneNearUltrasound),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(context, "Динамик 18–21 кГц: ", "Speaker 18–21 kHz: ") +
                            hardwareSupportLabel(context, hardware.speakerNearUltrasound),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(context, "Источник UNPROCESSED: ", "UNPROCESSED source: ") +
                            hardwareSupportLabel(context, hardware.unprocessedCapture),
                        style = MaterialTheme.typography.bodySmall
                    )
                    val preferredOutput = DiagnosticsDisplay.preferredOutput(
                        hardware.preferredOutputSampleRate,
                        hardware.preferredFramesPerBuffer,
                        UiText.isRussian(context)
                    )
                    Text(
                        UiText.get(context, "Предпочтительный выход: ", "Preferred output: ") +
                            preferredOutput,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        UiText.get(
                            context,
                            "Свойства заявлены системой для стандартного аудиотракта. Это не измерение частотного отклика, громкости или эффективности защиты.",
                            "System-reported properties describe the default audio path, not measured frequency response, loudness or protection efficacy."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    UiText.get(
                        context,
                        "Частоты оценены по размеру буфера AudioRecord. Открытие потока и чувствительность микрофона не проверялись.",
                        "Rates are estimated from AudioRecord buffer sizes. Stream startup and microphone response were not tested."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(
                    if (state.refreshFailed) {
                        UiText.get(
                            context,
                            "Повторить",
                            "Retry"
                        )
                    } else {
                        UiText.get(
                            context,
                            "Обновить профиль устройства",
                            "Refresh device profile"
                        )
                    }
                )
            }
        }
    }
}

private fun hardwareSupportLabel(context: Context, value: HardwareSupport): String = when (value) {
    HardwareSupport.REPORTED_SUPPORTED -> UiText.get(context, "поддержка заявлена", "reported supported")
    HardwareSupport.REPORTED_UNSUPPORTED -> UiText.get(context, "поддержка не заявлена", "reported unsupported")
    HardwareSupport.UNKNOWN -> UiText.get(context, "неизвестно", "unknown")
}

@Preview(showBackground = true)
@Composable
private fun ProfileScreenInitialPreview() {
    MaterialTheme {
        ProfileScreen(
            state = ProfileUiState(
                profile = null,
                isRefreshing = true,
                refreshFailed = false
            ),
            detailedView = false,
            onRefresh = {}
        )
    }
}
