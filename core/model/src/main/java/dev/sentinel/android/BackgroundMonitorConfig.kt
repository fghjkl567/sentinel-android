package dev.sentinel.android

enum class JournalCategoryFilter(val categories: Set<String>) {
    ALL(emptySet()),
    SPECTRUM(setOf("SPECTRUM")),
    BEACON(setOf("BEACON")),
    TRIGGER(setOf("TRIGGER")),
    AUDIO(setOf("AUDIO")),
    CAMERA(setOf("CAMERA")),
    SECURITY(setOf("USB", "TAMPER", "PROFILE")),
    CELLULAR(setOf("CELL")),
    NETWORK(setOf("NETWORK")),
    MAP(setOf("MAP")),
    EXPORT(setOf("EXPORT", "REPORT"));

    val matchPrefix: String?
        get() = categories.firstOrNull()

    fun label(isRussian: Boolean): String = when (this) {
        ALL -> if (isRussian) "Все типы" else "All types"
        SPECTRUM -> if (isRussian) "Спектр" else "Spectrum"
        BEACON -> if (isRussian) "УЗ / Маяки" else "US / Beacons"
        TRIGGER -> if (isRussian) "Триггеры" else "Triggers"
        AUDIO -> if (isRussian) "Аудио" else "Audio"
        CAMERA -> if (isRussian) "Камера" else "Camera"
        SECURITY -> if (isRussian) "Защита / Профиль" else "Security / Profile"
        CELLULAR -> if (isRussian) "Соты / БС" else "Cells / BS"
        NETWORK -> if (isRussian) "Сеть / DNS" else "Network / DNS"
        MAP -> if (isRussian) "Карта / Гео" else "Map / Geo"
        EXPORT -> if (isRussian) "Отчёты" else "Reports"
    }

    fun matchesCategory(category: String): Boolean {
        if (categories.isEmpty()) return true
        val normalized = category.trim().uppercase()
        return normalized in categories
    }

    fun matches(eventLine: String): Boolean {
        if (categories.isEmpty()) return true
        return categories.any { eventLine.contains(it, ignoreCase = true) }
    }

    companion object {
        fun fromCategory(category: String): JournalCategoryFilter? {
            val normalized = category.trim().uppercase()
            return entries.firstOrNull { it != ALL && normalized in it.categories }
        }
    }
}

data class JournalEventInsight(
    val title: String,
    val explanation: String,
    val recommendation: String,
    val targetSection: String
)

