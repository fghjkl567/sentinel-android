# Архитектура Sentinel

[English](ARCHITECTURE.en.md) · [Карта кода](../ARCHITECTURE_MAP.md) · [Решения ADR](ARCHITECTURE_DECISIONS.md) · [Карта документации](README.md)

## Кратко

Sentinel — нативное Android-приложение на Kotlin (`2.4.21`) и Jetpack Compose Material 3, разделённое на два Gradle-модуля: чистое ядро `:core:model` (без `android.*`) и Android-приложение `:app` (`minSdk 23`, `targetSdk 35`). UI координирует **12 независимых переключаемых модулей** (`11` в офлайн-сборке без разрешения `INTERNET`). Все диагностические вычисления идут локально; внешняя проверка сот (BeaconDB, Unwired Labs, OpenCellID) и онлайн-тайлы карты запускаются строго по явному выбору пользователя.

## Схема компонентов

```mermaid
flowchart TB
    UI["Jetpack Compose · MainActivity (5 вкладок, 12 модулей)"]
    UI --> Audio["AcousticViewModel · AudioDiagnostics"]
    UI --> Trig["SentinelMonitorService · TriggerActionExecutor"]
    UI --> Mask["AudioMaskingViewModel · AudioMaskingEngine"]
    UI --> Cell["CellularViewModel · HybridCellRepository"]
    UI --> Map["MapLayerViewModel · MapLayerScreen"]
    UI --> Priv["PrivacyViewModel · EventLogger"]
    UI --> Lock["AppLockStore · LockSession · DuressDestructionCoordinator"]
    Audio -->|PCM в ОЗУ| FFT["SpectrumAnalyzer · UltrasonicBeaconDetector"]
    Trig -->|правила в ОЗУ| TrEng["AcousticTriggerEngine · DeviceAudioSelfFilter"]
    Cell -->|Room / эвристики| Risk["CellularRiskAnalyzer · RegionRadioCatalog"]
    Cell -. opt-in .-> Net["BeaconDbApi · UnwiredLabsApi · OpenCellIdLookup"]
    Priv -->|AES-256-GCM| Vault["EncryptedVaultStore · PinEncryptedVaultStore"]
```

## Основные компоненты

