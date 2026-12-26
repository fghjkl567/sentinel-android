package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SelfTestStatus {
    PASS,
    WARN,
    FAIL
}

data class SelfTestCheckItem(
    val id: String,
    val status: SelfTestStatus,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String
) {
    fun title(isRussian: Boolean): String = if (isRussian) titleRu else titleEn
    fun detail(isRussian: Boolean): String = if (isRussian) detailRu else detailEn
}

data class TriggerSelfTestEnvironment(
    val micPermissionGranted: Boolean,
    val notificationsAllowed: Boolean,
    val backgroundMonitorRunning: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val micSilencedByOs: Boolean
)

data class TriggerSelfTestReport(
    val timestampEpochMs: Long,
    val items: List<SelfTestCheckItem>,
    val overallStatus: SelfTestStatus
) {
    val passedCount: Int get() = items.count { it.status == SelfTestStatus.PASS }
    val warnCount: Int get() = items.count { it.status == SelfTestStatus.WARN }
    val failCount: Int get() = items.count { it.status == SelfTestStatus.FAIL }
}

/**
 * Pure-Kotlin synthetic dry-run verifier for Sentinel's acoustic trigger chain and runtime readiness.
 * Synthesizes in-memory PCM frames (zero disk I/O, zero mic capture, zero speaker playback)
 * to validate PSU hum filtering, FSK ultrasonic beacon qualification, and dog-bark burst detection
 * against the user's live trigger configuration.
 */
object TriggerSelfTestRunner {
    private const val SAMPLE_RATE = 48_000
    private const val FRAME_SIZE = 2_048