object JournalEventInspector {
    fun inspect(category: String, message: String, isRussian: Boolean): JournalEventInsight {
        val cat = category.uppercase()
        return when {
            cat.contains("SPECTRUM") -> JournalEventInsight(
                title = if (isRussian) "Снимок истории спектра" else "Spectrum history snapshot",
                explanation = if (isRussian) {
                    "Периодическая или событийная телеметрия акустического спектра (уровень dBFS, доминирующая частота и наличие ВЧ/УЗ-пика). Сырой звук на диск не записывается."
                } else {
                    "Periodic or event-driven acoustic spectrum telemetry (dBFS level, dominant frequency, and HF/US peak status). Raw audio is never saved to disk."
                },
                recommendation = if (isRussian) {
                    "Сравните соседние снимки в журнале и откройте «Звук», чтобы оценить водопад и ВЧ-диапазон в реальном времени."
                } else {
                    "Compare adjacent snapshots in the journal and open Audio to inspect the live waterfall and HF band."
                },
                targetSection = "acoustic"
            )
            cat.contains("BEACON") || message.contains("ВЧ", true) || message.contains("HF", true) -> JournalEventInsight(
                title = if (isRussian) "Событие высокочастотного / УЗ-спектра" else "High-frequency / ultrasonic event",
                explanation = if (isRussian) {
                    "Зафиксирован узкополосный пик выше 17,5 кГц. Это может быть как ультразвуковой маяк, так и наводка от блока питания, дисплея или бытового датчика."
                } else {
                    "A narrowband peak above 17.5 kHz was detected. This can be an ultrasonic beacon or interference from power supplies, displays or sensors."
                },
                recommendation = if (isRussian) {
                    "Проверьте спектр на вкладке «Звук», используйте pitch-down предпросмотр и переместитесь в другую часть комнаты."
                } else {
                    "Check the Audio spectrum tab, use pitch-down preview, and test from another spot in the room."
                },
                targetSection = "acoustic"
            )
            cat.contains("TRIGGER") -> JournalEventInsight(
                title = if (isRussian) "Срабатывание акустического триггера" else "Acoustic trigger fired",
                explanation = if (isRussian) {
                    "Фоновый мониторинг зафиксировал серию импульсов или превышение порога и выполнил выбранный сценарий реакции."
                } else {
                    "Background monitor detected impulsive bursts or threshold crossing and executed the configured reaction."
                },
                recommendation = if (isRussian) {
                    "При ложных срабатываниях повысьте порог dBFS, число всплесков или паузу в настройках триггера."
                } else {
                    "If triggered falsely, raise the dBFS threshold, required bursts, or cooldown in trigger settings."
                },
                targetSection = "trigger"
            )
            cat.contains("USB") -> JournalEventInsight(
                title = if (isRussian) "Событие USB / Juice-Jacking" else "USB / Juice-Jacking event",
                explanation = if (isRussian) {
                    "Во время подключения кабеля обнаружен активный data-канал (MTP/PTP/ADB/HID/USB-Host). Через чужую зарядную станцию или недоверенный ПК возможны атаки на стек USB."
                } else {
                    "An active USB data channel (MTP/PTP/ADB/HID/USB-Host) was observed while connected. Public charging ports or untrusted hosts can abuse USB data lines."
                },
                recommendation = if (isRussian) {
                    "Отключите кабель или переключите режим USB на «Только зарядка», выключите отладку по USB и используйте USB Data Blocker."
                } else {
                    "Unplug or switch USB mode to Charge-Only, disable USB debugging, and consider a physical USB data blocker."
                },
                targetSection = "hygiene"
            )
            cat.contains("TAMPER") -> JournalEventInsight(
                title = if (isRussian) "Тревога Anti-Tamper (сдвиг устройства)" else "Anti-Tamper motion / unplug alert",
                explanation = if (isRussian) {
                    "Пока смартфон стоял на охране «Оставил на столе», датчики зафиксировали перемещение, поворот или отключение кабеля зарядки."
                } else {
                    "While Table Guard was armed, device sensors detected physical movement, rotation, or charger disconnection."
                },
                recommendation = if (isRussian) {
                    "Проверьте, не подключали ли к устройству кабели/носители и не менялись ли права приложений (Настройки → Аудит шпионских связок прав)."
                } else {
                    "Inspect the device for unauthorized physical access, USB activity, or permission changes in Settings → App spyware permission audit."
                },
                targetSection = "hygiene"
            )
            cat.contains("CAMERA") -> JournalEventInsight(
                title = if (isRussian) "Активность камеры устройства" else "Device camera activity",
                explanation = if (isRussian) {
                    "Android сообщил, что камера была занята или освобождена другим приложением (через CameraManager.AvailabilityCallback). Если вы не открывали камеру, проверьте системный Privacy Dashboard."
                } else {
                    "Android reported that a camera sensor became busy or available (via CameraManager.AvailabilityCallback). If you did not open the camera, check Android Privacy Dashboard."
                },
                recommendation = if (isRussian) {
                    "Откройте «Настройки → Модули, датчики и гигиена» → «Privacy Dashboard Android», чтобы увидеть, какое приложение обращалось к камере."
                } else {
                    "Open Settings → Modules, sensors & device hygiene → Android Privacy Dashboard to see which app accessed the camera."
                },
                targetSection = "hygiene"
            )
            cat.contains("CELL") -> JournalEventInsight(
                title = if (isRussian) "Событие сотовой сети и БС" else "Cellular & base-station event",
                explanation = if (isRussian) {
                    "Локальный снимок метаданных базовой станции или сверка в Room/OpenCellID. Единичное изменение не доказывает наличие IMSI-ловушки."
                } else {
                    "Local cell metadata snapshot or Room/OpenCellID verification. A single anomaly does not prove an IMSI-catcher."
                },
                recommendation = if (isRussian) {
                    "Сверьте соту в разделе «Сеть → Сотовая», проверьте карту БС и при необходимости перейдите в Авиарежим."
                } else {
                    "Review the tower in Network → Cellular, check the map, or switch to Airplane mode if needed."
                },
                targetSection = "cellular"
            )
            cat.contains("NETWORK") || cat.contains("DNS") -> JournalEventInsight(
                title = if (isRussian) "Сетевая диагностика / DNS" else "Network / DNS event",
                explanation = if (isRussian) {
                    "Зафиксировано состояние локального транспорта (Wi-Fi/Mobile) или запуск/остановка opt-in DNS-инспектора."
                } else {
                    "Logged local network transport state or opt-in local DNS VPN inspector activity."
                },
                recommendation = if (isRussian) {
                    "Откройте «Сеть → DNS/VPN», чтобы проверить Private DNS или выгрузить обезличенный JSON/PCAP."
                } else {
                    "Open Network → DNS/VPN to inspect Private DNS or export redacted JSON/PCAP."
                },
                targetSection = "network"
            )
            cat.contains("AUDIO") -> JournalEventInsight(
                title = if (isRussian) "Акустическая диагностика / маскирование" else "Acoustic diagnostics / masking",
                explanation = if (isRussian) {
                    "Явное действие пользователя с микрофоном или локальным генератором шума. Сырые аудиофайлы на диск не пишутся."
                } else {
                    "Explicit user action with microphone or local noise masking. Raw audio is never saved to disk."
                },
                recommendation = if (isRussian) {
                    "Перейдите на вкладку «Звук», чтобы посмотреть спектр, калибровку или настройки маскирования."
                } else {
                    "Open the Audio tab to inspect spectrum, calibration or masking settings."
                },
                targetSection = "acoustic"
            )
            cat.contains("MAP") -> JournalEventInsight(
                title = if (isRussian) "Событие карты / геолокации" else "Map / location event",
                explanation = if (isRussian) {
                    "Разовый запрос координаты по кнопке пользователя для отображения на карте. Фоновое слежение за GPS выключено."
                } else {
                    "One-shot location fix requested explicitly by the user for the map layer. Background GPS tracking remains off."
                },
                recommendation = if (isRussian) {
                    "Откройте «Сеть → Карта», чтобы просмотреть сопоставление с базовыми станциями или очистить метки."
                } else {
                    "Open Network → Map to inspect base-station positions or clear local pins."
                },
                targetSection = "map"
            )
            cat.contains("EXPORT") || cat.contains("REPORT") -> JournalEventInsight(
                title = if (isRussian) "Обезличенный экспорт / копирование" else "Redacted export / copy",
                explanation = if (isRussian) {
                    "Отчёт был выгружен через Android SAF или скопирован с меткой EXTRA_IS_SENSITIVE без секретов и ключей."
                } else {
                    "Report was exported via Android SAF or copied with EXTRA_IS_SENSITIVE without secrets or keys."
                },
                recommendation = if (isRussian) {
                    "Контролируйте, куда передаёте экспортированные файлы; сам Sentinel не отправляет их в сеть."
                } else {
                    "Keep track of where exported files are shared; Sentinel never uploads them."
                },
                targetSection = "privacy"
            )
            else -> JournalEventInsight(
                title = if (isRussian) "Запись локального журнала" else "Local journal entry",
                explanation = if (isRussian) {
                    "Служебная запись зашифрованного локального хранилища AES-256-GCM."
                } else {
                    "Diagnostic entry stored in local AES-256-GCM encrypted storage."
                },
                recommendation = if (isRussian) {
                    "Вы можете экспортировать обезличенный отчёт или очистить записи в меню «Журнал»."
                } else {
                    "You can export a redacted report or clear entries from the Journal tab."
                },
                targetSection = "privacy"
            )
        }
    }
}