| Компонент | Ответственность | Граница |
|---|---|---|
| `MainActivity` | Тонкий Compose-хост: 5 вкладок, `LazyModelHandle` для 12 модулей, `LockScreens`, `PinActionForm`, разрешения, жизненный цикл и `FLAG_SECURE` | Не содержит тяжёлой бизнес-логики и блокирующего I/O на главном потоке |
| `SentinelModule` | Реестр 12 переключаемых модулей (`11` в `offline`), быстрая навигация и политика региона (`AUTO`/`ISO2`/`OFF`) | Выключенный модуль немедленно освобождает ресурсы и память |
| `AcousticViewModel` | Управляет сеансом акустического измерения, порогом, калибровкой и историей спектра (`AcousticUiState`) для `AcousticScreen` | Единый владелец `CaptureOwner`; tab-gated троттлинг UI, очистка при блокировке |
| `AudioDiagnostics` | Запуск и остановка `AudioRecord`, чтение PCM в переиспользуемые буферы | Не сохраняет сырой звук на диск; не обходит аппаратный потолок микрофона |
| `SentinelMonitorService` | Опциональный `ForegroundService` (`microphone`) фонового УЗ-мониторинга, учёта `beacon_rules` в памяти и детекции перехвата микрофона (`isClientSilenced`, API 29+) | Без дискового I/O в аудиоцикле; по умолчанию тихая реакция `NOTIFY_ONLY`, не перехватывает экран |
| `AcousticTriggerEngine` | Триггеры УЗ-маяков (`17.5–21.5 кГц`), акустических пиков и лая; фильтрация устойчивой несущей БП и учёт кулдауна после окончания реакции | Чистый Kotlin (`:core:model`); пик не является криминалистическим доказательством слежки |
| `TriggerBandCalibrator` | 3-полосная калибровка окружающей среды за 10 секунд (`1–4`, `4–10`, `17.5–21.5 кГц`) и автоподстройка порогов | Работает по dBFS в памяти; не заменяет лабораторный шумомер SPL |
| `DeviceAudioSelfFilter` | Исключение ложных срабатываний от собственных уведомлений и медиа Android совместно с `AndroidDevicePlaybackMonitor` | Использует публичные API воспроизведения ОС без root |
| `TriggerSelfTestEvaluator` | Самотест за 1 секунду: синтетическая проверка FSK-маяка, отсева гула БП и доступных прав ОС | Не записывает и не отправляет пользовательские данные |
| `AutoAdaptiveProfile` | Авто-профиль защиты и контекстная адаптация (включая Zero-Trust Wi-Fi по умолчанию с SHA-256 хэшами доверенных сетей) | Не ослабляет защиту на незнакомом Wi-Fi; не хранит открытые SSID в логах |
| `AudioMaskingEngine` | Локальное воспроизведение сгенерированного шума (`NoiseGenerator`) и/или SAF-треков через `AudioTrack` с audio focus и `ACTION_AUDIO_BECOMING_NOISY` | Отдельный playback-контур; не захватывает микрофон, не излучает ультразвук (ADR-04) |
| `AudioMaskingService` | `ForegroundService` (`mediaPlayback`) фонового воспроизведения маскирующего шума с постоянным уведомлением и кнопкой «Стоп» | Останавливается при блокировке или явном действии пользователя |
| `NoiseGenerator` | Pure-Kotlin zero-allocation генератор PCM-16 шума (`WHITE`, `PINK`, `SPEECH_SHAPED`) | Без аллокаций в аудиоцикле; безопасный потолок амплитуды 85% |
| `SpectrumAnalyzer` | FFT (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`) и частотные полосы строго в пределах частоты Найквиста | Не калибрует физическую АЧХ микрофона и не гарантирует приём УЗ |
| `NoiseFloorCalibrator` | Регулируемая калибровка базового фона комнаты (3–30 с, медиана и дельта `+dB`) | Работает в памяти по dBFS; не является калибровкой SPL |
| `UltrasonicBeaconDetector` | Изолированный анализ ВЧ-полосы `>= 17.5 кГц`, модальный фильтр гула БП и движок правил (`ASK` / `NOTIFY_LOG` / `IGNORE`) | Требует `>= 44.1 кГц`; узкий пик может быть наводкой электроники |
| `SpectrumPeakHold` | Удержание максимумов полос FFT (*Peak Hold*) в памяти | Сбрасывается при блокировке и вручную |
| `PitchDownPreviewGenerator` | Генерирует тихий слышимый pitch-down предпросмотр ВЧ-пика `>= 17.5 кГц` по нажатию | Только по явному тапу; амплитуда ограничена 22% |
| `RoomCheckEvaluator` | Сводный мастер «Проверка комнаты» по 4 локальным проверкам (фон, ВЧ-полоса, гигиена, радио-периметр) | Отражает наблюдаемые сигналы устройства, не доказывает отсутствие скрытой аппаратуры |
| `CellularViewModel` | Управляет локальным Dual-SIM снимком сот, эвристиками, политикой ЧС БС и opt-in проверкой (`CellularUiState`) для `CellularScreen` | При блокировке отменяет задачи, очищает ключи/кэш/снимки, отбрасывает запоздалые ответы |
| `CellularDiagnostics` | Чтение доступных Android сведений о сотах без `READ_PHONE_STATE` | Поля зависят от API, OEM, модема и оператора |
| `CellularRiskAnalyzer` | Объяснимые эвристики аномалий (сброс в 2G/3G, региональные отключения, скачки сигнала внутри RAT, ЧС БС) | Не выдаёт криминалистическое заключение |
| `RadioChannelDecoder` | Офлайн-декодер 3GPP-каналов `ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN` в полосу и МГц | Зависит от полей Android; не сканирует эфир напрямую |
| `RegionRadioCatalog` | Двухуровневый офлайн-справочник MCC (~240 кодов ITU-T E.212), ITU-регионов 1–3, 50/60 Гц и правил отключения 2G/3G | Справочная таблица; сама по себе не доказывает подмену БС |
| `HybridCellRepository` | Offline-first проверка БС (`CellTowerDatabase` Room → `BeaconDbApi` → `UnwiredLabsApi`), автокэширование и детекция сброса в 2G | Только международные источники; HTTP-редиректы отключены; скрытых запросов нет |
| `SafeTelephonyCellProvider` | Безопасная обёртка над `TelephonyManager` для Dual-SIM обслуживающих и соседних сот (`CellTower`) | Обрабатывает `SecurityException` и ограничения OEM без `READ_PHONE_STATE` |
| `OpenCellIdLookup` | Отдельный opt-in запрос к OpenCellID (`HttpsURLConnection`, без редиректов, LRU-кэш с TTL) | Не отправляет данные без действия пользователя; отключён в `offline`-сборке |
| `MapLayerViewModel` | Координирует провайдер-независимый слой карты (OSM, Google, Яндекс, офлайн-холст), фильтры ЧС/безопасных БС и GeoJSON SAF для `MapLayerScreen` | Не собирает координаты в фоне; ключи карт не встраиваются в APK |
| `LocationContextEvaluator` | Сопоставление доступных наблюдений сотовой сети, Wi-Fi и GNSS с возрастом и уровнем уверенности | Оценка контекста и неопределённости, не доказательство спуфинга |
| `NetworkDiagnosticsViewModel` | Управляет локальным DNS-VPN инспектором (`LocalDnsVpnService`), пассивным аудитом `LinkProperties` и SAF-экспортом PCAP/JSON | Строго opt-in; не перехватывает и не расшифровывает прикладной трафик |
| `DeviceHygieneEvaluator` | Оценивает локальную гигиену устройства (блокировка экрана, ADB, патч безопасности, активные аудиозаписи, внешние аудиовходы / `Mic-Lock`) | Чистый Kotlin; не раскрывает имена сторонних записывающих приложений без root |
| `DeviceHygieneInspector` | Считывает публичные системные флаги и состояние `AudioManager` без дополнительных разрешений | Поля зависят от API и ограничений OEM |
| `DeviceHygieneViewModel` | Обновляет снимок гигиены в фоне (`DeviceHygieneUiState`) для `DeviceHygieneScreen` | При блокировке или отключении модуля очищает снимок из памяти |
| `RadioPerimeterEvaluator` | Оценивает чек-лист «Приватная встреча» / радио-периметр (режим полёта, Wi-Fi, Bluetooth, NFC, геолокация) | Отражает системные флаги ОС; обычное приложение не меняет защищённые настройки скрытно |
| `RadioPerimeterInspector` | Пассивно читает флаги радиоинтерфейсов через публичные API без дополнительных разрешений | Открывает системные панели ОС при ограничении прав |
| `RadioPerimeterViewModel` | Обновляет состояние радио-периметра в фоне (`RadioPerimeterUiState`) для `RadioPerimeterScreen` | При блокировке или отключении модуля очищает снимок из памяти |
| `BleTrackerEvaluator` | Пассивный классификатор рекламных кадров BLE-трекеров (Apple Find My, Samsung SmartTag, Tile, Google FMDN, Chipolo) | Нет скрытого фонового сканирования; метка может принадлежать прохожему |
| `WifiSecurityEvaluator` | Пассивный разбор шифрования Wi-Fi (Open, WEP, WPA1, WPA2, WPA3, OWE) и контекста дублирующихся SSID | Не доказывает атаку Evil-Twin в отрыве от контекста |
| `WirelessAuditInspector` | Пассивно читает системный кэш Wi-Fi по запросу пользователя | Не запускает скрытое фоновое сканирование |
| `AppPermissionAuditor` | Аудит опасных связок разрешений установленных приложений без `QUERY_ALL_PACKAGES` (совместно с `AppPermissionAuditInspector`) | Учитывает ограничения видимости пакетов Android 11+ |
| `PrivacyViewModel` | Ведёт снимок разрешений Sentinel, фильтры и состояние зашифрованного журнала (`PrivacyUiState`) для `PrivacyScreen` и `JournalScreen` | Сериализует операции журнала; при блокировке отменяет I/O и очищает память |
| `PrivacyInspector` | Инспектирует собственные объявленные разрешения Sentinel | Разграничивает права самого приложения и внешний аудит |
| `ProfileViewModel` | Обновляет профиль устройства (`DeviceCapabilityProfile`) в фоне для `ProfileScreen` | Хранит последний успешный результат в памяти и отслеживает изменения прав |
| `DeviceCapabilityProfile` | Локальный снимок ОС, аппаратных признаков, частот AudioRecord, разрешений и доступности Keystore | Без сетевых запросов и лишних разрешений |
| `DiagnosticReportFormatter` | Форматирует обезличенный Markdown-отчёт для экспорта через Android SAF (`ACTION_CREATE_DOCUMENT`) | Исключает сырое аудио, PIN, API-ключи, Cell ID/TAC/LAC, координаты и сырой журнал |
| `AppLockStore` | Верификатор PIN (`Pbkdf2HmacSha256` 310k + Keystore HMAC), эскалация задержек, автоблокировка и ручная блокировка | Не хранит открытый PIN; fail-closed при сбое хранилища |
| `EventLogger` | Ограниченный локальный журнал (`EncryptedVaultStore` / `PinEncryptedVaultStore`), миграция с контрольным чтением, ретенция и очистка | Не принимает сырое аудио, PIN, API-ключи и точные координаты |
| `EncryptedVaultStore` | AES-256-GCM с ключом Android Keystore и атомарной записью (`AtomicFile`) | Защищает журнал на диске; не обещает физическую перезапись NAND |
| `PinEncryptedVaultStore` | Сеансовое AES-256-GCM хранилище со случайным DEK под обёрткой PIN + Keystore HMAC и проверкой `VaultDestructionMarker` | Держит раскрытый DEK только в краткоживущей RAM-сессии |
| `VaultMigrationCoordinator` | Crash-safe транзакция миграции журнала (манифесты `v2`/`v3`, маркер намерения, контрольное чтение до удаления старого ключа) | При прерывании или `ENOSPC` сохраняет единственный целостный расшифровываемый формат |
| `DuressDestructionCoordinator` | Необратимый сценарий Duress PIN: сначала отзыв/уничтожение обёрнутого ключа и проверка отказа расшифровки, затем best-effort очистка файлов | Работает только в границах данных Sentinel; настройка и проверка никогда не удаляют данные |
| `DuressAndGuestPinStore` | Хранит политики Гостевого PIN (ограниченная проекция `GuestAccessScope`, без дублирования хранилища) и Duress PIN | Выключены по умолчанию; требуют явного подтверждения |
| `ProfileBackupCrypto` | Шифрованный экспорт/импорт конфигурации (`.sprofile`) и ключей (`.skeys`) по паролю (`PBKDF2` 310k + `AES-256-GCM`) | Пароль не сохраняется на диск; fail-safe восстановление при сбое Keystore |

## Потоки данных

### 1. Акустика, фоновые триггеры и маскирование
- **Наблюдение (`AcousticViewModel`):** пользователь запускает `AudioRecord`, PCM обрабатывается в ОЗУ в переиспользуемых буферах (`SpectrumAnalyzer`, `UltrasonicBeaconDetector`, `NoiseFloorCalibrator`), сырой звук на диск не пишется.
- **Фоновый мониторинг (`SentinelMonitorService`):** строго opt-in `ForegroundService` (`microphone`), применяет кэшированные `beacon_rules`, модальный фильтр гула БП, фильтр системных звуков Android (`DeviceAudioSelfFilter`) и zero-permission детекцию перехвата микрофона (`isClientSilenced`, API 29+). По умолчанию срабатывание отправляет только тихое уведомление (`NOTIFY_ONLY`), а кулдаун отсчитывается после завершения реакции.
- **Маскирование (`AudioMaskingEngine` / `AudioMaskingService`):** отдельный playback-контур (`AudioTrack`, локальный белый/розовый/речеподобный шум + SAF URI-ссылки без копирования медиафайлов). Взаимоисключающе разведён с захватом микрофона (ADR-02) и не генерирует ультразвук (ADR-04).

### 2. Сотовая сеть, карта и сетевой слой
- **Локальная диагностика:** `SafeTelephonyCellProvider` читает обслуживающую и соседние соты (включая Dual-SIM при активном Wi-Fi) без `READ_PHONE_STATE`; `RadioChannelDecoder`, `RegionRadioCatalog`, `CellBaselineTracker` и `CellularRiskAnalyzer` оценивают изменения и риски полностью локально.
- **Zero-Trust Wi-Fi:** по умолчанию подключение к Wi-Fi не ослабляет профиль защиты; доверенные зоны хранятся в виде SHA-256 хэшей.
- **Опциональная внешняя сверка и карта:** `HybridCellRepository` (Room → BeaconDB → Unwired Labs, без редиректов), `OpenCellIdLookup` и провайдер-независимая `MapLayerScreen` (OSM / Google / Яндекс / офлайн-холст + GeoJSON SAF). В сборке `offline` разрешение `INTERNET` полностью удалено на этапе сборки.
- **Шифрование радиоинтерфейса:** алгоритм GSM A5 показывается только при явном предоставлении модемом/системой с источником и временем; отсутствие данных отображается честно («неизвестно»).

### 3. Хранилище, PIN, Гостевой режим и Duress Mode
- **Обычный режим:** журнал (`EventLogger`) и API-ключи (`EncryptedApiKeyStore`) зашифрованы `AES-256-GCM` через `AndroidKeyStore` в `noBackupFilesDir`.
- **PIN-привязка хранилища:** `VaultMigrationCoordinator` переводит журнал на случайный 256-битный DEK, обёрнутый `PBKDF2-HMAC-SHA-256` (310 000 итераций) + неэкспортируемым Keystore HMAC. Поддержаны манифесты `v3` (с отдельным ключом аутентификации) и чтение `v2`.
- **Экстренная блокировка, Гостевой PIN и Duress PIN:**
  - *Экстренная блокировка* мгновенно завершает сессию, очищает ОЗУ (снимки, ключи, поиск, журнал) без удаления данных.
  - *Гостевой PIN* открывает ограниченное представление (`GuestAccessScope`) без дублирования базы.
  - *Duress PIN* (`DuressDestructionCoordinator`) сначала отзывает/уничтожает ключ обёртки, подтверждает невозможность расшифровки, выставляет `VaultDestructionMarker` и затем выполняет best-effort очистку файлов. Дополнительно поддерживается opt-in `EmergencyContactNotifier` без обещания скрытой или гарантированной доставки.

### 4. Дисциплина хранения и квоты
- Все кэши, кадры водопада (`24..192`), журнал (`JournalRetentionWindow` + лимит 1 000 записей / 2 MiB), база знакомых БС и CSV-импорт Room управляются через настраиваемые лимиты (`StorageLimitsStore` / `StorageBudgetCatalog`) с ручной очисткой.
- Импортированные треки маскирования хранятся только как SAF URI без копирования в контейнер приложения.
- Запрещены облачные резервные копии и перенос устройства (`allowBackup="false"`, `data_extraction_rules.xml`); чувствительный буфер обмена помечается `EXTRA_IS_SENSITIVE` (Android 13+).

## Модульность и границы эволюции

Pure-Kotlin модуль **`:core:model`** (62 `.kt` файла, 172 unit-теста без Android SDK) уже изолирует DSP, эвристики, парсеры и контракты. Внутри `:app` поддерживаются строгие односторонние границы (`Screen -> UiState`, `ViewModel -> Domain/Adapter`, `MainActivity -> LazyModelHandle + LockSession`), без прямых связей между фичами. Целевая дальнейшая декомпозиция (`:core:vault`, `:core:ui`, `:feature:*`, `:data:*`) описана в [ADR-09](ARCHITECTURE_DECISIONS.md).

## Архитектурные правила

- Минимальные разрешения (zero-permission API везде, где возможно) и запрос доступа строго перед функцией.
- Никаких скрытых фоновых измерений; фоновые службы запускаются только по явному opt-in с постоянным уведомлением и кнопкой «Стоп».
- Никакой передачи аудио, идентификаторов или координат без отдельного согласия; поддержка `offline`-сборки без `INTERNET`.
- Никаких секретов, ключей карт или PII в исходниках, ресурсах, логах или CI.
- Объяснять источник, возраст, неопределённость и аппаратные границы каждого индикатора.
