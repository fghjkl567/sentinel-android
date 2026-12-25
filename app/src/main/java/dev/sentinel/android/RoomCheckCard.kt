package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun RoomCheckCard(
    report: RoomCheckReport,
    onJumpToStep: (String) -> Unit,
    onMagneticAnomalyDetected: (Double, Double) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val haptics = LocalHapticFeedback.current

    var radarActive by remember { mutableStateOf(false) }
    var hapticsEnabled by remember { mutableStateOf(true) }
    var currentUt by remember { mutableDoubleStateOf(MagneticRadarAnalyzer.DEFAULT_AMBIENT_UT) }
    var baselineUt by remember { mutableDoubleStateOf(MagneticRadarAnalyzer.DEFAULT_AMBIENT_UT) }
    var peakDeltaUt by remember { mutableDoubleStateOf(0.0) }
    var lastHapticMs by remember { mutableLongStateOf(0L) }
    var lastLoggedPeakMs by remember { mutableLongStateOf(0L) }

    val sensorAvailable = remember(context) {
        MagneticRadarSensorController(context) {}.isAvailable
    }

    DisposableEffect(radarActive, context) {
        if (!radarActive) {
            onDispose { }
        } else {
            val controller = MagneticRadarSensorController(context) { reading ->
                currentUt = reading
            }
            controller.start()
            onDispose { controller.stop() }
        }
    }

    val radarReading = remember(currentUt, baselineUt) {
        MagneticRadarAnalyzer.evaluate(currentUt, baselineUt)
    }

    LaunchedEffect(radarActive, radarReading.deltaMicroTesla, radarReading.zone) {
        if (!radarActive) return@LaunchedEffect
        if (radarReading.deltaMicroTesla > peakDeltaUt) {
            peakDeltaUt = radarReading.deltaMicroTesla
        }
        val now = System.currentTimeMillis()
        val pulseInterval = radarReading.suggestedPulseIntervalMs
        if (hapticsEnabled && pulseInterval != null && now - lastHapticMs >= pulseInterval) {
            lastHapticMs = now
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (radarReading.zone == MagneticRadarZone.SOURCE_NEAR && now - lastLoggedPeakMs > 15_000L) {
            lastLoggedPeakMs = now
            onMagneticAnomalyDetected(radarReading.currentMicroTesla, radarReading.deltaMicroTesla)
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Мастер «Проверка комнаты»", "Room Check wizard"),
                helpTopicId = "room_check"
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = report.summary,
                        color = if (report.warningSteps > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = UiText.get(
                            context,
                            "Сводка по 4 локальным проверкам помещения. Показывает наблюдаемые сигналы устройства, а не гарантию отсутствия скрытой аппаратуры.",
                            "Summary of 4 local room checks. Reflects device-observable signals, not proof of absence of concealed hardware."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            for (step in report.steps) {
                val badge = when (step.status) {
                    RoomStepStatus.PASS -> "[OK]"
                    RoomStepStatus.WARN -> UiText.get(context, "[Внимание]", "[Warning]")
                    RoomStepStatus.PENDING -> UiText.get(context, "[Ожидание]", "[Pending]")
                }
                Text(
                    text = "$badge ${step.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (step.status == RoomStepStatus.WARN) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = step.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (step.status != RoomStepStatus.PASS) {
                    OutlinedButton(
                        onClick = { onJumpToStep(step.key) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Перейти к шагу", "Go to step"))
                    }
                }
            }

            // Interactive µT Magnetic Radar ("Hot/Cold" concealed electronics sweep)
            if (sensorAvailable) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        1.dp,
                        if (radarActive && radarReading.zone == MagneticRadarZone.SOURCE_NEAR) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        }
                    )
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = UiText.get(context, "µT-радар электроники (горячо / холодно)", "µT electronics radar (hot / cold)"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(
                                text = if (radarActive) radarReading.zone.label(isRussian) else UiText.get(context, "Выкл", "Off"),
                                tone = when {
                                    !radarActive -> StatusTone.NEUTRAL
                                    radarReading.zone == MagneticRadarZone.SOURCE_NEAR -> StatusTone.ALERT
                                    radarReading.zone == MagneticRadarZone.HOT -> StatusTone.WARN
                                    radarReading.zone == MagneticRadarZone.WARM -> StatusTone.WARN
                                    else -> StatusTone.OK
                                }
                            )
                        }
                        Text(
                            text = UiText.get(
                                context,
                                "Откалибруйте фон в центре комнаты, затем медленно проведите смартфоном вдоль розеток, ламп, рам и зеркал. Скачок ΔµT указывает на катушки, магниты, динамики или скрытые блоки питания.",
                                "Calibrate baseline in the center of the room, then slowly sweep along outlets, lamps, frames and mirrors. A ΔµT spike highlights coils, magnets, speakers or hidden power supplies."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        val fillColor = when (radarReading.zone) {
                            MagneticRadarZone.COLD -> Color(0xFF22C55E)
                            MagneticRadarZone.WARM -> Color(0xFFEAB308)
                            MagneticRadarZone.HOT -> Color(0xFFF97316)
                            MagneticRadarZone.SOURCE_NEAR -> Color(0xFFEF4444)
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                        ) {
                            drawRoundRect(
                                color = trackColor,
                                cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                            )
                            val fillWidth = (size.width * (if (radarActive) radarReading.normalizedHeat else 0f))
                                .coerceAtLeast(if (radarActive) 12.dp.toPx() else 0f)
                            if (fillWidth > 0f) {
                                drawRoundRect(
                                    color = fillColor,
                                    topLeft = Offset.Zero,
                                    size = Size(fillWidth, size.height),
                                    cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                                )
                            }
                        }
                        Text(
                            text = UiText.get(
                                context,
                                String.format(
                                    Locale.US,
                                    "Поле: %.1f µT · фон: %.1f µT · Δ: %.1f µT · пик Δ: %.1f µT",
                                    radarReading.currentMicroTesla,
                                    radarReading.baselineMicroTesla,
                                    radarReading.deltaMicroTesla,
                                    peakDeltaUt
                                ),
                                String.format(
                                    Locale.US,
                                    "Field: %.1f µT · baseline: %.1f µT · Δ: %.1f µT · peak Δ: %.1f µT",
                                    radarReading.currentMicroTesla,
                                    radarReading.baselineMicroTesla,
                                    radarReading.deltaMicroTesla,
                                    peakDeltaUt
                                )
                            ),
                            style = MaterialTheme.typography.labelMedium
                        )
                        RowSwitch(
                            label = UiText.get(context, "Тактильный отклик «горячо / холодно»", "Hot / cold haptic feedback"),
                            checked = hapticsEnabled,
                            onCheckedChange = { hapticsEnabled = it }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    radarActive = !radarActive
                                    if (radarActive) peakDeltaUt = 0.0
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                            ) {
                                Text(
                                    if (radarActive) UiText.get(context, "Стоп радар", "Stop radar")
                                    else UiText.get(context, "Запустить µT-радар", "Start µT radar")
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    baselineUt = currentUt
                                    peakDeltaUt = 0.0
                                },
                                enabled = radarActive,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                            ) {
                                Text(UiText.get(context, "Задать фон", "Zero baseline"))
                            }
                        }
                    }
                }
            }
        }
    }
}
