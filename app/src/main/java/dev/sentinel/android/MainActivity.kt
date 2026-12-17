package dev.sentinel.android

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import android.view.WindowManager
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { SentinelApp() }
    }
}

@Composable
private fun SentinelApp() {
    val context = LocalContext.current
    val lockStore = remember(context) { AppLockStore(context) }
    val eventLogger = remember(context) { EventLogger(context) }
    val scope = rememberCoroutineScope()
    var autoLockEnabled by remember { mutableStateOf(lockStore.autoLockEnabled) }
    var autoLockTimeoutMs by remember { mutableStateOf(lockStore.autoLockTimeoutMs) }
    var stopMicOnBackground by remember { mutableStateOf(lockStore.stopMicOnBackground) }
    var unlocked by remember { mutableStateOf(!lockStore.isEnabled || !lockStore.shouldLockOnLaunch) }
    var setupMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var cellGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    var cellStatus by remember { mutableStateOf(UiText.get(context, "Сведения о сотовой сети ещё не запрошены")) }
    var cellObservations by remember { mutableStateOf(emptyList<CellularDiagnostics.CellObservation>()) }
    var cellFindings by remember { mutableStateOf(emptyList<CellularRiskAnalyzer.Finding>()) }
    var openCellIdKey by remember { mutableStateOf("") }
    var openCellIdStatus by remember { mutableStateOf(UiText.get(context, "Внешняя проверка выключена до явного запроса.")) }
    var openCellIdResult by remember { mutableStateOf<OpenCellIdLookup.Result?>(null) }
    var openCellIdBusy by remember { mutableStateOf(false) }
    var micGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var captureJob by remember { mutableStateOf<Job?>(null) }
    var audioStatus by remember { mutableStateOf(UiText.get(context, "Измерение не запущено")) }
    var audioDb by remember { mutableStateOf<Double?>(null) }
    var audioSampleRate by remember { mutableStateOf<Int?>(null) }
    var audioSelectedSource by remember { mutableStateOf<DiagnosticAudioSource?>(null) }
    var spectrum by remember { mutableStateOf(emptyList<Double>()) }
    var thresholdDbfs by remember { mutableStateOf(-30f) }
    var audioSummary by remember { mutableStateOf(AudioLevelSummary()) }
    var waterfallHistory by remember { mutableStateOf(emptyList<List<Double>>()) }
    val appearancePrefs = remember(context) { context.getSharedPreferences("sentinel_appearance", Context.MODE_PRIVATE) }
    var themeMode by remember(appearancePrefs) { mutableStateOf(appearancePrefs.getString("theme_mode", "system") ?: "system") }
    var detailedView by remember(appearancePrefs) { mutableStateOf(appearancePrefs.getBoolean("detailed_view", false)) }
    var deviceProfile by remember { mutableStateOf(DeviceCapabilityProfile.inspect(context)) }
    var journalEvents by remember { mutableStateOf(emptyList<EventLogger.Event>()) }
    var journalStatus by remember { mutableStateOf(UiText.get(context, "Зашифрованный локальный журнал")) }

    fun clearAudioSummary() {
        audioDb = null
        audioSampleRate = null
        audioSelectedSource = null
        spectrum = emptyList()
        waterfallHistory = emptyList()
        audioSummary = AudioLevelSummary()
    }

    fun stopCapture(status: String) {
        audioStatus = status
        captureJob?.cancel()
        // The job retains ownership until AudioRecord has been released.
    }

    fun lockInterface() {
        stopCapture(UiText.get(context, "Измерение остановлено при блокировке", "Measurement stopped on lock"))
        clearAudioSummary()
        pin = ""
        confirmation = ""
        openCellIdKey = ""
        unlocked = false
    }

    fun recordEvent(category: String, message: String) {
        if (!unlocked) return
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    eventLogger.append(category, message)
                    eventLogger.snapshot()
                }
            }
            if (!unlocked) return@launch
            result.onSuccess {
                journalEvents = it
                journalStatus = UiText.get(context, "Запись сохранена в зашифрованном журнале")
            }.onFailure {
                journalStatus = UiText.get(context, "Не удалось сохранить событие в журнал.", "Could not save the event to the journal.")
            }
        }
    }

    LaunchedEffect(eventLogger, unlocked) {
        if (!unlocked) {
            journalEvents = emptyList()
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) { runCatching { eventLogger.snapshot() } }
        if (!unlocked) return@LaunchedEffect
        result.onSuccess { journalEvents = it }
            .onFailure { journalStatus = UiText.get(context, "Зашифрованный журнал сейчас недоступен.", "The encrypted journal is currently unavailable.") }
    }

    val processLifecycle = remember { ProcessLifecycleOwner.get().lifecycle }
    DisposableEffect(processLifecycle, lockStore.isEnabled, autoLockEnabled, autoLockTimeoutMs, stopMicOnBackground) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (lockStore.isEnabled) lockStore.markBackgrounded()
                    if (lockStore.stopMicOnBackground) {
                        if (captureJob != null) {
                            stopCapture(UiText.get(context, "Измерение остановлено при сворачивании"))
                        }
                    }
                    pin = ""
                    confirmation = ""
                    if (lockStore.isEnabled && lockStore.autoLockEnabled && lockStore.autoLockTimeoutMs == 0L) {
                        lockInterface()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (lockStore.isEnabled && lockStore.autoLockEnabled) {
                        val backgroundedAt = lockStore.backgroundedAtMs
                        val expired = backgroundedAt <= 0L ||
                            System.currentTimeMillis() - backgroundedAt >= lockStore.autoLockTimeoutMs
                        if (expired) lockInterface()
                    }
                    lockStore.clearBackgroundTimestamp()
                }
                else -> Unit
            }
        }
        processLifecycle.addObserver(observer)
        onDispose { processLifecycle.removeObserver(observer) }
    }
    val cellPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        cellGranted = granted
        if (granted) {
            scope.launch {
                val previous = cellObservations
                val result = CellularDiagnostics.read(context)
                cellStatus = result.status
                cellObservations = result.cells
                cellFindings = CellularRiskAnalyzer.evaluate(
                    current = result.cells.map { CellularRiskAnalyzer.CellSample(it.technology, it.registered, it.identity, it.signalDbm) },
                    previous = previous.map { CellularRiskAnalyzer.CellSample(it.technology, it.registered, it.identity, it.signalDbm) },
                    isRussian = UiText.isRussian(context)
                )
            }
        } else {
            val approximateGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            cellStatus = if (approximateGranted) {
                UiText.get(context, "Предоставлена только приблизительная геолокация. Для чтения доступных сведений о сотах требуется точная геолокация.")
            } else {
                UiText.get(context, "Разрешение не предоставлено. Сведения о сотах недоступны.")
            }
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (!granted) audioStatus = UiText.get(context, "Доступ к микрофону не предоставлен")
    }

    val darkTheme = when (themeMode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            if (!unlocked) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("SENTINEL", style = MaterialTheme.typography.headlineMedium)
                    Text(UiText.get(context, "Разблокировка"), style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH) },
                        label = { Text(UiText.get(context, "PIN-код")) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        enabled = !busy, modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        val submittedPin = pin.toCharArray()
                        pin = ""; busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.Default) { lockStore.verify(submittedPin) }
                            when (result) {
                                AppLockStore.VerifyResult.Success -> { unlocked = true; message = "" }
                                is AppLockStore.VerifyResult.RateLimited -> message = UiText.get(context, "Слишком много попыток. Подождите ${(result.retryAfterMs + 999) / 1000} сек.", "Too many attempts. Wait ${(result.retryAfterMs + 999) / 1000} sec.")
                                AppLockStore.VerifyResult.Invalid -> message = UiText.get(context, "Неверный PIN-код.")
                                else -> message = UiText.get(context, "Не удалось проверить PIN-код.")
                            }
                            busy = false
                        }
                    }, enabled = !busy && pin.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) UiText.get(context, "Проверка…") else UiText.get(context, "Разблокировать"))
                    }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            } else if (setupMode) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(UiText.get(context, "Настройка защиты"), style = MaterialTheme.typography.headlineSmall)
                    Text(UiText.get(context, "Создайте PIN из 6–12 цифр. Он ограничивает доступ к интерфейсу Sentinel и не заменяет блокировку Android. В текущей версии PIN ещё не связан с ключом шифрования журнала.", "Create a 6–12 digit PIN. It restricts access to the Sentinel interface and does not replace Android device lock. In this version, the PIN is not yet bound to the journal encryption key."))
                    OutlinedTextField(value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH) },
                        label = { Text(UiText.get(context, "Новый PIN")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), enabled = !busy,
                        modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = confirmation, onValueChange = { confirmation = it.filter(Char::isDigit).take(AppLockStore.MAX_PIN_LENGTH) },
                        label = { Text(UiText.get(context, "Повторите PIN")) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), enabled = !busy,
                        modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        if (pin.length < AppLockStore.MIN_PIN_LENGTH || pin != confirmation) {
                            message = UiText.get(context, "Нужно минимум 6 цифр; оба PIN должны совпадать.")
                        } else {
                            val submittedPin = pin.toCharArray()
                            pin = ""; confirmation = ""; busy = true
                            scope.launch {
                                val configured = withContext(Dispatchers.Default) { lockStore.configure(submittedPin) }
                                message = if (configured) "" else UiText.get(context, "Не удалось включить PIN-защиту.")
                                busy = false
                                if (configured) setupMode = false
                            }
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) UiText.get(context, "Настройка…") else UiText.get(context, "Включить PIN-защиту")) }
                    Button(onClick = { setupMode = false; pin = ""; confirmation = ""; message = "" }, enabled = !busy) { Text(UiText.get(context, "Отмена")) }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                }
            } else {
                // Older Android versions may focus the first EditText and scroll to it on launch.
                val headingFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { headingFocus.requestFocus() }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("SENTINEL", modifier = Modifier.focusRequester(headingFocus).focusable(), style = MaterialTheme.typography.headlineMedium)
                    Text(UiText.get(context, "Локальная диагностика приватности"), style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                detailedView = !detailedView
                                appearancePrefs.edit().putBoolean("detailed_view", detailedView).apply()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (detailedView) UiText.get(context, "Подробный вид", "Detailed") else UiText.get(context, "Основной вид", "Overview"))
                        }
                        Button(
                            onClick = {
                                themeMode = when (themeMode) { "system" -> "light"; "light" -> "dark"; else -> "system" }
                                appearancePrefs.edit().putString("theme_mode", themeMode).apply()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(when (themeMode) {
                                "light" -> UiText.get(context, "Тема: Светлая", "Theme: Light")
                                "dark" -> UiText.get(context, "Тема: Тёмная", "Theme: Dark")
                                else -> UiText.get(context, "Тема: Системная", "Theme: System")
                            })
                        }
                    }
                    if (lockStore.isEnabled) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(UiText.get(context, "Защита приложения"), style = MaterialTheme.typography.titleMedium)
                                RowSwitch(
                                    label = UiText.get(context, "Автоблокировка PIN"),
                                    checked = autoLockEnabled,
                                    onCheckedChange = { enabled ->
                                        autoLockEnabled = enabled
                                        lockStore.setAutoLockEnabled(enabled)
                                        if (!enabled) lockStore.clearBackgroundTimestamp()
                                    }
                                )
                                Text(UiText.get(context, "Блокировать после ухода из приложения"), style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        val options = AppLockStore.AUTO_LOCK_TIMEOUTS_MS
                                        val current = options.indexOf(autoLockTimeoutMs).coerceAtLeast(0)
                                        autoLockTimeoutMs = options[(current + 1) % options.size]
                                        lockStore.setAutoLockTimeoutMs(autoLockTimeoutMs)
                                    },
                                    enabled = autoLockEnabled,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(UiText.get(context, "Интервал: ", "Interval: ") + when (autoLockTimeoutMs) {
                                        0L -> UiText.get(context, "сразу")
                                        60_000L -> UiText.get(context, "1 минута")
                                        300_000L -> UiText.get(context, "5 минут")
                                        900_000L -> UiText.get(context, "15 минут")
                                        1_800_000L -> UiText.get(context, "30 минут")
                                        else -> UiText.get(context, "1 час")
                                    } + UiText.get(context, " · изменить"))
                                }
                                RowSwitch(
                                    label = UiText.get(context, "Останавливать микрофон при сворачивании"),
                                    checked = stopMicOnBackground,
                                    onCheckedChange = { enabled ->
                                        stopMicOnBackground = enabled
                                        lockStore.setStopMicOnBackground(enabled)
                                    }
                                )
                                Text(
                                    UiText.get(context, "Если автоблокировка выключена, PIN всё ещё можно запросить вручную. При включённой защите новый запуск приложения блокируется, если период ожидания истёк."),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(onClick = {
                                    lockInterface()
                                    lockStore.clearBackgroundTimestamp()
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text(UiText.get(context, "Заблокировать сейчас"))
                                }
                            }
                        }
                    } else {
                        Button(onClick = {
                            if (captureJob != null) stopCapture(UiText.get(context, "Измерение остановлено"))
                            setupMode = true
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(UiText.get(context, "Настроить PIN-защиту"))
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(UiText.get(context, "Профиль возможностей устройства", "Device capability profile"), style = MaterialTheme.typography.titleMedium)
                            Text(UiText.get(context, "Android ${deviceProfile.androidVersion} · API ${deviceProfile.apiLevel}", "Android ${deviceProfile.androidVersion} · API ${deviceProfile.apiLevel}"))
                            Text(UiText.get(context, "Устройство: ${deviceProfile.deviceName}", "Device: ${deviceProfile.deviceName}"), style = MaterialTheme.typography.bodySmall)
                            if (detailedView) {
                                Text(UiText.get(context, "Телефония: ${if (deviceProfile.hasTelephony) "доступна" else "не обнаружена"} · микрофон: ${if (deviceProfile.hasMicrophone) "есть" else "не обнаружен"}", "Telephony: ${if (deviceProfile.hasTelephony) "available" else "not detected"} · microphone: ${if (deviceProfile.hasMicrophone) "present" else "not detected"}"), style = MaterialTheme.typography.bodySmall)
                                Text(UiText.get(context, "Разрешения: микрофон ${if (deviceProfile.microphonePermission) "выдано" else "не выдано"} · точная геолокация ${if (deviceProfile.fineLocationPermission) "выдана" else "не выдана"}", "Permissions: microphone ${if (deviceProfile.microphonePermission) "granted" else "not granted"} · precise location ${if (deviceProfile.fineLocationPermission) "granted" else "not granted"}"), style = MaterialTheme.typography.bodySmall)
                                Text(UiText.get(context, "AudioRecord, кандидаты: ${deviceProfile.supportedSampleRates.joinToString { "${it / 1000.0} кГц" }.ifBlank { "нет данных" }}", "AudioRecord candidates: ${deviceProfile.supportedSampleRates.joinToString { "${it / 1000.0} kHz" }.ifBlank { "no data" }}"), style = MaterialTheme.typography.bodySmall)
                                Text(UiText.get(context, "Android Keystore: ${if (deviceProfile.androidKeystoreAvailable) "доступен" else "недоступен"}", "Android Keystore: ${if (deviceProfile.androidKeystoreAvailable) "available" else "unavailable"}"), style = MaterialTheme.typography.bodySmall)
                                val hardware = deviceProfile.audioHardware
                                fun supportLabel(value: HardwareSupport): String = when (value) {
                                    HardwareSupport.REPORTED_SUPPORTED -> UiText.get(context, "поддержка заявлена", "reported supported")
                                    HardwareSupport.REPORTED_UNSUPPORTED -> UiText.get(context, "поддержка не заявлена", "reported unsupported")
                                    HardwareSupport.UNKNOWN -> UiText.get(context, "неизвестно", "unknown")
                                }
                                Text(UiText.get(context, "Микрофон 18–21 кГц: ", "Microphone 18–21 kHz: ") + supportLabel(hardware.microphoneNearUltrasound), style = MaterialTheme.typography.bodySmall)
                                Text(UiText.get(context, "Динамик 18–21 кГц: ", "Speaker 18–21 kHz: ") + supportLabel(hardware.speakerNearUltrasound), style = MaterialTheme.typography.bodySmall)
                                Text(UiText.get(context, "Источник UNPROCESSED: ", "UNPROCESSED source: ") + supportLabel(hardware.unprocessedCapture), style = MaterialTheme.typography.bodySmall)
                                val outputRate = hardware.preferredOutputSampleRate?.toString() ?: "—"
                                val outputFrames = hardware.preferredFramesPerBuffer?.toString() ?: "—"
                                Text(UiText.get(context, "Предпочтительный выход: $outputRate Гц · $outputFrames кадров/буфер", "Preferred output: $outputRate Hz · $outputFrames frames/buffer"), style = MaterialTheme.typography.bodySmall)
                                Text(UiText.get(context, "Свойства заявлены системой для стандартного аудиотракта. Это не измерение частотного отклика, громкости или эффективности защиты.", "System-reported properties describe the default audio path, not measured frequency response, loudness or protection efficacy."), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(UiText.get(context, "Проверка локальная. Частоты-кандидаты определены по минимальному размеру буфера; реальная частота подтверждается при измерении."), style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { deviceProfile = DeviceCapabilityProfile.inspect(context) }, modifier = Modifier.fillMaxWidth()) { Text(UiText.get(context, "Обновить профиль устройства")) }
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(UiText.get(context, "Акустическая диагностика", "Acoustic diagnostics"), style = MaterialTheme.typography.titleMedium)
                            Text(audioStatus)
                            Text(audioDb?.let { UiText.get(context, "Уровень сигнала: %.1f dBFS", "Signal level: %.1f dBFS").format(if (UiText.isRussian(context)) java.util.Locale("ru", "RU") else java.util.Locale.US, it) } ?: UiText.get(context, "Аудиоданные не записываются и не сохраняются."))
                            val measuredRate = audioSampleRate
                            Text(
                                if (measuredRate == null) UiText.get(context, "Частота дискретизации: ещё не измерена", "Sample rate: not measured yet")
                                else UiText.get(context, "Частота дискретизации: ${"%.1f".format(java.util.Locale("ru", "RU"), measuredRate / 1_000.0)} кГц", "Sample rate: ${"%.1f".format(java.util.Locale.US, measuredRate / 1_000.0)} kHz"),
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (detailedView) {
                                audioSelectedSource?.let { source ->
                                    Text(UiText.get(context, "Выбранный источник записи: ${source.name}", "Selected recording source: ${source.name}"), style = MaterialTheme.typography.bodySmall)
                                    Text(UiText.get(context, "Источник не гарантирует отсутствия аппаратной обработки.", "The source does not guarantee absence of hardware processing."), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(UiText.get(context, "Порог уровня: ${thresholdDbfs.toInt()} dBFS", "Level threshold: ${thresholdDbfs.toInt()} dBFS"))
                            Slider(
                                value = thresholdDbfs,
                                onValueChange = { value ->
                                    val next = ((value / 5f).roundToInt() * 5).toFloat().coerceIn(-60f, -10f)
                                    if (captureJob == null && next != thresholdDbfs) {
                                        thresholdDbfs = next
                                        clearAudioSummary()
                                        audioStatus = UiText.get(context, "Измерение не запущено")
                                    }
                                },
                                valueRange = -60f..-10f, steps = 9,
                                enabled = captureJob == null, modifier = Modifier.fillMaxWidth()
                            )
                            val peak = audioSummary.peakDbfs?.let { "%.1f".format(java.util.Locale.US, it) } ?: "—"
                            Text(UiText.get(context, "Пиковый RMS: $peak dBFS · пересечений порога: ${audioSummary.crossings}", "Peak RMS: $peak dBFS · threshold crossings: ${audioSummary.crossings}"), style = MaterialTheme.typography.bodySmall)
                            Text(UiText.get(context, "Порог применяется к уровню RMS, не определяет источник звука. Изменяется до запуска измерения.", "Threshold applies to RMS level, not sound-source identification. Adjust before starting."), style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (measuredRate == null) UiText.get(context, "Спектр частот", "Frequency spectrum")
                                else UiText.get(context, "Спектр частот (80 Гц – ${SpectrumAnalyzer.maxFrequency(measuredRate) / 1_000} кГц)", "Frequency spectrum (80 Hz – ${SpectrumAnalyzer.maxFrequency(measuredRate) / 1_000} kHz)"),
                                style = MaterialTheme.typography.labelLarge
                            )
                            SpectrumBars(spectrum)
                            Text(UiText.get(context, "История спектра · последние измерения", "Spectrum history · recent samples"), style = MaterialTheme.typography.labelLarge)
                            SpectrumWaterfall(waterfallHistory)
                            if (detailedView) {
                                Text(UiText.get(context, "Верхняя граница зависит от микрофона и аудиотракта; 48 кГц не гарантируют чувствительность к ультразвуку."), style = MaterialTheme.typography.bodySmall)
                                (measuredRate?.let { SpectrumAnalyzer.bandLabels(it) } ?: emptyList()).zip(spectrum).forEach { (band, level) ->
                                    Text(UiText.get(context, "$band Гц: ${"%.0f".format(level)} dBFS", "$band Hz: ${"%.0f".format(level)} dBFS"), style = MaterialTheme.typography.bodySmall)
                                }
                            } else {
                                Text(UiText.get(context, "Основной обзор · технические данные доступны в подробном режиме.", "Overview · technical data is available in detailed mode."), style = MaterialTheme.typography.bodySmall)
                            }
                            Button(onClick = {
                                if (captureJob != null) {
                                    stopCapture(UiText.get(context, "Измерение остановлено"))
                                    recordEvent("AUDIO", UiText.get(context, "Измерение остановлено пользователем"))
                                } else if (!micGranted) {
                                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    clearAudioSummary()
                                    audioStatus = UiText.get(context, "Запуск измерения…", "Starting measurement…")
                                    val threshold = thresholdDbfs.toDouble()
                                    recordEvent("AUDIO", UiText.get(context, "Пользователь запустил измерение"))
                                    val job = scope.launch(start = CoroutineStart.LAZY) {
                                        try {
                                            AudioDiagnostics.capture(context) { sample ->
                                                if (unlocked && !setupMode) {
                                                    audioStatus = UiText.get(context, "Микрофон активен — измерение в реальном времени")
                                                    audioDb = sample.dbfs
                                                    audioSampleRate = sample.sampleRate
                                                    audioSelectedSource = sample.selectedSource
                                                    spectrum = sample.spectrumDbfs
                                                    waterfallHistory = (waterfallHistory + listOf(sample.spectrumDbfs)).takeLast(48)
                                                    audioSummary = audioSummary.observe(sample.dbfs, threshold)
                                                }
                                            }
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            if (unlocked && captureJob?.isCancelled != true) {
                                                audioStatus = UiText.get(context, "Не удалось выполнить аудиоизмерение.", "The audio measurement could not be completed.")
                                            }
                                        }
                                    }
                                    captureJob = job
                                    job.invokeOnCompletion {
                                        // Also runs when cancellation happens before the coroutine body starts.
                                        scope.launch(Dispatchers.Main.immediate) {
                                            if (captureJob === job) {
                                                captureJob = null
                                                if (audioStatus == UiText.get(context, "Микрофон активен — измерение в реальном времени") ||
                                                    audioStatus == UiText.get(context, "Запуск измерения…", "Starting measurement…")) {
                                                    audioStatus = UiText.get(context, "Измерение завершено")
                                                }
                                            }
                                        }
                                    }
                                    job.start()
                                }
                            }, enabled = captureJob?.isCancelled != true, modifier = Modifier.fillMaxWidth()) {
                                Text(if (captureJob != null) UiText.get(context, "Остановить измерение") else if (!micGranted) UiText.get(context, "Разрешить микрофон") else UiText.get(context, "Начать измерение"))
                            }
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(UiText.get(context, "Безопасность сотовой сети", "Cellular security"), style = MaterialTheme.typography.titleMedium)
                            Text(cellStatus, style = MaterialTheme.typography.bodySmall)
                            Text(UiText.get(context, "Снимок доступных serving/neighbor cell metadata. Никакого сканирования диапазонов и сетевой передачи данных."), style = MaterialTheme.typography.bodySmall)
                            Text(UiText.get(context, "Согласованный алгоритм шифрования", "Negotiated air-interface cipher"), style = MaterialTheme.typography.titleSmall)
                            val cipherAssessment = remember(cellObservations) { CellularCipherAssessment.unknown() }
                            val cipherStatus = when (cipherAssessment.status) {
                                CellularCipherAssessment.Status.UNKNOWN -> UiText.get(context, "Неизвестно — Android не предоставляет эти данные", "Unknown — Android does not expose this data")
                                CellularCipherAssessment.Status.UNENCRYPTED -> UiText.get(context, "Радиоканал GSM не зашифрован (A5/0)", "GSM radio link is not ciphered (A5/0)")
                                CellularCipherAssessment.Status.WEAK_LEGACY -> UiText.get(context, "Слабый устаревший алгоритм", "Weak legacy cipher")
                                CellularCipherAssessment.Status.LEGACY_CIPHER -> UiText.get(context, "Алгоритм GSM активен", "GSM cipher reported active")
                                CellularCipherAssessment.Status.UNRECOGNIZED -> UiText.get(context, "Неизвестный или несогласованный алгоритм", "Unrecognized or inconsistent algorithm")
                            }
                            Text(cipherStatus, style = MaterialTheme.typography.bodyMedium)
                            Text(cipherAssessment.algorithm ?: "", style = MaterialTheme.typography.labelMedium)
                            Text(
                                UiText.get(context,
                                    "Проверка появится только при наличии подтверждённого источника модема. Регистрация в 2G, уровень сигнала и Cell ID не позволяют определить A5.",
                                    "A cipher result is shown only when a trusted modem source provides it. 2G registration, signal strength and Cell ID cannot identify A5."),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                UiText.get(context,
                                    "Справка GSM: A5/0 — без шифрования; A5/1 и A5/2 — устаревшие и слабые; A5/3 (KASUMI) и A5/4 — варианты с шифрованием. Это справка, а не результат измерения.",
                                    "GSM reference: A5/0 — no ciphering; A5/1 and A5/2 — obsolete and weak; A5/3 (KASUMI) and A5/4 — ciphering variants. This is reference information, not a live measurement."),
                                style = MaterialTheme.typography.bodySmall
                            )
                            cellFindings.forEach { finding ->
                                val severity = when (finding.severity) {
                                    CellularRiskAnalyzer.Severity.INFO -> UiText.get(context, "Информация", "Info")
                                    CellularRiskAnalyzer.Severity.LOW -> UiText.get(context, "Низкий", "Low")
                                    CellularRiskAnalyzer.Severity.MODERATE -> UiText.get(context, "Умеренный", "Moderate")
                                }
                                Text("$severity: ${finding.title}", style = MaterialTheme.typography.labelLarge)
                                Text(finding.explanation, style = MaterialTheme.typography.bodySmall)
                            }
                            cellObservations.forEachIndexed { index, cell ->
                                Text(UiText.get(context, "${if (cell.registered) "Обслуживающая" else "Обнаруженная"} #${index + 1} · ${cell.technology}", "${if (cell.registered) "Serving" else "Observed"} #${index + 1} · ${cell.technology}"), style = MaterialTheme.typography.labelLarge)
                                Text(UiText.get(context, "Сигнал: ${cell.signalDbm} dBm", "Signal: ${cell.signalDbm} dBm"), style = MaterialTheme.typography.bodySmall)
                                if (detailedView) {
                                    Text(cell.identity, style = MaterialTheme.typography.bodySmall)
                                    Text(UiText.get(context, "Время измерения: ${cell.timestampNanos} ns", "Observation timestamp: ${cell.timestampNanos} ns"), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Button(onClick = {
                                if (!cellGranted) {
                                    cellPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                                } else {
                                    scope.launch {
                                        cellStatus = UiText.get(context, "Чтение сведений о сотах…")
                                        recordEvent("CELL", UiText.get(context, "Запрошено обновление снимка сотовой сети"))
                                        val previous = cellObservations
                                        val result = CellularDiagnostics.read(context)
                                        cellStatus = result.status
                                        cellObservations = result.cells
                                        recordEvent("CELL", UiText.get(context, "Снимок обновлён; доступных наблюдений: ${result.cells.size}", "Cell snapshot updated; observations available: ${result.cells.size}"))
                                        cellFindings = CellularRiskAnalyzer.evaluate(
                                            current = result.cells.map { CellularRiskAnalyzer.CellSample(it.technology, it.registered, it.identity, it.signalDbm) },
                                            previous = previous.map { CellularRiskAnalyzer.CellSample(it.technology, it.registered, it.identity, it.signalDbm) },
                                            isRussian = UiText.isRussian(context)
                                        )
                                    }
                                }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (cellGranted) UiText.get(context, "Обновить сведения о сотах") else UiText.get(context, "Разрешить доступ к параметрам соты"))
                            }
                            Text(UiText.get(context, "Android относит доступ к идентификаторам сот к разрешению точного местоположения. Sentinel не запрашивает GPS, не запускает сканирование и не отправляет эти данные наружу."), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(UiText.get(context, "OpenCellID · внешняя сверка"), style = MaterialTheme.typography.titleMedium)
                            Text(openCellIdStatus, style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(
                                value = openCellIdKey,
                                onValueChange = { openCellIdKey = it.take(256) },
                                label = { Text(UiText.get(context, "API-ключ OpenCellID")) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                enabled = !openCellIdBusy,
                                modifier = Modifier.fillMaxWidth()
                            )
                            openCellIdResult?.let { result ->
                                if (result.latitude != null && result.longitude != null) {
                                    Text(UiText.get(context, "Координаты из базы: ${result.latitude}, ${result.longitude}", "Database coordinates: ${result.latitude}, ${result.longitude}"))
                                    Text(UiText.get(context, "Оценочный радиус: ${result.rangeMeters ?: "не указан"} м · наблюдений: ${result.samples ?: "неизвестно"}", "Estimated range: ${result.rangeMeters ?: "not specified"} m · samples: ${result.samples ?: "unknown"}"))
                                    Text(UiText.get(context, "Радиотехнология: ${result.radio ?: "не указана"} · ${if (result.fromCache) "кэш" else "сеть"}", "Radio technology: ${result.radio ?: "not specified"} · ${if (result.fromCache) "cache" else "network"}"))
                                }
                            }
                            Button(onClick = {
                                val cell = cellObservations.firstOrNull {
                                    it.registered && it.mcc != null && it.mnc != null &&
                                        it.areaCode != null && it.cellId != null && it.databaseRadio != null
                                }
                                if (cell == null) {
                                    openCellIdStatus = UiText.get(context, "Нет зарегистрированной соты с полным набором идентификаторов для запроса.")
                                } else {
                                    val submittedKey = openCellIdKey
                                    openCellIdKey = ""
                                    openCellIdBusy = true
                                    openCellIdStatus = UiText.get(context, "Запрос отправляется в OpenCellID…")
                                    scope.launch {
                                        recordEvent("NETWORK", UiText.get(context, "Пользователь запросил внешнюю сверку OpenCellID"))
                                        val result = OpenCellIdLookup.lookup(context, submittedKey, cell)
                                        openCellIdResult = result
                                        openCellIdStatus = result.message
                                        openCellIdBusy = false
                                    }
                                }
                            }, enabled = !openCellIdBusy && openCellIdKey.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                                Text(if (openCellIdBusy) UiText.get(context, "Проверка…") else UiText.get(context, "Сверить serving cell с OpenCellID"))
                            }
                            Text(UiText.get(context, "Только после нажатия отправляются MCC/MNC, TAC/LAC, Cell ID, тип сети и API-ключ в OpenCellID. GPS-координаты не отправляются. Ключ не сохраняется и очищается из поля после запроса."), style = MaterialTheme.typography.bodySmall)
                            Text(UiText.get(context, "Источник данных: OpenCellID · CC BY-SA 4.0 · https://opencellid.org"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(UiText.get(context, "Проверка приватности", "Privacy inspector"), style = MaterialTheme.typography.titleMedium)
                            Text(UiText.get(context, "Разрешения самого Sentinel"), style = MaterialTheme.typography.labelLarge)
                            PrivacyInspector.snapshot(context).forEach { entry ->
                                val state = when {
                                    !entry.requested -> UiText.get(context, "Не запрашивается")
                                    entry.granted -> UiText.get(context, "Разрешено")
                                    else -> UiText.get(context, "Не разрешено")
                                }
                                Text("${entry.label}: $state", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(UiText.get(context, "Этот экран проверяет разрешения Sentinel. Обзор остальных приложений ограничен Android; для полного списка используйте системную панель конфиденциальности."), style = MaterialTheme.typography.bodySmall)
                            Button(onClick = {
                                val intent = Intent(Settings.ACTION_PRIVACY_SETTINGS)
                                runCatching { context.startActivity(intent) }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(UiText.get(context, "Открыть панель конфиденциальности Android"))
                            }
                            Button(onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(UiText.get(context, "Настройки разрешений Sentinel"))
                            }
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(UiText.get(context, "Журнал событий", "Event journal"), style = MaterialTheme.typography.titleMedium)
                            Text(journalStatus, style = MaterialTheme.typography.bodySmall)
                            if (journalEvents.isEmpty()) {
                                Text(UiText.get(context, "Пока нет записей."), style = MaterialTheme.typography.bodySmall)
                            } else {
                                journalEvents.takeLast(20).asReversed().forEach { event ->
                                    val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                                        .format(java.util.Date(event.timestampMs))
                                    Text("$time · ${event.category}", style = MaterialTheme.typography.labelLarge)
                                    Text(event.message, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(UiText.get(context, "История хранится локально в AES-GCM vault. Сырые аудиоданные, PIN, API-ключи и идентификаторы сот в журнал не записываются."), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(UiText.get(context, "Ограничение: измерение показывает сигнал с доступного аудиовхода. Оно не доказывает прослушивание и не может надёжно выявить физическую переделку динамика."), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SpectrumWaterfall(history: List<List<Double>>) {
    val signalColor = MaterialTheme.colorScheme.primary
    val backgroundColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = Modifier.fillMaxWidth().height(152.dp)) {
        drawRect(color = backgroundColor, size = size)
        if (history.isEmpty()) return@Canvas
        val rowHeight = size.height / 48f
        history.forEachIndexed { rowIndex, values ->
            if (values.isNotEmpty()) {
                val cellWidth = size.width / values.size
                val y = size.height - (history.size - rowIndex) * rowHeight
                values.forEachIndexed { columnIndex, dbfs ->
                    val intensity = ((dbfs + 100.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
                    drawRect(
                        color = signalColor.copy(alpha = 0.08f + intensity * 0.92f),
                        topLeft = Offset(columnIndex * cellWidth, y),
                        size = Size(cellWidth + 0.5f, rowHeight + 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpectrumBars(values: List<Double>) {
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = Modifier.fillMaxWidth().height(104.dp).padding(vertical = 8.dp)) {
        if (values.isEmpty()) return@Canvas
        drawRect(color = trackColor, size = size)
        val gap = size.width * 0.012f
        val barWidth = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { index, dbfs ->
            val normalized = ((dbfs + 100.0) / 100.0).coerceIn(0.03, 1.0).toFloat()
            val barHeight = size.height * normalized
            drawRect(
                color = barColor,
                topLeft = Offset(x = index * (barWidth + gap), y = size.height - barHeight),
                size = Size(width = barWidth, height = barHeight)
            )
        }
    }
}

@Composable
private fun RowSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