data class StartupPermissionConfig(
    val promptOnStartup: Boolean = true,
    val delaySeconds: Int = 2,
    val rememberChoice: Boolean = false,
    val delayTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(delaySeconds)
) {
    val shouldPromptNow: Boolean get() = promptOnStartup && !rememberChoice && delaySeconds >= 0

    fun resolveDelayMs(): Long = delayTiming.resolveMillis()

    fun withDelayTiming(spec: FlexibleTimingSpec): StartupPermissionConfig {
        val norm = spec.normalized()
        return copy(delaySeconds = norm.canonicalSeconds, delayTiming = norm)
    }

    companion object {
        val Defaults = StartupPermissionConfig()
        val DELAY_OPTIONS_SEC = listOf(0, 2, 5, 10, 30, 60, 180, 300)
    }
}

enum class AlertPopupMode {
    BACKGROUND_ONLY,
    ALWAYS_HEADS_UP,
    SILENT_SHADE_ONLY;

    fun label(isRussian: Boolean): String = when (this) {
        BACKGROUND_ONLY -> if (isRussian) "Только в фоне (не перекрывать Sentinel)" else "Background only (don't cover Sentinel)"
        ALWAYS_HEADS_UP -> if (isRussian) "Всегда поверх экрана (баннер)" else "Always heads-up banner"
        SILENT_SHADE_ONLY -> if (isRussian) "Только тихо в шторке" else "Silent in notification shade"
    }
}

