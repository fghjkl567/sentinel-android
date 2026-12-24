package dev.sentinel.android

import android.content.Context
import android.os.Build
import java.util.Locale

object UiText {
    private val translations = mapOf(
        "Сведения о сотовой сети ещё не запрошены" to "Cellular information has not been requested yet",
        "Внешняя проверка выключена до явного запроса." to "External lookup is disabled until explicitly requested.",
        "Измерение не запущено" to "Measurement is not running",
        "Зашифрованный локальный журнал" to "Encrypted local journal",
        "Запись сохранена в зашифрованном журнале" to "Event saved to the encrypted journal",
        "не удалось сохранить событие" to "could not save event",
        "ошибка чтения" to "read error",
        "Измерение остановлено при сворачивании" to "Measurement stopped when the app went to the background",
        "Предоставлена только приблизительная геолокация. Для чтения доступных сведений о сотах требуется точная геолокация." to "Only approximate location was granted. Precise location is required to read available cell information.",
        "Разрешение не предоставлено. Сведения о сотах недоступны." to "Permission was not granted. Cellular information is unavailable.",
        "Доступ к микрофону не предоставлен" to "Microphone permission was not granted",
        "Разблокировка" to "Unlock",
        "PIN-код" to "PIN",
        "Неверный PIN-код." to "Incorrect PIN.",
        "Не удалось проверить PIN-код." to "Could not verify the PIN.",
        "Проверка…" to "Checking…",
        "Разблокировать" to "Unlock",
        "Настройка защиты" to "Security setup",
        "Создайте PIN из 6–12 цифр. Он защищает только Sentinel и не заменяет блокировку Android." to "Create a PIN with 6–12 digits. It protects Sentinel only and does not replace the Android screen lock.",
        "Новый PIN" to "New PIN",
        "Повторите PIN" to "Confirm PIN",
        "Нужно минимум 6 цифр; оба PIN должны совпадать." to "The PIN must contain at least 6 digits and both entries must match.",
        "Не удалось включить PIN-защиту." to "Could not enable PIN protection.",
        "Настройка…" to "Setting up…",
        "Включить PIN-защиту" to "Enable PIN protection",
        "Отмена" to "Cancel",
        "Локальная диагностика приватности" to "Local privacy diagnostics",
        "Защита приложения" to "App protection",
        "Автоблокировка PIN" to "PIN auto-lock",
        "Блокировать после ухода из приложения" to "Lock after leaving the app",
        "сразу" to "immediately",
        "1 минута" to "1 minute",
        "5 минут" to "5 minutes",
        "15 минут" to "15 minutes",
        "30 минут" to "30 minutes",
        "1 час" to "1 hour",
        " · изменить" to " · change",
        "Останавливать микрофон при сворачивании" to "Stop microphone when app goes to background",
        "Если автоблокировка выключена, PIN всё ещё можно запросить вручную. При включённой защите новый запуск приложения блокируется, если период ожидания истёк." to "If auto-lock is disabled, you can still lock the app manually. When protection is enabled, a new app launch is locked if the grace period has expired.",
        "Заблокировать сейчас" to "Lock now",
        "Настроить PIN-защиту" to "Set up PIN protection",
        "доступна" to "available",
        "есть" to "present",
        "не обнаружен" to "not detected",
        "выдано" to "granted",
        "не выдано" to "not granted",
        "выдана" to "granted",
        "нет подтверждённых частот" to "no confirmed rates",
        "доступен" to "available",
        "недоступен" to "unavailable",
        "Проверка локальная. Частоты-кандидаты определены по минимальному размеру буфера; реальная частота подтверждается при измерении." to "Local check. Candidate rates come from minimum buffer-size queries; an actual rate is confirmed during measurement.",
        "Обновить профиль устройства" to "Refresh device profile",
        "Верхняя граница зависит от микрофона и аудиотракта; 48 кГц не гарантируют чувствительность к ультразвуку." to "The upper limit depends on the microphone and audio path; 48 kHz does not guarantee ultrasonic sensitivity.",
        "Измерение остановлено" to "Measurement stopped",
        "Измерение остановлено пользователем" to "Measurement stopped by user",
        "Микрофон активен — измерение в реальном времени" to "Microphone active — measuring in real time",
        "Пользователь запустил измерение" to "User started a measurement",
        "неизвестная ошибка" to "unknown error",
        "Измерение завершено" to "Measurement completed",
        "Остановить измерение" to "Stop measurement",
        "Разрешить микрофон" to "Grant microphone access",
        "Начать измерение" to "Start measurement",
        "Снимок доступных serving/neighbor cell metadata. Никакого сканирования диапазонов и сетевой передачи данных." to "Snapshot of serving/neighbor cell metadata exposed by Android. No band scanning or network transfer.",
        "Чтение сведений о сотах…" to "Reading cell information…",
        "Запрошено обновление снимка сотовой сети" to "Cell snapshot refresh requested",
        "Обновить сведения о сотах" to "Refresh cell information",
        "Разрешить доступ к параметрам соты" to "Grant access to cell information",
        "Android относит доступ к идентификаторам сот к разрешению точного местоположения. Sentinel не запрашивает GPS, не запускает сканирование и не отправляет эти данные наружу." to "Android requires precise-location permission to access cell identifiers. Sentinel does not request GPS, scan radio bands or transmit this data.",
        "OpenCellID · внешняя сверка" to "OpenCellID · external lookup",
        "API-ключ OpenCellID" to "OpenCellID API key",
        "не указан" to "not provided",
        "неизвестно" to "unknown",
        "кэш" to "cache",
        "сеть" to "network",
        "Нет зарегистрированной соты с полным набором идентификаторов для запроса." to "No registered cell has the complete set of identifiers required for a lookup.",
        "Запрос отправляется в OpenCellID…" to "Sending request to OpenCellID…",
        "Пользователь запросил внешнюю сверку OpenCellID" to "User requested an external OpenCellID lookup",
        "Сверить serving cell с OpenCellID" to "Look up serving cell in OpenCellID",
        "Не нужен для локальной диагностики. Только после нажатия отправляются MCC/MNC, TAC/LAC, Cell ID, тип сети и API-ключ в OpenCellID. GPS-координаты не отправляются. Ключ не сохраняется и очищается из поля после запроса." to "Not required for local diagnostics. Only after you tap the button are MCC/MNC, TAC/LAC, Cell ID, radio type and API key sent to OpenCellID. GPS coordinates are not sent. The key is not stored and is cleared from the field after the request.",
        "Источник данных: OpenCellID · CC BY-SA 4.0 · https://opencellid.org" to "Data source: OpenCellID · CC BY-SA 4.0 · https://opencellid.org",
        "Разрешения самого Sentinel" to "Sentinel permissions",
        "Не запрашивается" to "Not requested",
        "Разрешено" to "Granted",
        "Не разрешено" to "Not granted",
        "Этот экран проверяет разрешения Sentinel. Обзор остальных приложений ограничен Android; для полного списка используйте системную панель конфиденциальности." to "This screen checks Sentinel permissions. Android restricts visibility into other apps; use the system privacy dashboard for a broader overview.",
        "Открыть панель конфиденциальности Android" to "Open Android privacy dashboard",
        "Настройки разрешений Sentinel" to "Sentinel permission settings",
        "Пока нет записей." to "No events yet.",
        "История хранится локально в AES-GCM vault. Сырые аудиоданные, PIN, API-ключи и идентификаторы сот в журнал не записываются." to "History is stored locally in an AES-GCM vault. Raw audio, PINs, API keys and cell identifiers are not written to the journal.",
        "Ограничение: измерение показывает сигнал с доступного аудиовхода. Оно не доказывает прослушивание и не может надёжно выявить физическую переделку динамика." to "Limitation: the measurement shows the signal from the available audio input. It does not prove eavesdropping or reliably detect a physical loudspeaker modification.",
        "Профиль возможностей устройства" to "Device capability profile",
        "Акустическая диагностика" to "Acoustic diagnostics",
        "Безопасность сотовой сети" to "Cellular security",
        "Проверка приватности" to "Privacy inspector",
        "Журнал событий" to "Event journal",
        "Не удалось сохранить событие в журнал." to "Could not save the event to the journal.",
        "Зашифрованный журнал сейчас недоступен." to "The encrypted journal is currently unavailable.",
        "Не удалось выполнить аудиоизмерение." to "The audio measurement could not be completed.",
        "Обслуживающая" to "Serving",
        "Обнаруженная" to "Observed",
        "Обслуживающая #1" to "Serving #1",
        "Обнаруженная #1" to "Observed #1",
        "Информация" to "Info",
        "Низкий" to "Low",
        "Умеренный" to "Moderate",
        "Основной вид" to "Overview",
        "Подробный вид" to "Detailed",
        "Тема: Светлая" to "Theme: Light",
        "Тема: Тёмная" to "Theme: Dark",
        "Тема: Системная" to "Theme: System"
    )

