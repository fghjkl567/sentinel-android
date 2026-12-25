package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun DeviceHygieneScreen(
    state: DeviceHygieneUiState,
    detailedView: Boolean,
    activeCameraIds: Set<String> = emptySet(),
    cameraAlerts: Int = 0,
    onRefresh: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenPrivacyDashboard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val snapshot = state.snapshot
    val assessment = snapshot?.let { DeviceHygieneEvaluator.evaluate(it, isRussian) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardHeadingRow(
                title = UiText.get(
                    context,
                    "Гигиена устройства и аудиомаршрут",
                    "Device hygiene & audio route"
                ),
                helpTopicId = "hygiene"
            )
            Text(
                text = UiText.get(
                    context,
                    "Локальная проверка блокировки экрана, ADB, патча безопасности, активных аудиозаписей и внешнего аудиовхода без дополнительных разрешений.",
                    "Local check of screen lock, ADB, security patch, active audio recording sessions and external audio inputs with zero extra permissions."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (state.refreshFailed) {
                Text(
                    text = UiText.get(
                        context,
                        "Не удалось обновить проверку гигиены устройства.",
                        "Could not refresh device hygiene status."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (assessment != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = assessment.summary,
                            color = if (assessment.warningCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                        val recText = when (val rec = snapshot.activeRecordingCount) {
                            null -> UiText.get(context, "Активные записи: недоступно (API < 24)", "Active recordings: unavailable (API < 24)")
                            else -> UiText.get(context, "Активные записи: $rec", "Active recordings: $rec")
                        }
                        Text(text = recText, style = MaterialTheme.typography.bodySmall)
                    }
                }

                val visibleItems = if (detailedView) {
                    assessment.items
                } else {
                    assessment.items.filter {
                        it.severity == HygieneSeverity.WARNING ||
                            it.code == "ACTIVE_RECORDINGS" ||
                            it.code == "EXTERNAL_AUDIO_INPUT"
                    }
                }
                for (item in visibleItems) {
                    val prefix = when (item.severity) {
                        HygieneSeverity.OK -> "[OK]"
                        HygieneSeverity.WARNING -> UiText.get(context, "[Внимание]", "[Warning]")
                        HygieneSeverity.INFO -> UiText.get(context, "[Справка]", "[Info]")
                    }
                    Text(
                        text = "$prefix ${item.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (item.severity == HygieneSeverity.WARNING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    if (detailedView || item.severity == HygieneSeverity.WARNING) {
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Обновить проверку гигиены", "Refresh hygiene check"))
            }
            OutlinedButton(
                onClick = onOpenSecuritySettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Настройки безопасности Android", "Android security settings"))
            }
            OutlinedButton(
                onClick = onOpenAccessibilitySettings,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Спецвозможности (Accessibility · аудит чтения экрана)", "Accessibility services (screen-read audit)"))
            }
            if (snapshot?.adbEnabled == true || snapshot?.developerOptionsEnabled == true) {
                OutlinedButton(
                    onClick = onOpenDeveloperSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(UiText.get(context, "Параметры разработчика", "Developer options"))
                }
            }

            // Camera Activity Monitor + Android 12+ Privacy Dashboard
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(context, "Контроль камеры и датчиков", "Camera & sensor guard"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (activeCameraIds.isNotEmpty()) {
                                UiText.get(context, "Камера занята!", "Camera busy!")
                            } else {
                                UiText.get(context, "Свободна · $cameraAlerts", "Idle · $cameraAlerts")
                            },
                            tone = if (activeCameraIds.isNotEmpty()) StatusTone.WARN else StatusTone.OK
                        )
                    }
                    Text(
                        UiText.get(
                            context,
                            "Sentinel фиксирует занятие камеры сторонними приложениями без запроса доступа к камере и записывает события в журнал. Для отключения датчиков на уровне ОС используйте Privacy Dashboard Android 12+.",
                            "Sentinel detects when another app occupies the camera without requesting CAMERA permission and logs events locally. Use Android 12+ Privacy Dashboard to review or cut hardware mic/camera access."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenPrivacyDashboard,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Privacy Dashboard Android (микрофон / камера)", "Android Privacy Dashboard (mic / camera)"))
                    }
                }
            }

            // Alternative detection methods when Android mutes/disables microphone or camera
            val scope = rememberCoroutineScope()
            var magReading by remember { mutableStateOf<Float?>(null) }
            var magBaseline by remember { mutableStateOf<Float?>(null) }
            var samplingMag by remember { mutableStateOf(false) }
            val fallbackSnapshot = remember(state.snapshot, activeCameraIds, magReading, magBaseline) {
                SensorFallbackMonitor.readSnapshot(
                    context = context,
                    cameraBusyByOtherApp = activeCameraIds.isNotEmpty(),
                    magneticFieldMicroTesla = magReading,
                    magneticBaselineMicroTesla = magBaseline
                )
            }
            val fallbackReport = remember(fallbackSnapshot) {
                SensorFallbackEvaluator.evaluate(fallbackSnapshot)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(
                    1.dp,
                    if (fallbackReport.emfAnomalyDetected) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                )
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(context, "Методы без микрофона / камеры (Fallback)", "Mic/camera-off fallback methods"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f)
                        )
                        HelpIconButton(topicId = "sensor_fallback", compact = true)
                    }
                    Text(
                        if (isRussian) fallbackReport.headlineRu else fallbackReport.headlineEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (fallbackReport.fallbackRecommended || fallbackReport.emfAnomalyDetected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    for (method in fallbackReport.methods) {
                        Text(
                            "• ${if (isRussian) method.titleRu else method.titleEn}: ${if (isRussian) method.statusRu else method.statusEn}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (method.alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (fallbackSnapshot.magnetometerAvailable) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    if (!samplingMag) {
                                        samplingMag = true
                                        scope.launch {
                                            magReading = SensorFallbackMonitor.sampleMagnetometerMicroTesla(context)
                                            samplingMag = false
                                        }
                                    }
                                },
                                enabled = !samplingMag,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text(
                                    if (samplingMag) UiText.get(context, "Замер…", "Sampling…")
                                    else UiText.get(context, "Замер магнитометра", "Sample EMF (µT)")
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!samplingMag) {
                                        samplingMag = true
                                        scope.launch {
                                            val sample = SensorFallbackMonitor.sampleMagnetometerMicroTesla(context)
                                            if (sample != null) {
                                                magBaseline = sample
                                                magReading = sample
                                            }
                                            samplingMag = false
                                        }
                                    }
                                },
                                enabled = !samplingMag,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text(UiText.get(context, "Калибровать фон", "Calibrate baseline"))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DeviceHygieneScreenLightPreview() {
    MaterialTheme(colorScheme = sentinelLight) {
        DeviceHygieneScreen(
            state = DeviceHygieneUiState(
                snapshot = DeviceHygieneSnapshot(
                    deviceSecure = true,
                    adbEnabled = false,
                    developerOptionsEnabled = false,
                    securityPatch = "2026-11-05",
                    activeRecordingCount = 0,
                    externalAudioInputs = listOf(ExternalAudioInput(ExternalAudioInputKind.USB_AUDIO, "USB-C")),
                    referenceYear = 2026,
                    referenceMonth = 12
                )
            ),
            detailedView = true,
            onRefresh = {},
            onOpenSecuritySettings = {},
            onOpenDeveloperSettings = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DeviceHygieneScreenDarkWarningPreview() {
    MaterialTheme(colorScheme = sentinelDark) {
        DeviceHygieneScreen(
            state = DeviceHygieneUiState(
                snapshot = DeviceHygieneSnapshot(
                    deviceSecure = false,
                    adbEnabled = true,
                    developerOptionsEnabled = true,
                    securityPatch = "2024-01-05",
                    activeRecordingCount = 1,
                    externalAudioInputs = emptyList(),
                    referenceYear = 2026,
                    referenceMonth = 12
                )
            ),
            detailedView = false,
            onRefresh = {},
            onOpenSecuritySettings = {},
            onOpenDeveloperSettings = {}
        )
    }
}