enum class AudioCaptureSourcePreference {
    AUTO_UNPROCESSED,
    MIC_BOOSTED,
    VOICE_RECOGNITION;

    fun label(isRussian: Boolean): String = when (this) {
        AUTO_UNPROCESSED -> if (isRussian) "Авто: сырой UNPROCESSED (честный ВЧ, без АРУ)" else "Auto: raw UNPROCESSED (flat HF, no AGC)"
        MIC_BOOSTED -> if (isRussian) "MIC с предусилением (высокая чувств. к слабым ВЧ)" else "MIC preamp boosted (high sensitivity to weak HF)"
        VOICE_RECOGNITION -> if (isRussian) "VOICE_RECOGNITION (чистый, мин. АРУ)" else "VOICE_RECOGNITION (clean, minimal AGC)"
    }
}

/** Independent trigger #1: Ultrasonic / HF surveillance beacon (>= 17.5 kHz). */
data class UltrasonicTriggerConfig(
    val enabled: Boolean = true,
    val notifyOnTrigger: Boolean = true,
    val cooldownSeconds: Int = 10,
    val reaction: SurveillanceReactionConfig = SurveillanceReactionConfig(
        action = SurveillanceReactionAction.NOTIFY_ONLY
    ),
    val cooldownTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(cooldownSeconds),
    val minConsecutiveFrames: Int = DEFAULT_MIN_CONSECUTIVE_FRAMES,
    val minSnrDb: Double = DEFAULT_MIN_SNR_DB,
    val minPeakDbfs: Double = DEFAULT_MIN_PEAK_DBFS,
    val ignoreSteadyElectronicsHum: Boolean = true
) {
    val safeCooldownMs: Long get() = cooldownSeconds.coerceIn(0, 3_600) * 1_000L
    val safeMinConsecutiveFrames: Int get() = minConsecutiveFrames.coerceIn(MIN_CONSECUTIVE_FRAMES, MAX_CONSECUTIVE_FRAMES)
    val safeMinSnrDb: Double get() = minSnrDb.coerceIn(MIN_SNR_DB, MAX_SNR_DB)
    val safeMinPeakDbfs: Double get() = minPeakDbfs.coerceIn(MIN_PEAK_DBFS, MAX_PEAK_DBFS)

    fun withCooldownTiming(spec: FlexibleTimingSpec): UltrasonicTriggerConfig {
        val norm = spec.normalized()
        return copy(cooldownSeconds = norm.canonicalSeconds, cooldownTiming = norm)
    }

    companion object {
        const val MIN_CONSECUTIVE_FRAMES = 1
        const val MAX_CONSECUTIVE_FRAMES = 10
        const val DEFAULT_MIN_CONSECUTIVE_FRAMES = 3
        const val MIN_SNR_DB = 8.0
        const val MAX_SNR_DB = 30.0
        const val DEFAULT_MIN_SNR_DB = 14.0
        const val MIN_PEAK_DBFS = -95.0
        const val MAX_PEAK_DBFS = -30.0
        const val DEFAULT_MIN_PEAK_DBFS = -75.0
        val Defaults = UltrasonicTriggerConfig()
    }
}

/** Independent trigger #2: Broadband spectrum RMS peak threshold. */
data class SpectrumPeakTriggerConfig(
    val enabled: Boolean = true,
    val notifyOnTrigger: Boolean = true,
    val thresholdDbfs: Double = -25.0,
    val cooldownSeconds: Int = 10,
    val reaction: SurveillanceReactionConfig = SurveillanceReactionConfig(
        action = SurveillanceReactionAction.NOTIFY_ONLY
    ),
    val cooldownTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(cooldownSeconds)
) {
    val safeCooldownMs: Long get() = cooldownSeconds.coerceIn(0, 3_600) * 1_000L

    fun withCooldownTiming(spec: FlexibleTimingSpec): SpectrumPeakTriggerConfig {
        val norm = spec.normalized()
        return copy(cooldownSeconds = norm.canonicalSeconds, cooldownTiming = norm)
    }

    companion object {
        val Defaults = SpectrumPeakTriggerConfig()
    }
}

/** Visual & forensic classification of a single spectrogram waterfall row. */
enum class WaterfallFrameMode {
    NORMAL,
    THREAT_US,
    MASKING_ACTIVE,
    DEVICE_FILTERED
}