    internal fun audioReadout(context: Context, granted: Boolean, measuring: Boolean, dbfs: Double?): String {
        val ru = isRussian(context)
        if (dbfs == null) return when {
            !granted -> get(ru, "Разрешите доступ к микрофону и начните измерение, чтобы увидеть спектр.",
                "Allow microphone access and start a measurement to see the spectrum.")
            measuring -> get(ru, "Ожидаем первые данные микрофона.", "Waiting for the first microphone samples.")
            else -> get(ru, "Начните измерение, чтобы увидеть спектр.", "Start a measurement to see the spectrum.")
        }
        val level = "%.1f".format(if (ru) Locale("ru", "RU") else Locale.US, dbfs)
        return if (measuring && granted) get(ru, "Уровень RMS · $level dBFS", "RMS level · $level dBFS")
        else get(ru, "Последний уровень RMS · $level dBFS", "Last RMS level · $level dBFS")
    }

    internal fun cellularReadout(
        context: Context,
        granted: Boolean,
        reading: Boolean,
        observations: List<CellularDiagnostics.CellObservation>
    ): String {
        val ru = isRussian(context)
        if (!granted) return get(
            ru,
            "Разрешите доступ к параметрам соты, чтобы прочитать локальные сведения Android.",
            "Allow access to cell information to read local Android metadata."
        )
        if (reading) return get(ru, "Читаем локальные сведения о сотах…", "Reading local cell information…")
        if (observations.isEmpty()) return get(
            ru,
            "Запросите локальный снимок, чтобы увидеть доступные сведения о сотах.",
            "Request a local snapshot to view available cell metadata."
        )
        val servingCount = observations.count { it.registered }
        val neighborCount = observations.size - servingCount
        return get(
            ru,
            "Обслуживающих: $servingCount · обнаруженных: $neighborCount",
            "Serving: $servingCount · observed: $neighborCount"
        )
    }

