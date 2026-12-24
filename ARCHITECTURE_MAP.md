# Карта архитектуры Sentinel Android

Актуально для текущих веток разработки (`:app` и чистый Kotlin/JVM `:core:model`, namespace `dev.sentinel.android`, `minSdk 23`, `compileSdk`/`targetSdk 35`, JDK 17).

## 1. Стек и сборка

- **Сборка:** Gradle 8.9 (Wrapper), AGP `8.7.3`, Kotlin/Compose `2.4.21`, KSP `2.3.6`, R8 `9.1.57`, модули `:app` и `:core:model` ([settings.gradle.kts](settings.gradle.kts), [app/build.gradle.kts](app/build.gradle.kts), [core/model/build.gradle.kts](core/model/build.gradle.kts)).
- **UI:** Jetpack Compose (`compose-bom:2024.12.01`), Material 3, `activity-compose:1.10.0`.
- **Жизненный цикл и асинхронность:** `lifecycle-runtime-ktx`, `lifecycle-runtime-compose`, `lifecycle-viewmodel-ktx`, `lifecycle-process` (`2.8.7`), `kotlinx-coroutines-android:1.9.0`.
- **Локальная БД и сеть для гибридной сверки сот:** Room `2.8.5` (SQLite, составной индекс `(mcc, mnc, lac, cid)`), Retrofit `3.0.0` (строго международные провайдеры BeaconDB → Unwired Labs, редиректы отключены).
- **Тесты:** JUnit 4, MockK `1.14.13`, `kotlinx-coroutines-test:1.9.0`, Robolectric API 34, параметризованная матрица `Top25DeviceMatrixTest` (100 тестов на 25 профилей устройств).
- **Манифест и разрешения** ([AndroidManifest.xml](app/src/main/AndroidManifest.xml)): единственная `MainActivity`, опциональный локальный `LocalDnsVpnService` (`BIND_VPN_SERVICE`, `exported="false"`), `allowBackup="false"`, `fullBackupContent="false"`, `dataExtractionRules="@xml/data_extraction_rules"` (исключены все домены cloud-backup и device-transfer). Заявлены 6 разрешений: `RECORD_AUDIO`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE`, `INTERNET` (в `-Psentinel.offline=true` разрешение `INTERNET` удаляется из манифеста).

## 2. Структура модулей и исходников

| Домен | Файлы | Назначение |
|---|---|---|
| **Чистое ядро (`:core:model`)** | `EventSink.kt`, `DiagnosticReportFormatter.kt`, `StorageBudgetCatalog.kt`, `AppPrivacyGuidanceCatalog.kt`, `LocationContextEvaluator.kt`, `DeviceHygieneEvaluator.kt`, `RadioPerimeterEvaluator.kt`, `RoomCheckEvaluator.kt`, `BleTrackerEvaluator.kt`, `WifiSecurityEvaluator.kt`, `AudioLevelSummary.kt`, `NoiseFloorCalibrator.kt`, `NoiseGenerator.kt`, `MaskingMixConfig.kt`, `AcousticCalibrationTools.kt`, `PitchDownPreviewGenerator.kt`, `MicHoldEvaluator.kt`, `UltrasonicBeaconDetector.kt`, `SpectrumPeakHold.kt`, `PcmFrameBuffer.kt`, `SpectrumAnalyzer.kt`, `NormalizedSpectrum.kt`, `CellularRiskAnalyzer.kt`, `CellularCipherAssessment.kt`, `RadioChannelDecoder.kt`, `RegionRadioCatalog.kt`, `OpenCellIdLimits.kt`, `DiagnosticsDisplay.kt`, `cell/CellTower.kt`, `cell/CellRepository.kt`, `cell/CellDumpParser.kt`, `cell/CellBaselineTracker.kt`, `cell/CellChangeTimeline.kt` | Платформенно-независимые алгоритмы DSP без аллокаций в аудиоциклах (окна FFT `HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`, генератор белого/розового/речеподобного шума и микширование SAF-треков с пресетами, слышимые тестовые тоны 440 Гц–12 кГц, регулируемая УЗ-полоса `17.5–21.5 кГц`, Peak Hold, pitch-down предпросмотр, снимки спектрограммы без PCM, калибровка фона 3–30 с, честная оценка Mic Hold API 23–35), пассивные анализаторы BLE/Wi-Fi/гигиены/радио-периметра/Room Check/контекста локации (Cell+Wi-Fi+GNSS), офлайн-декодер 3GPP-каналов и 240-MCC справочник, трекер знакомых БС (`CellBaselineTracker`) и хронология изменений БС (`CellChangeTimeline`), парсер OpenCelliD/MLS CSV, реестр регулируемых опциональных квот `StorageLimitsConfig`, фильтр периода журнала `JournalRetentionWindow`, памятка `AppPrivacyGuidanceCatalog` и форматирование обезличенных отчётов |
| **UI, тема, навигация (`:app`)** | `MainActivity.kt`, `LockScreens.kt`, `PinActionForm.kt`, `ModulePanel.kt`, `SentinelModule.kt`, `ProfileScreen.kt`, `AcousticScreen.kt`, `AudioMaskingScreen.kt`, `RoomCheckCard.kt`, `CellularScreen.kt`, `PrivacyScreen.kt`, `DeviceHygieneScreen.kt`, `RadioPerimeterScreen.kt`, `WirelessAuditScreen.kt`, `SentinelTheme.kt`, `UiText.kt`, `SensitiveClipboard.kt`, `StorageLimitsStore.kt` | Тонкий Compose-хост (`MainActivity`), реестр и быстрые чипы навигации по 8 переключаемым модулям (7 в `offline`), экраны блокировки/PIN, все диагностические экраны, палитры M3, двуязычный текст RU/EN, защищённый буфер обмена (`EXTRA_IS_SENSITIVE` на Android 13+) и локальное хранилище регулируемых лимитов |
| **Акустика и маскировка (`:app`)** | `AudioDiagnostics.kt`, `AudioHardwareCapabilities.kt`, `AudioSourcePolicy.kt`, `AcousticViewModel.kt`, `AcousticUiState.kt`, `CaptureOwner.kt`, `AudioMaskingEngine.kt`, `AudioMaskingViewModel.kt`, `AudioMaskingUiState.kt` | Захват `AudioRecord` в памяти, выбор окна FFT, Peak Hold, опциональное удержание микрофона (`holdMicrophone`) и взаимоисключающее акустическое маскирование (`AudioTrack` с audio focus и `ACTION_AUDIO_BECOMING_NOISY`) |
| **Сотовая сеть, Room и API (`:app`)** | `CellularDiagnostics.kt`, `CellSnapshot.kt`, `CellularViewModel.kt`, `CellularUiState.kt`, `OpenCellIdLookup.kt`, `cell/data/HybridCellRepository.kt`, `cell/data/local/CellTowerDatabase.kt`, `cell/data/local/CellTowerDao.kt`, `cell/data/local/CellTowerEntity.kt`, `cell/data/remote/BeaconDbApi.kt`, `cell/data/remote/UnwiredLabsApi.kt`, `cell/data/remote/CellRemoteClientFactory.kt`, `cell/data/telephony/SafeTelephonyCellProvider.kt` | Локальный снимок `TelephonyManager.allCellInfo`, офлайн-база Room (`mcc, mnc, lac, cid`) с SAF-импортом OpenCelliD/MLS CSV и ручной очисткой, цепочка Room → BeaconDB → Unwired Labs с автокэшированием, детекция сброса в 2G и опциональный OpenCellID |
| **Карта, сеть/DNS и приватность (`:app`)** | `MapLayerScreen.kt`, `MapLayerViewModel.kt`, `MapLayerUiState.kt`, `NetworkDiagnosticsScreen.kt`, `NetworkDiagnosticsViewModel.kt`, `NetworkDiagnosticsUiState.kt`, `NetworkDiagnosticsInspector.kt`, `LocalDnsVpnService.kt`, `DeviceCapabilityProfile.kt`, `ProfileViewModel.kt`, `ProfileUiState.kt`, `PrivacyInspector.kt`, `PrivacyViewModel.kt`, `PrivacyUiState.kt`, `DeviceHygieneInspector.kt`, `DeviceHygieneViewModel.kt`, `DeviceHygieneUiState.kt`, `RadioPerimeterInspector.kt`, `RadioPerimeterViewModel.kt`, `RadioPerimeterUiState.kt`, `WirelessAuditInspector.kt`, `WirelessAuditViewModel.kt`, `WirelessAuditUiState.kt` | Картографический слой (OSM/Google/Яндекс + офлайн-холст + фильтры «Неопасные / Опасные БС» + загрузчик Room + GeoJSON SAF), локальный DNS-VPN инспектор (JSON/PCAP SAF экспорт) и пассивный аудит сети, профиль устройства, аудит разрешений Sentinel, чек-листы гигиены и радио-периметра, пассивный BLE/Wi-Fi инспектор и локальный журнал |
| **Блокировка и сессия (`:app`)** | `AppLockStore.kt`, `LockSession.kt`, `CredentialCommit.kt`, `DuressPinPolicy.kt` | PIN-вход (PBKDF2 + Keystore HMAC), rate limiting, автоблокировка/ручная блокировка, тикеты сессии, изолированная политика Duress (в UI не включена) |
| **Криптохранилище и журнал (`:app`)** | `EventLogger.kt`, `EncryptedVaultStore.kt`, `PinEncryptedVaultStore.kt`, `VaultKeyManager.kt`, `VaultMigrationCoordinator.kt`, `VaultDestructionMarker.kt`, `KeyStoreBridge.kt`, `Pbkdf2HmacSha256.kt` | Зашифрованный локальный журнал (AES-256-GCM), обёртка DEK по PIN + Keystore, отказоустойчивая миграция (манифесты v2/v3), маркер уничтожения |

**Тестовые наборы:**
- `core/model/src/test/` — быстрые чистые Kotlin JVM-тесты алгоритмов, DSP, парсеров, трекеров и политик.
- `app/src/test/` — JVM и Robolectric (API 34) unit-тесты (включая `SoftwareKeys`, `HybridCellRepositoryTest`, `SensitiveClipboardTest`, `StoragePolicyTest`, `RoadmapParityTest`, `Top25DeviceMatrixTest`).
- `app/src/androidTest/` — инструментальные тесты реального `AndroidKeyStore` (`AndroidKeyStoreIntegrationTest`).
- `app/src/deviceTest/` — аппаратные тесты аудио (`AudioDiagnosticsTest`, `AudioHardwareCapabilitiesInstrumentedTest`).

## 3. DI, модульность и жизненный цикл

- **Зависимости** связываются вручную без тяжёлого DI-фреймворка. `MainActivity` оборачивает все 7 опциональных ViewModel (`Profile`, `Acoustic`, `AudioMasking`, `Cellular`, `Hygiene`, `RadioPerimeter`, `WirelessAudit`) в `LazyModelHandle` поверх `by viewModels`, поэтому выключенный модуль не создаёт ViewModel до включения.
- **`ModuleConfigStore`** хранит переключатели 10 модулей (`PROFILE`, `ACOUSTIC`, `AUDIO_MASKING`, `CELLULAR`, `OPEN_CELL_ID`, `HYGIENE`, `RADIO_PERIMETER`, `WIRELESS_AUDIT`, `MAP_LAYER`, `NETWORK_METADATA`; в сборке `-Psentinel.offline=true` сетевой `OPEN_CELL_ID` скрыт и заблокирован, итого 9 модулей). По умолчанию все доступные модули включены.
- **Обязательное ядро:** `PrivacyViewModel`, `FLAG_SECURE`, PIN-блокировка, `SensitiveClipboard`, `StorageLimitsStore` и зашифрованный журнал всегда активны.
- **Взаимоисключение аудио (ADR-02):** запуск измерения или удержания микрофона останавливает `AudioMaskingViewModel`, а запуск маскирования останавливает захват/удержание микрофона.
- **Сессия и блокировка:** `LockSession` владеет тикетом сессии; `lockInterface()` отменяет активные задачи, останавливает микрофон и маскирование, очищает снимки сот, API-ключи и кэш OpenCellID и отбрасывает запоздалые ответы.

## 4. Сетевой слой (строго opt-in и международные источники)

- В сборке `-Psentinel.offline=true` сетевые вызовы отключены, а разрешение `INTERNET` вырезано из манифеста.
- **Гибридная проверка БС (`CellRemoteClientFactory`, `BeaconDbApi`, `UnwiredLabsApi`):** Retrofit `3.0.0` + OkHttp с отключёнными HTTP-редиректами (`followRedirects = false`, `followSslRedirects = false`), строгими таймаутами `8 s`, `considerIp = false` (BeaconDB) и `address = 0` (Unwired Labs). Запускается только по явному нажатию после локальной проверки в Room; найденные вышки автоматически кэшируются в Room.
- **Отдельная сверка OpenCellID (`OpenCellIdLookup` + `OpenCellIdLimits`):** `HttpsURLConnection` (`GET https://opencellid.org/cell/get`), без редиректов, лимит ответа `64 KiB`, throttle `3 s`, in-memory LRU-кэш до `128` записей с настраиваемым TTL (`5 / 15 / 60 мин / До блокировки`), очищается при блокировке; API-ключ не сохраняется на диск.