/** Compact in-memory and journal-ready acoustic spectrum telemetry snapshot (zero raw audio). */
data class SpectrumHistoryEntry(
    val timestampMs: Long,
    val dbfs: Double,
    val peakFreqHz: Double? = null,
    val ultrasonicDetected: Boolean = false,
    val background: Boolean = false,
    val maskingActive: Boolean = false,
    val hfFloorDbfs: Double? = null,
    val hfSpreadDb: Double? = null,
    val barkBandDbfs: Double? = null
) {
    fun formatFrequency(isRussian: Boolean): String {
        val hz = peakFreqHz ?: return if (isRussian) "—" else "—"
        return if (hz >= 1000.0) {
            val khz = kotlin.math.round(hz / 100.0) / 10.0
            if (isRussian) "$khz кГц" else "$khz kHz"
        } else {
            val rounded = kotlin.math.round(hz).toInt()
            if (isRussian) "$rounded Гц" else "$rounded Hz"
        }
    }

    fun formatDbfs(): String {
        val tenths = kotlin.math.round(dbfs * 10.0) / 10.0
        return "$tenths dBFS"
    }

    fun toJournalMessage(isRussian: Boolean): String {
        val mode = when {
            background && isRussian -> "фон"
            background -> "bg"
            isRussian -> "экран"
            else -> "live"
        }
        val freqPart = peakFreqHz?.let { " · пик ${formatFrequency(isRussian)}" }
            ?.let { if (isRussian) it else " · peak ${formatFrequency(false)}" } ?: ""
        val usPart = if (ultrasonicDetected) {
            if (isRussian) " · ВЧ/УЗ!" else " · HF/US!"
        } else ""
        val maskPart = if (maskingActive) {
            if (isRussian) " · Маскировка активна" else " · Masking active"
        } else ""
        return "${formatDbfs()}$freqPart ($mode)$usPart$maskPart"
    }
}

/**
 * Pure-Kotlin throttled tracker for spectrum history snapshots.
 * Zero allocations on skipped frames; emits immediately on first sample or ultrasonic/large jump.
 */
class SpectrumHistoryTracker(
    private val maxEntries: Int = 32
) {
    private val entries = ArrayDeque<SpectrumHistoryEntry>(maxEntries + 1)
    private var lastUiRecordMs: Long = Long.MIN_VALUE
    private var lastJournalRecordMs: Long = Long.MIN_VALUE
    private var lastJournalDbfs: Double = Double.NaN
    private var lastMaskingActive: Boolean = false

    data class ObservationResult(
        val history: List<SpectrumHistoryEntry>,
        val uiEntryAdded: SpectrumHistoryEntry?,
        val journalEntryToLog: SpectrumHistoryEntry?
    )

    fun observe(
        timestampMs: Long,
        dbfs: Double,
        peakFreqHz: Double?,
        ultrasonicDetected: Boolean,
        background: Boolean,
        uiIntervalMs: Long = 3_000L,
        journalIntervalMs: Long = 15_000L,
        maskingActive: Boolean = false,
        hfFloorDbfs: Double? = null,
        hfSpreadDb: Double? = null,
        barkBandDbfs: Double? = null
    ): ObservationResult {
        val maskingTransition = maskingActive != lastMaskingActive
        val significantJump = !lastJournalDbfs.isNaN() && kotlin.math.abs(dbfs - lastJournalDbfs) >= 12.0
        val shouldRecordUi = lastUiRecordMs == Long.MIN_VALUE ||
            ultrasonicDetected ||
            maskingTransition ||
            (timestampMs - lastUiRecordMs) >= uiIntervalMs.coerceAtLeast(500L)
        val shouldRecordJournal = if (journalIntervalMs <= 0L) {
            ultrasonicDetected || maskingTransition || significantJump
        } else {
            lastJournalRecordMs == Long.MIN_VALUE ||
                ultrasonicDetected ||
                maskingTransition ||
                (significantJump && (timestampMs - lastJournalRecordMs) >= 3_000L) ||
                (timestampMs - lastJournalRecordMs) >= journalIntervalMs
        }

        if (!shouldRecordUi && !shouldRecordJournal) {
            return ObservationResult(entries.toList(), null, null)
        }
        lastMaskingActive = maskingActive

        val entry = SpectrumHistoryEntry(
            timestampMs = timestampMs,
            dbfs = dbfs,
            peakFreqHz = peakFreqHz,
            ultrasonicDetected = ultrasonicDetected,
            background = background,
            maskingActive = maskingActive,
            hfFloorDbfs = hfFloorDbfs,
            hfSpreadDb = hfSpreadDb,
            barkBandDbfs = barkBandDbfs
        )
        var addedUi: SpectrumHistoryEntry? = null
        if (shouldRecordUi) {
            lastUiRecordMs = timestampMs
            entries.addLast(entry)
            while (entries.size > maxEntries.coerceAtLeast(4)) {
                entries.removeFirst()
            }
            addedUi = entry
        }
        var toLog: SpectrumHistoryEntry? = null
        if (shouldRecordJournal) {
            lastJournalRecordMs = timestampMs
            lastJournalDbfs = dbfs
            toLog = entry
        }
        return ObservationResult(entries.toList(), addedUi, toLog)
    }

    fun snapshot(): List<SpectrumHistoryEntry> = entries.toList()

    fun reset() {
        entries.clear()
        lastUiRecordMs = Long.MIN_VALUE
        lastJournalRecordMs = Long.MIN_VALUE
        lastJournalDbfs = Double.NaN
        lastMaskingActive = false
    }

    companion object {
        fun dominantFrequencyHz(spectrum: NormalizedSpectrum?): Double? {
            if (spectrum == null || spectrum.binCount <= 2) return null
            var bestBin = -1
            var bestPower = 0.0
            val lastBin = spectrum.binCount - 1
            for (bin in 1 until lastBin) {
                val power = spectrum.binPower(bin)
                if (power > bestPower) {
                    bestPower = power
                    bestBin = bin
                }
            }
            return if (bestBin > 0 && bestPower > 1e-12) spectrum.frequencyHz(bestBin) else null
        }
    }
}

