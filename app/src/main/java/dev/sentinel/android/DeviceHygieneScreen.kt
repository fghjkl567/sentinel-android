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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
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
    onRecordSecurityEvent: (String, String) -> Unit = { _, _ -> },
    onAutoLockRequested: () -> Unit = {},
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

            // Active Microphone Occupancy & Candidates Spoiler
            if (snapshot != null) {
                val micReport = remember(snapshot) {
                    MicOccupancyAnalyzer.evaluate(
                        activeRecordingCount = snapshot.activeRecordingCount,
                        sessions = snapshot.activeRecordingSessions,
                        candidates = snapshot.micPermissionApps
                    )
                }
                var micCandidatesExpanded by remember { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = if (micReport.isBusy) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (micReport.isBusy) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                UiText.get(context, "Кто занимает микрофон", "Active microphone occupant"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                text = if (micReport.isBusy) {
                                    UiText.get(context, "Занят: ${micReport.activeCount}", "Busy: ${micReport.activeCount}")
                                } else {
                                    UiText.get(context, "Свободен", "Idle")
                                },
                                tone = if (micReport.isBusy) StatusTone.ALERT else StatusTone.OK
                            )
                        }
                        Text(
                            micReport.headline(isRussian),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (micReport.isBusy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        for (sessionLine in micReport.sessionLines(isRussian)) {
                            Text("• $sessionLine", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(
                            onClick = { micCandidatesExpanded = !micCandidatesExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                        ) {
                            Text(
                                if (micCandidatesExpanded) {
                                    UiText.get(context, "Скрыть приложения с доступом к микрофону ▲", "Hide apps with microphone access ▲")
                                } else {
                                    UiText.get(
                                        context,
                                        "Приложения с правом микрофона (${micReport.candidates.size}) ▼",
                                        "Apps with microphone permission (${micReport.candidates.size}) ▼"
                                    )
                                }
                            )
                        }
                        if (micCandidatesExpanded) {
                            if (micReport.candidates.isEmpty()) {
                                Text(
                                    UiText.get(
                                        context,
                                        "Среди видимых приложений сторонних программ с выданным доступом к микрофону не найдено.",
                                        "No visible third-party apps with granted microphone permission found."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                for (cand in micReport.candidates.take(12)) {
                                    val tags = buildList {
                                        if (cand.hasInternet) add(if (isRussian) "+Интернет" else "+Internet")
                                        if (cand.isSystemApp) add(if (isRussian) "Системное" else "System")
                                        if (cand.isTrusted) add(if (isRussian) "Доверенное" else "Trusted")
                                    }.joinToString(" · ")
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(cand.label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
                                            if (tags.isNotEmpty()) {
                                                Text(tags, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { AppPermissionAuditInspector.openAppPermissions(context, cand.packageName) },
                                            modifier = Modifier.heightIn(min = 36.dp)
                                        ) {
                                            Text(UiText.get(context, "Права", "Perms"))
                                        }
                                    }
                                }
                            }
                            Text(
                                micReport.androidLimit(isRussian),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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

            // 2.1 USB / Juice-Jacking & Anti-Forensic Detector
            val physicalStore = remember(context) { PhysicalSecurityConfigStore(context) }
            var usbConfig by remember(physicalStore) { mutableStateOf(physicalStore.loadUsb()) }
            var usbSnapshot by remember(context) { mutableStateOf(UsbSecurityInspector.inspect(context)) }
            val usbAssessment = remember(usbSnapshot) { UsbSecurityAnalyzer.assess(usbSnapshot) }
            var lastLoggedUsbKey by remember { mutableStateOf("") }

            LaunchedEffect(usbConfig.monitorEnabled, usbAssessment.level, usbAssessment.suspiciousFunctions) {
                if (usbConfig.monitorEnabled && usbConfig.alertOnDataChannel && usbAssessment.level != UsbRiskLevel.SAFE) {
                    val key = "${usbAssessment.level}:${usbAssessment.suspiciousFunctions.joinToString(",")}"
                    if (key != lastLoggedUsbKey) {
                        lastLoggedUsbKey = key
                        onRecordSecurityEvent(
                            "USB",
                            if (isRussian) "${usbAssessment.titleRu}: ${usbAssessment.detailRu}" else "${usbAssessment.titleEn}: ${usbAssessment.detailEn}"
                        )
                        if (usbConfig.autoLockOnDataChannel) {
                            onAutoLockRequested()
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(
                    1.dp,
                    if (usbAssessment.level == UsbRiskLevel.ALERT) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            UiText.get(context, "USB / Juice-Jacking защита", "USB / Juice-Jacking guard"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        StatusPill(
                            text = when (usbAssessment.level) {
                                UsbRiskLevel.SAFE -> UiText.get(context, "Безопасно", "Safe")
                                UsbRiskLevel.WARN -> UiText.get(context, "Данные USB", "USB data")
                                UsbRiskLevel.ALERT -> UiText.get(context, "Опасно!", "Alert!")
                            },
                            tone = when (usbAssessment.level) {
                                UsbRiskLevel.SAFE -> StatusTone.OK
                                UsbRiskLevel.WARN -> StatusTone.WARN
                                UsbRiskLevel.ALERT -> StatusTone.ALERT
                            }
                        )
                    }
                    Text(
                        if (isRussian) usbAssessment.titleRu else usbAssessment.titleEn,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                    )
                    Text(
                        if (isRussian) usbAssessment.detailRu else usbAssessment.detailEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    RowSwitch(
                        label = UiText.get(context, "Предупреждать и писать в журнал при USB data-канале", "Alert & log when USB data channel is active"),
                        checked = usbConfig.alertOnDataChannel,
                        onCheckedChange = {
                            usbConfig = usbConfig.copy(alertOnDataChannel = it)
                            physicalStore.saveUsb(usbConfig)
                        }
                    )
                    RowSwitch(
                        label = UiText.get(context, "Автоблокировка Sentinel при опасном USB (MTP/ADB/HID)", "Auto-lock Sentinel on risky USB data channel"),
                        checked = usbConfig.autoLockOnDataChannel,
                        onCheckedChange = {
                            usbConfig = usbConfig.copy(autoLockOnDataChannel = it)
                            physicalStore.saveUsb(usbConfig)
                        }
                    )
                    OutlinedButton(
                        onClick = { usbSnapshot = UsbSecurityInspector.inspect(context) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(UiText.get(context, "Проверить состояние USB сейчас", "Inspect USB port now"))
                    }
                }
            }

            // 2.2 Anti-Tamper ("Left phone on table" / Evil Maid guard)
            var tamperConfig by remember(physicalStore) { mutableStateOf(physicalStore.loadAntiTamper()) }
            var tamperMode by remember { mutableStateOf("DISARMED") } // DISARMED, ARMING, ARMED, TRIGGERED
            var armCountdownSec by remember { mutableIntStateOf(0) }
            var tamperAlarmText by remember { mutableStateOf<String?>(null) }
            var tamperAlarmTimeMs by remember { mutableLongStateOf(0L) }
            val accelAvailable = remember(context) {
                AntiTamperSensorController(context, { tamperConfig }) {}.isAvailable
            }

            LaunchedEffect(tamperMode) {
                if (tamperMode == "ARMING") {
                    for (sec in tamperConfig.safeArmDelaySec downTo 1) {
                        armCountdownSec = sec
                        delay(1_000L)
                        if (tamperMode != "ARMING") return@LaunchedEffect
                    }
                    armCountdownSec = 0
                    tamperMode = "ARMED"
                }
            }

            DisposableEffect(tamperMode, context) {
                if (tamperMode != "ARMED") {
                    onDispose { }
                } else {
                    val controller = AntiTamperSensorController(
                        context = context,
                        configProvider = { tamperConfig },
                        onSample = { res ->
                            val reason = res.triggeredReason
                            if (reason != null && tamperMode == "ARMED") {
                                val now = System.currentTimeMillis()
                                val reasonMsg = AntiTamperEvaluator.reasonText(reason, isRussian)
                                val detail = String.format(
                                    Locale.US,
                                    "%s (Δ%.2fg · %.2f rad/s)",
                                    reasonMsg,
                                    res.deltaG,
                                    res.rotationRadSec
                                )
                                tamperAlarmTimeMs = now
                                tamperAlarmText = detail
                                tamperMode = "TRIGGERED"
                                onRecordSecurityEvent("TAMPER", detail)
                                if (tamperConfig.autoLockOnTamper) {
                                    onAutoLockRequested()
                                }
                            }
                        }
                    )
                    controller.startArmed()
                    onDispose { controller.stop() }
                }
            }

            if (accelAvailable) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        1.dp,
                        if (tamperMode == "TRIGGERED") MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                UiText.get(context, "Режим «Оставил на столе» (Anti-Tamper)", "Table Guard (Anti-Tamper)"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(
                                text = when (tamperMode) {
                                    "ARMING" -> UiText.get(context, "Постановка: ${armCountdownSec}с", "Arming: ${armCountdownSec}s")
                                    "ARMED" -> UiText.get(context, "На охране", "Armed")
                                    "TRIGGERED" -> UiText.get(context, "СДВИГ!", "TAMPERED!")
                                    else -> UiText.get(context, "Выкл", "Disarmed")
                                },
                                tone = when (tamperMode) {
                                    "ARMED" -> StatusTone.OK
                                    "ARMING" -> StatusTone.WARN
                                    "TRIGGERED" -> StatusTone.ALERT
                                    else -> StatusTone.NEUTRAL
                                }
                            )
                        }
                        Text(
                            UiText.get(
                                context,
                                "Фиксирует сдвиг, поднятие, наклон или отключение зарядки, пока смартфон лежит без присмотра, и пишет точное время в зашифрованный журнал.",
                                "Detects movement, pick-up, tilt or charger unplug while phone is unattended and records exact time to the encrypted journal."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (tamperMode == "TRIGGERED" && tamperAlarmText != null) {
                            val ts = remember(tamperAlarmTimeMs) {
                                SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(tamperAlarmTimeMs))
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "[$ts] $tamperAlarmText",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        Text(
                            UiText.get(
                                context,
                                "Задержка постановки на охрану: ${tamperConfig.safeArmDelaySec} с",
                                "Arming countdown delay: ${tamperConfig.safeArmDelaySec} s"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = tamperConfig.safeArmDelaySec.toFloat(),
                            onValueChange = { v ->
                                tamperConfig = tamperConfig.copy(armDelaySec = v.roundToInt())
                                physicalStore.saveAntiTamper(tamperConfig)
                            },
                            valueRange = AntiTamperConfig.MIN_ARM_DELAY_SEC.toFloat()..AntiTamperConfig.MAX_ARM_DELAY_SEC.toFloat(),
                            enabled = tamperMode == "DISARMED" || tamperMode == "TRIGGERED"
                        )
                        Text(
                            UiText.get(
                                context,
                                String.format(Locale.US, "Порог сдвига: %.2f g (ниже = чувствительнее)", tamperConfig.safeMotionThresholdG),
                                String.format(Locale.US, "Motion threshold: %.2f g (lower = more sensitive)", tamperConfig.safeMotionThresholdG)
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Slider(
                            value = tamperConfig.safeMotionThresholdG.toFloat(),
                            onValueChange = { v ->
                                tamperConfig = tamperConfig.copy(motionThresholdG = v.toDouble())
                                physicalStore.saveAntiTamper(tamperConfig)
                            },
                            valueRange = 0.10f..0.80f,
                            enabled = tamperMode == "DISARMED" || tamperMode == "TRIGGERED"
                        )
                        RowSwitch(
                            label = UiText.get(context, "Срабатывать при отключении зарядки", "Trigger on charger unplug"),
                            checked = tamperConfig.alertOnPowerUnplug,
                            onCheckedChange = {
                                tamperConfig = tamperConfig.copy(alertOnPowerUnplug = it)
                                physicalStore.saveAntiTamper(tamperConfig)
                            }
                        )
                        RowSwitch(
                            label = UiText.get(context, "Автоблокировка Sentinel при срабатывании", "Auto-lock Sentinel on tamper"),
                            checked = tamperConfig.autoLockOnTamper,
                            onCheckedChange = {
                                tamperConfig = tamperConfig.copy(autoLockOnTamper = it)
                                physicalStore.saveAntiTamper(tamperConfig)
                            }
                        )
                        Button(
                            onClick = {
                                if (tamperMode == "DISARMED" || tamperMode == "TRIGGERED") {
                                    tamperAlarmText = null
                                    tamperMode = "ARMING"
                                } else {
                                    tamperMode = "DISARMED"
                                    armCountdownSec = 0
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(
                                when (tamperMode) {
                                    "ARMING" -> UiText.get(context, "Отменить постановку (${armCountdownSec} с)", "Cancel arming (${armCountdownSec}s)")
                                    "ARMED" -> UiText.get(context, "Снять с охраны", "Disarm table guard")
                                    "TRIGGERED" -> UiText.get(context, "Сбросить тревогу и снова поставить", "Clear alert & re-arm")
                                    else -> UiText.get(context, "Поставить на охрану (${tamperConfig.safeArmDelaySec} с)", "Arm table guard (${tamperConfig.safeArmDelaySec}s)")
                                }
                            )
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