    fun run(
        monitorConfig: BackgroundMonitorConfig,
        barkConfig: AcousticTriggerConfig,
        beaconRules: List<BeaconRule>,
        env: TriggerSelfTestEnvironment,
        nowEpochMs: Long = 0L
    ): TriggerSelfTestReport {
        val items = ArrayList<SelfTestCheckItem>(8)
        val pcm = ShortArray(FRAME_SIZE)

        // 1. OS Runtime readiness checks
        items += if (env.micPermissionGranted) {
            SelfTestCheckItem(
                id = "mic_perm",
                status = SelfTestStatus.PASS,
                titleRu = "Доступ к микрофону",
                titleEn = "Microphone permission",
                detailRu = "Разрешение выдано, источник: ${monitorConfig.micCaptureSource.label(true)}.",
                detailEn = "Granted, source: ${monitorConfig.micCaptureSource.label(false)}."
            )
        } else {
            SelfTestCheckItem(
                id = "mic_perm",
                status = SelfTestStatus.FAIL,
                titleRu = "Доступ к микрофону",
                titleEn = "Microphone permission",
                detailRu = "Нет разрешения RECORD_AUDIO — акустические триггеры не смогут слушать эфир.",
                detailEn = "RECORD_AUDIO missing — acoustic triggers cannot listen."
            )
        }

        items += when {
            !env.notificationsAllowed -> SelfTestCheckItem(
                id = "notifications",
                status = SelfTestStatus.FAIL,
                titleRu = "Системные уведомления",
                titleEn = "System notifications",
                detailRu = "Уведомления заблокированы ОС — фоновые тревоги не отобразятся.",
                detailEn = "Blocked by OS — background alerts will not appear."
            )
            !monitorConfig.notificationsEnabled -> SelfTestCheckItem(
                id = "notifications",
                status = SelfTestStatus.WARN,
                titleRu = "Уведомления Sentinel",
                titleEn = "Sentinel notifications",
                detailRu = "Уведомления отключены внутри настроек мониторинга.",
                detailEn = "Disabled in Sentinel monitor settings."
            )
            else -> SelfTestCheckItem(
                id = "notifications",
                status = SelfTestStatus.PASS,
                titleRu = "Уведомления готовы",
                titleEn = "Notifications ready",
                detailRu = "Канал уведомлений открыт (${monitorConfig.alertPopupMode.label(true)}).",
                detailEn = "Notification channel active (${monitorConfig.alertPopupMode.label(false)})."
            )
        }

        items += when {
            env.micSilencedByOs -> SelfTestCheckItem(
                id = "monitor_state",
                status = SelfTestStatus.WARN,
                titleRu = "Фоновый мониторинг (конфликт микрофона)",
                titleEn = "Background monitor (mic contention)",
                detailRu = "Служба работает, но Android сейчас глушит микрофон Sentinel из-за другого приложения.",
                detailEn = "Service running, but Android currently silences Sentinel's mic for another app."
            )
            env.backgroundMonitorRunning -> SelfTestCheckItem(
                id = "monitor_state",
                status = SelfTestStatus.PASS,
                titleRu = "Фоновый мониторинг активен",
                titleEn = "Background monitor active",
                detailRu = "Foreground-служба работает в памяти без записи аудиофайлов.",
                detailEn = "Foreground service active in memory with zero audio files."
            )
            else -> SelfTestCheckItem(
                id = "monitor_state",
                status = SelfTestStatus.WARN,
                titleRu = "Фоновый мониторинг остановлен",
                titleEn = "Background monitor stopped",
                detailRu = "Включите фоновый мониторинг, чтобы триггеры работали при выключенном экране.",
                detailEn = "Enable background monitoring so triggers work with screen off."
            )
        }

        items += if (env.batteryOptimizationIgnored) {
            SelfTestCheckItem(
                id = "battery_doze",
                status = SelfTestStatus.PASS,
                titleRu = "Оптимизация батареи (Doze)",
                titleEn = "Battery optimization (Doze)",
                detailRu = "Sentinel в исключениях энергосбережения — система не усыпит мониторинг.",
                detailEn = "Sentinel exempted from battery optimization — OS won't throttle monitoring."
            )
        } else {
            SelfTestCheckItem(
                id = "battery_doze",
                status = SelfTestStatus.WARN,
                titleRu = "Оптимизация батареи (Doze)",
                titleEn = "Battery optimization (Doze)",
                detailRu = "ОС может ограничивать фоновую службу при долгом сне экрана. Рекомендуется снять ограничения.",
                detailEn = "OS may throttle background service during deep sleep. Consider disabling optimization."
            )
        }

        // 2. Synthetic DSP test #1: Modulated FSK Ultrasonic Beacon (18.5 <-> 19.0 kHz)
        val usCfg = monitorConfig.ultrasonicTrigger
        val usDetector = UltrasonicBeaconDetector()
        val usQualifier = UltrasonicTriggerQualificationGate()
        val testFreqA = 18_500.0
        val testFreqB = 19_000.0
        val framesToFeed = (usCfg.safeMinConsecutiveFrames + 2).coerceAtLeast(5)
        var usQualified = false
        var usIgnoredByRule = false
        for (i in 0 until framesToFeed) {
            val freq = if (i % 2 == 0) testFreqA else testFreqB
            fillSineFrame(pcm, freq, amplitude = 0.08) // ~ -25 dBFS strong clean test signal
            val frame = SpectrumAnalyzer.analyzeFrame(pcm, SAMPLE_RATE, FftWindowFunction.HANN)
            val scan = usDetector.analyze(
                spectrum = frame.normalized,
                rules = beaconRules,
                minSnrDbOverride = usCfg.safeMinSnrDb,
                minPeakDbfsOverride = usCfg.safeMinPeakDbfs
            )
            val decision = usQualifier.evaluate(scan, usCfg)
            if (decision.ignoredByRule) usIgnoredByRule = true
            if (decision.qualified) {
                usQualified = true
                break
            }
        }
        items += when {
            !usCfg.enabled -> SelfTestCheckItem(
                id = "dsp_us_fsk",
                status = SelfTestStatus.WARN,
                titleRu = "УЗ-триггер (FSK-маяк 18,5↔19 кГц)",
                titleEn = "Ultrasonic trigger (FSK 18.5↔19 kHz)",
                detailRu = "Триггер УЗ сейчас выключен в настройках.",
                detailEn = "Ultrasonic trigger is currently disabled in settings."
            )
            usIgnoredByRule && !usQualified -> SelfTestCheckItem(
                id = "dsp_us_fsk",
                status = SelfTestStatus.WARN,
                titleRu = "УЗ-триггер (перекрыт правилом IGNORE)",
                titleEn = "Ultrasonic trigger (masked by IGNORE rule)",
                detailRu = "Тестовая полоса 18,5–19 кГц попадает в ваш список исключений beacon_rules.",
                detailEn = "Test band 18.5–19 kHz matches one of your IGNORE beacon_rules."
            )
            usQualified -> SelfTestCheckItem(
                id = "dsp_us_fsk",
                status = SelfTestStatus.PASS,
                titleRu = "УЗ-триггер (FSK-маяк 18,5↔19 кГц)",
                titleEn = "Ultrasonic trigger (FSK 18.5↔19 kHz)",
                detailRu = "Квалификация прошла за <= $framesToFeed кадров · реакция: ${usCfg.reaction.action.label(true)}.",
                detailEn = "Qualified within <= $framesToFeed frames · reaction: ${usCfg.reaction.action.label(false)}."
            )
            else -> SelfTestCheckItem(
                id = "dsp_us_fsk",
                status = SelfTestStatus.FAIL,
                titleRu = "УЗ-триггер не сработал на тестовый FSK",
                titleEn = "Ultrasonic trigger did not fire on synthetic FSK",
                detailRu = "Слишком жёсткие пороги (SNR ${usCfg.safeMinSnrDb.roundToInt()} dB / пик ${usCfg.safeMinPeakDbfs.roundToInt()} dBFS / кадры ${usCfg.safeMinConsecutiveFrames}).",
                detailEn = "Thresholds too strict (SNR ${usCfg.safeMinSnrDb.roundToInt()} dB / peak ${usCfg.safeMinPeakDbfs.roundToInt()} dBFS / frames ${usCfg.safeMinConsecutiveFrames})."
            )
        }

        // 3. Synthetic DSP test #2: Steady PSU / Display electronics hum (18.75 kHz unmodulated)
        val humDetector = UltrasonicBeaconDetector()
        val humQualifier = UltrasonicTriggerQualificationGate()
        var humSuppressed = false
        var humFalseFired = false
        for (i in 0 until framesToFeed) {
            fillSineFrame(pcm, 18_750.0, amplitude = 0.06)
            val frame = SpectrumAnalyzer.analyzeFrame(pcm, SAMPLE_RATE, FftWindowFunction.HANN)
            val scan = humDetector.analyze(
                spectrum = frame.normalized,
                rules = emptyList(),
                minSnrDbOverride = usCfg.safeMinSnrDb,
                minPeakDbfsOverride = usCfg.safeMinPeakDbfs
            )
            val decision = humQualifier.evaluate(scan, usCfg)
            if (decision.suppressedAsElectronicsHum) humSuppressed = true
            if (decision.qualified) humFalseFired = true
        }
        items += when {
            !usCfg.ignoreSteadyElectronicsHum -> SelfTestCheckItem(
                id = "dsp_psu_hum",
                status = SelfTestStatus.WARN,
                titleRu = "Фильтр наводок БП/дисплеев",
                titleEn = "PSU / display hum filter",
                detailRu = "Фильтр ровных ВЧ-тонов выключен (высокий риск ложных срабатываний от электроники).",
                detailEn = "Steady-tone filter disabled (higher risk of false alerts from electronics)."
            )
            humSuppressed && !humFalseFired -> SelfTestCheckItem(
                id = "dsp_psu_hum",
                status = SelfTestStatus.PASS,
                titleRu = "Фильтр наводок БП/дисплеев",
                titleEn = "PSU / display hum filter",
                detailRu = "Ровный тон 18,75 кГц корректно отсеян без ложного срабатывания.",
                detailEn = "Steady 18.75 kHz tone suppressed with zero false alarms."
            )
            else -> SelfTestCheckItem(
                id = "dsp_psu_hum",
                status = SelfTestStatus.WARN,
                titleRu = "Фильтр наводок БП/дисплеев",
                titleEn = "PSU / display hum filter",
                detailRu = "Тестовый ровный тон не попал в порог подавления при текущих настройках.",
                detailEn = "Steady test tone did not trigger suppression under current settings."
            )
        }

        // 4. Synthetic DSP test #3: Dog-bark impulsive burst detector (700 Hz + 1400 Hz bursts)
        val barkDetector = BarkBurstDetector()
        var barkTriggered = false
        val requiredBursts = barkConfig.safeBursts
        var simTimeMs = 1_000L
        for (b in 0 until (requiredBursts + 1)) {
            // Loud bark-band burst
            fillDualToneFrame(pcm, 700.0, 1_400.0, amplitude = 0.55)
            val burstFrame = SpectrumAnalyzer.analyzeFrame(pcm, SAMPLE_RATE, FftWindowFunction.HANN)
            val ev = barkDetector.processFrame(
                dbfs = -6.0,
                spectrum = burstFrame.normalized,
                nowMs = simTimeMs,
                config = barkConfig
            )
            if (ev != null) {
                barkTriggered = true
                break
            }
            simTimeMs += 150L
            // Quiet gap between barks so rising edge is detected
            barkDetector.processFrame(
                dbfs = -65.0,
                spectrum = null,
                nowMs = simTimeMs,
                config = barkConfig
            )
            simTimeMs += 250L
        }
        items += when {
            !monitorConfig.monitorBarkTrigger -> SelfTestCheckItem(
                id = "dsp_bark",
                status = SelfTestStatus.WARN,
                titleRu = "Триггер лая / импульсов",
                titleEn = "Dog-bark / burst trigger",
                detailRu = "Детектор исправен (тест: ${if (barkTriggered) "ОК" else "порог"}), но сейчас выключен в фоне.",
                detailEn = "Detector healthy (dry-run: ${if (barkTriggered) "OK" else "threshold"}), currently off in background."
            )
            barkTriggered -> SelfTestCheckItem(
                id = "dsp_bark",
                status = SelfTestStatus.PASS,
                titleRu = "Триггер лая / импульсов",
                titleEn = "Dog-bark / burst trigger",
                detailRu = "Серия импульсов ($requiredBursts вспл.) сработала · реакция: ${barkConfig.responseMode.label(true)}.",
                detailEn = "Impulse burst series ($requiredBursts bursts) fired · reaction: ${barkConfig.responseMode.label(false)}."
            )
            else -> SelfTestCheckItem(
                id = "dsp_bark",
                status = SelfTestStatus.FAIL,
                titleRu = "Триггер лая не сработал",
                titleEn = "Dog-bark trigger did not fire",
                detailRu = "Проверьте порог (${barkConfig.thresholdDbfs.roundToInt()} dBFS) и число всплесков ($requiredBursts).",
                detailEn = "Check threshold (${barkConfig.thresholdDbfs.roundToInt()} dBFS) and min bursts ($requiredBursts)."
            )
        }

        val overall = when {
            items.any { it.status == SelfTestStatus.FAIL } -> SelfTestStatus.FAIL
            items.any { it.status == SelfTestStatus.WARN } -> SelfTestStatus.WARN
            else -> SelfTestStatus.PASS
        }
        return TriggerSelfTestReport(
            timestampEpochMs = nowEpochMs,
            items = items,
            overallStatus = overall
        )
    }

    private fun fillSineFrame(target: ShortArray, freqHz: Double, amplitude: Double) {
        val omega = 2.0 * PI * freqHz / SAMPLE_RATE
        val scale = amplitude.coerceIn(0.0, 0.99) * Short.MAX_VALUE
        for (i in target.indices) {
            target[i] = (sin(omega * i) * scale).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun fillDualToneFrame(target: ShortArray, freqA: Double, freqB: Double, amplitude: Double) {
        val omegaA = 2.0 * PI * freqA / SAMPLE_RATE
        val omegaB = 2.0 * PI * freqB / SAMPLE_RATE
        val scale = (amplitude.coerceIn(0.0, 0.99) * 0.5) * Short.MAX_VALUE
        for (i in target.indices) {
            val v = (sin(omegaA * i) + sin(omegaB * i)) * scale
            target[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}