    internal fun openCellIdReadiness(context: Context, serving: CellularDiagnostics.CellObservation?): String {
        val ru = isRussian(context)
        return if (serving == null) {
            get(
                ru,
                "Обслуживающая сота для сверки: недоступна. Сначала получите локальный снимок с полными идентификаторами.",
                "Serving cell for lookup: unavailable. Refresh local cell data with complete identifiers first."
            )
        } else {
            get(
                ru,
                "Обслуживающая сота готова к сверке: ${serving.technology} (данные остаются локальными до отправки).",
                "Serving cell ready for lookup: ${serving.technology} (data stays local until you send)."
            )
        }
    }

    internal fun openCellIdPayloadPreview(context: Context, serving: CellularDiagnostics.CellObservation?): String? {
        if (serving == null) return null
        val mcc = serving.mcc ?: return null
        val mnc = serving.mnc ?: return null
        val area = serving.areaCode ?: return null
        val cid = serving.cellId ?: return null
        val radio = serving.databaseRadio ?: return null
        return get(
            context,
            "Будут отправлены поля: MCC=$mcc, MNC=$mnc, TAC/LAC=$area, Cell ID=$cid, RAT=$radio + API-ключ.",
            "Fields to be sent: MCC=$mcc, MNC=$mnc, TAC/LAC=$area, Cell ID=$cid, RAT=$radio + API key."
        )
    }

    internal fun appAccessStatus(context: Context, pinEnabled: Boolean): String =
        if (pinEnabled) get(
            context,
            "Вход по PIN включён — ограничивает доступ к интерфейсу Sentinel.",
            "App PIN enabled — gates access to the Sentinel interface."
        ) else get(
            context,
            "Вход по PIN не настроен — интерфейс открывается без PIN.",
            "App PIN not set — the interface opens without a PIN."
        )

    internal fun journalEncryptionStatus(context: Context, pinBound: Boolean): String =
        if (pinBound) get(
            context,
            "AES-256-GCM с ключом, защищённым PIN и Android Keystore (при холодном запуске нужен PIN).",
            "AES-256-GCM with a key protected by PIN and Android Keystore (cold start requires PIN)."
        ) else get(
            context,
            "AES-256-GCM с ключом Android Keystore (отдельно от PIN входа).",
            "AES-256-GCM with an Android Keystore key (separate from the app-access PIN)."
        )

    fun get(context: Context, russian: String): String =
        if (isRussian(context)) russian else translations[russian] ?: russian

    fun get(context: Context, russian: String, english: String): String =
        if (isRussian(context)) russian else english

    fun isRussian(context: Context): Boolean {
        val language = if (Build.VERSION.SDK_INT >= 24) {
            context.resources.configuration.locales[0]?.language
        } else {
            @Suppress("DEPRECATION")
            context.resources.configuration.locale?.language
        }
        return language == "ru"
    }

    fun get(isRussian: Boolean, russian: String, english: String): String =
        if (isRussian) russian else english
}