## 5. Хранилище и регулируемые лимиты

Все локальные данные хранятся в приватной песочнице приложения с запретом cloud-backup и device-transfer (`allowBackup="false"`, `data_extraction_rules.xml`):

| Механизм / путь | Файл / имя | Владелец | Содержимое и квота |
|---|---|---|---|
| `noBackupFilesDir` (`AtomicFile`) | `sentinel-vault.bin` / `sentinel-vault-pin-session.bin` | `EncryptedVaultStore` / `PinEncryptedVaultStore` | Зашифрованный журнал событий (AES-256-GCM, до 1 000 записей / 2 MiB) |
| `noBackupFilesDir` (`AtomicFile`) | `sentinel-vault-migration*.bin`, `sentinel-vault-destroyed` | `VaultMigrationCoordinator`, `VaultDestructionMarker` | Аутентифицированные манифесты миграции v2/v3 и маркер уничтожения |
| SQLite / Room | `sentinel_cell_towers.db` | `CellTowerDatabase` / `HybridCellRepository` | Кэш базовых станций с уникальным индексом `(mcc, mnc, lac, cid)`; лимит строк CSV-импорта регулируется (`10k / 50k / 200k / Без лимита`), есть ручная очистка |
| `SharedPreferences` (`MODE_PRIVATE`) | `sentinel_lock`, `sentinel_vault_key_wrap` | `AppLockStore`, `VaultKeyManager` | Верификатор PIN (PBKDF2 310k + Keystore HMAC), обёртка DEK, настройки блокировки |
| `SharedPreferences` (`MODE_PRIVATE`) | `sentinel_modules`, `sentinel_appearance`, `sentinel_storage_limits`, `sentinel_acoustic_rules`, `sentinel_cell_baseline` | `ModuleConfigStore`, `MainActivity`, `StorageLimitsStore`, `AcousticViewModel`, `CellularViewModel` | Переключатели модулей, тема, регулируемые и опциональные лимиты/сроки хранения (знакомые БС `64..5000 / Без лимита`, срок `7..365 дн. / Без срока`, кадры водопада `24..192`, TTL OpenCellID `5..60 мин / До блокировки`), правила УЗ-маяков и база знакомых БС |
| `AndroidKeyStore` | `sentinel_vault_aes_gcm_v1`, `sentinel.vault.pin-pepper.v1`, `sentinel.app-lock.hmac.v1` | `AndroidKeyStoreBridge` | Неэкспортируемые ключи AES-256-GCM и HMAC-SHA-256 |

## 6. Проверки и контроль качества

- `./gradlew fastCheck` — `:core:model:test` + `:app:testDebugUnitTest` → `jacocoTestReport` + `jacocoTestCoverageVerification` (минимум 80% строк и 80% ветвей по 8 критичным модулям vault/PIN, фактически **98,0% / 87,6%**) → `lintDebug` (0 ошибок).
- `scripts/run-local-ci.sh [--offline]` — `fastCheck` + `AndroidKeyStoreIntegrationTest` на выделенных AOSP-эмуляторах API 23/34/35.
- `Top25DeviceMatrixTest` + живой прогон 25 профилей устройств на `headless_api34` — проверка всех экранов/разрешений/плотностей (включая 320 dp при шрифте 200%) и `FLAG_SECURE`.
- `python3 -m unittest discover -s tools` — проверка ссылок документации, зависимостей и smoke-инструментов.