data class BackgroundMonitorConfig(
    val autoStartSpectrumOnMicGrant: Boolean = true,
    val backgroundMonitoringEnabled: Boolean = true,
    val spectrumJournalIntervalSeconds: Int = 15,
    val notificationsEnabled: Boolean = true,
    val cameraAlertsNotify: Boolean = true,
    val cellAlertsNotify: Boolean = true,
    val alertPopupMode: AlertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
    val alertAirplaneShortcut: Boolean = true,
    val alertMusicShortcut: Boolean = true,
    val onlineMapTilesEnabled: Boolean = true,
    val startupPermissions: StartupPermissionConfig = StartupPermissionConfig.Defaults,
    val ultrasonicTrigger: UltrasonicTriggerConfig = UltrasonicTriggerConfig.Defaults,
    val spectrumPeakTrigger: SpectrumPeakTriggerConfig = SpectrumPeakTriggerConfig.Defaults,
    val monitorBarkTrigger: Boolean = false,
    val selfAudioFilter: SelfAudioFilterConfig = SelfAudioFilterConfig.Defaults,
    val micCaptureSource: AudioCaptureSourcePreference = AudioCaptureSourcePreference.AUTO_UNPROCESSED,
    val spectrumJournalTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(spectrumJournalIntervalSeconds)
) {
    val monitorSpectrumAlerts: Boolean get() = spectrumPeakTrigger.enabled
    val monitorUltrasonicAlerts: Boolean get() = ultrasonicTrigger.enabled
    val spectrumAlertThresholdDbfs: Double get() = spectrumPeakTrigger.thresholdDbfs
    val surveillanceReaction: SurveillanceReactionConfig get() = ultrasonicTrigger.reaction
    val safeSpectrumJournalIntervalMs: Long get() = spectrumJournalIntervalSeconds.coerceIn(0, 3_600) * 1_000L

    fun withSpectrumJournalTiming(spec: FlexibleTimingSpec): BackgroundMonitorConfig {
        val norm = spec.normalized()
        return copy(spectrumJournalIntervalSeconds = norm.canonicalSeconds, spectrumJournalTiming = norm)
    }

    fun shouldPostAlert(sourceNotifyEnabled: Boolean): Boolean = notificationsEnabled && sourceNotifyEnabled

    fun shouldShowHeadsUp(appInForeground: Boolean): Boolean = when (alertPopupMode) {
        AlertPopupMode.ALWAYS_HEADS_UP -> true
        AlertPopupMode.BACKGROUND_ONLY -> !appInForeground
        AlertPopupMode.SILENT_SHADE_ONLY -> false
    }

    fun effectiveOnlineTiles(offlineOnly: Boolean): Boolean = !offlineOnly && onlineMapTilesEnabled

    companion object {
        val Defaults = BackgroundMonitorConfig()
        val JOURNAL_INTERVAL_OPTIONS_SEC = listOf(0, 5, 10, 15, 30, 60, 300, 600)
    }
}
