# Changelog / История изменений

Все официальные релизы и подписанные APK (`sentinel-<version>.apk`, `sentinel-offline-<version>.apk`, `SHA256SUMS.txt`) доступны на [GitHub Releases](https://github.com/fghjkl567/sentinel-android/releases).

---

## 0.2.9 (`versionCode 11`)

### RU
- **Интерактивная карта БС и карточка-инспектор вышки (`MapLayerScreen`):** плавное перетаскивание карты, масштабирование щипком (`pinch-to-zoom`), кнопка быстрого сброса `⌖ Центр` и нажатие на любой маркер для открытия карточки вышки (статус, подпись, координаты, точность, дистанция по формуле гаверсинусов и открытие во внешней карте).
- **Приоритет реальной вышки и умная автоподгрузка района без GPS:** `MapInitialFocusMode.resolveFocusPin` фокусирует карту на реальных вышках (`!isEstimatedNeighbor`) вместо оценочных PCI-меток радара; добавлена настраиваемая опция `autoLoadNearbyAreaTowers` (порог смещения `>= 1.2 км`, в `offline`-сборке принудительно отключена).
- **Сохранение состояния при повороте и компактный Landscape:** активная вкладка, подкатегория настроек, поисковые запросы и флаг стартового диалога сохраняются через `rememberSaveable`; в альбомной ориентации шапка карты сжимается в одну строку с встроенным чипом «Поиск», освобождая рабочую высоту холста.
- **Исправления навигации, клавиатуры (IME) и сетевых ресурсов:** исправлен переход по субвкладке `Карта` внутри `Сети` (больше не перебрасывает на `Обзор`), нижняя панель навигации скрывается при открытой клавиатуре (`WindowInsets.ime`), `TabSearchBar` игнорирует чисто пробельный ввод, в Настройках добавлен визуальный индикатор горизонтального скролла чипов `›`, а в `MapTileLoader` закрывается `conn.errorStream` при ошибках HTTP.

### EN
- **Interactive BS Map & Tower Inspector Card (`MapLayerScreen`):** smooth pan gestures, pinch-to-zoom, one-tap `Center` reset button, and tap-to-inspect pin hit-testing opening a detailed tower card (status badge, label, coordinates, accuracy, haversine distance, and external map link).
- **Real-Tower Focus Priority & Distance-Gated GPS-Free Area Preload:** `MapInitialFocusMode.resolveFocusPin` prioritizes real base stations (`!isEstimatedNeighbor`) over estimated PCI radar rings; added configurable `autoLoadNearbyAreaTowers` triggered on `>= 1.2 km` movement (forced `false` in Offline builds).
- **Rotation State Preservation & Compact Landscape Map:** active tab, Settings subcategory, tab search queries, and startup prompt dismissal persist across screen rotation via `rememberSaveable`; Landscape collapses the Map header into a single compact row with an inline Search chip for a much taller interactive viewport.
- **Navigation, IME & Resource-Cleanup Fixes:** fixed `Map` subtab navigation staying on Network instead of redirecting to Overview, hid `bottomBar` while IME is open (`WindowInsets.ime`), guarded `TabSearchBar` against whitespace-only input, added a `›` scroll cue on Settings category chips, and closed `conn.errorStream` on non-200 HTTP responses in `MapTileLoader`.

---

## 0.2.8 (`versionCode 10`)

### RU
- **Загрузка реальных БС в радиусе ~1.7 км без GPS (`OpenCellID cell/getInArea`):** кнопка «Загрузить БС вокруг (~1.7 км, без GPS)» на карте запрашивает до 50 окрестных вышек вокруг опорной координаты текущей БС или базы Room, сохраняет их локально в Room DB и сразу выводит на карту для офлайн-просмотра и триангуляции (в `offline`-сборке отключено).
- **Радар живых PCI-соседей модема на карте (`CellNeighborRadar`):** соседние LTE/5G/WCDMA соты, для которых модем Android отдаёт только `PCI/PSC + dBm` без глобального `CID/TAC`, отображаются пунктирными радарными метками вокруг активной вышки с отдельным счётчиком и поддержкой `PCI` в списке вышек рядом.
- **Явная диагностика системного ограничения Android на карте:** если выключен системный тумблер «Местоположение» (из-за чего ОС скрывает `TelephonyManager.getAllCellInfo()` даже без GPS), предупреждение и кнопка перехода в настройки «Местоположения» показываются прямо над картой с авто-обновлением сот после возврата.
- **Автоснятие устаревшего авто-ЧС и чистота списка опасных БС:** автоматические записи ЧС, добавленные только из-за временного промаха провайдера (`BL_NOT_FOUND_IN_PROVIDERS`, не вручную и без RF-аномалий), автоматически снимаются при последующем подтверждении вышки в Room / OpenCellID / BeaconDB / Unwired Labs; пассивные GSM-соседи без аномально сильного сигнала (`< -55 dBm`) не попадают в список фейковых/опасных БС.

### EN
- **GPS-Free Nearby Area Tower Loader (~1.7 km via `OpenCellID cell/getInArea`):** a one-tap button on the Map tab fetches up to 50 real surrounding base stations around the serving/Room reference coordinates (zero GPS required), stores them in the local Room DB, and plots them immediately for offline map browsing and triangulation (disabled in the Offline flavor).
- **Live PCI-Only Neighbor Radar (`CellNeighborRadar`):** neighbor LTE/5G/WCDMA cells reported by Android modems with only `PCI/PSC + dBm` (no global `CID/TAC`) now appear as distinctive dashed radar markers around the active tower with a dedicated count and `PCI` visibility in the nearby towers list.
- **Top-of-Map Android Location-Gate Banner:** when Android's system Location toggle is off (causing Android 10+ to return empty `getAllCellInfo()` even without GPS), a concise warning banner and quick settings button appear directly above the map viewport and auto-refresh cells upon return.
- **Stale Provider-Miss Blacklist Auto-Heal & Cleaner Danger List:** non-manual auto-blacklist entries caused solely by a transient `BL_NOT_FOUND_IN_PROVIDERS` miss automatically clear once the tower is verified in Room / OpenCellID / BeaconDB / Unwired Labs; passive low-signal GSM neighbors no longer inflate the suspicious/fake BS list.

---

## 0.2.7 (`versionCode 9`)

### RU
- **Автосканирование БС рядом и трекинг переподключений (handover):** настраиваемый интервал (`10–300 с`, пресеты `15с / 30с / 60с / 120с`) и мгновенная проверка новых активной и соседних БС при смене вышки в фоне и на переднем плане с записью подтверждённых вышек в Room, а подозрительных/ЧС — в зашифрованный чёрный список.
- **Карта без зависимости от GPS и сохранение всех фейковых БС:** приоритет позиционирования переведён на офлайн-триангуляцию по БС → сотовую сеть → Room (`preferGps = false` по умолчанию); координаты обнаружения сохраняются в формате `B2` для каждой записи ЧС, совпадающие точки разводятся веером, а прямо на «Карте» добавлены статус автоскана, кнопка «Настройки БС» и сворачиваемый список всех видимых вышек со статусами.
- **Надёжное сохранение настроек уведомлений:** `AutoTriggerPlan` и автоматическое переключение профилей больше не сбрасывают пользовательские переключатели уведомлений, камер/БС и режим всплывающего баннера (`alertPopupMode`).
- **Android 15 edge-to-edge, Predictive Back и полировка UI:** корректные системные отступы и `imePadding`, `android:enableOnBackInvokedCallback="true"`, вынос длинных статус-бейджей под заголовок в `CardHeadingRow`, компактная кнопка очистки и лимит 128 символов в `TabSearchBar`.
- **Безопасность, анти-ANR и устойчивость БД:** жёсткие таймауты и очистка TUN в `LocalDnsVpnService`, запрет HTTP и редиректов в `MapTileLoader`, неэкспортируемая `MainActivity`, `RECEIVER_NOT_EXPORTED`, `AsyncApiKeyStore`, потокобезопасный синглтон `CellTowerDatabase`, перехват ошибок SQLite в `HybridCellRepository` и вынос тяжёлого старта и Duress-очистки с главного потока.

### EN
- **Configurable Nearby BS Auto-Scan & Handover Tracking:** configurable periodic interval (`10–300 s`, presets `15s / 30s / 60s / 120s`) and immediate verification of new serving/neighbor towers on handover in both foreground and background service, caching confirmed towers in Room and suspicious/blacklisted towers in encrypted storage.
- **GPS-Free Map & Multi-Fake-BS Persistence:** cell-first positioning defaults to offline RSSI triangulation → cellular/network → Room (`preferGps = false` by default); every blacklisted BS persists sighting coordinates (`B2` format), co-located markers fan out cleanly, and the Map tab now displays live auto-scan telemetry, a direct BS settings shortcut, and a collapsible list of all visible nearby towers with statuses.
- **Reliable Notification Preferences:** `AutoTriggerPlan` and automatic environment profile switches preserve user-configured notification switches, camera/cell alert flags, and `alertPopupMode`.
- **Android 15 Edge-to-Edge, Predictive Back & UI Polish:** proper system bar and IME insets, `android:enableOnBackInvokedCallback="true"`, two-row `CardHeadingRow` layout preventing vertical title squeeze, and compact `TabSearchBar` clear button with 128-char cap.
- **Security, ANR & DB Resilience Hardening:** bounded DNS-VPN timeouts and TUN cleanup, HTTPS-only no-redirect map tile downloads, non-exported `MainActivity`, `RECEIVER_NOT_EXPORTED`, `AsyncApiKeyStore`, singleton `CellTowerDatabase`, Room exception guards in `HybridCellRepository`, and off-main-thread startup/Duress/key I/O.

---

## 0.2.6 (`versionCode 8`)

### RU
- **Идентификация УЗ-маяков со спойлером (`UltrasonicBeaconIdentifier`):** вероятная классификация семейства сигнала (`SilverPush / FSK`, `Shopkick / 19.6+ кГц`, `ТВ/медиа-метка 17.5–18.4 кГц`, `Nearby / сопряжение`, `бытовая наводка БП/экрана`) и раскрываемый спойлер с параметрами (пиковая частота, SNR, дрейф Δf, правило `beacon_rules` и честная граница сигнатурной оценки).
- **Разбор подозрительных и опасных БС со спойлером (`CellTowerVerdictAnalyzer`):** компактная карточка вердикта (*Норма / Внимание / Подозрительно / Опасно · паттерн кэтчера или ЧС*) со спойлером *«Почему БС так оценена?»* и персональными спойлерами *«Почему подозрительна / опасна?»* прямо внутри карточек проблемных вышек.
- **«Кто занимает микрофон» без новых разрешений (`MicOccupancyAnalyzer`):** отображение типа активной аудиосессии (`VOICE_COMMUNICATION`, `VOICE_RECOGNITION`, `MIC`, `CAMCORDER`), спойлер установленных приложений с выданным `RECORD_AUDIO` (с кнопкой *«Права»*) и 1-тап переход в системный **Privacy Dashboard Android** на вкладках «Гигиена устройства» и «Звук».
- **Отключение / удаление PIN в один поток:** кнопка **«Отключить / удалить PIN»** вынесена прямо под **«Сменить PIN»** и работает даже при журнале под PIN — `EventLogger.unbindPinJournalToKeystore` безопасно перешифровывает записи обратно на Android Keystore с контрольным чтением до удаления PIN и вторичных кодов (Гостевой / Duress).
- **Документация и скриншоты:** полностью обновлённые `README.md` / `README.en.md`, архитектурные и security-документы, унификация `*.md` (RU) / `*.en.md` (EN) и 18 свежих двуязычных Zero-PII скриншотов.

### EN
- **Ultrasonic Beacon Attribution with Spoiler (`UltrasonicBeaconIdentifier`):** probable family classification (`SilverPush / FSK`, `Shopkick / 19.6+ kHz`, `TV/media watermark 17.5–18.4 kHz`, `Nearby pairing`, `PSU/display hum`) plus a collapsible technical breakdown (peak frequency, SNR, drift Δf, matched `beacon_rules`, and honest signature-based boundary).
- **Suspicious & Dangerous Cell-Tower Verdict Spoilers (`CellTowerVerdictAnalyzer`):** concise serving-cell verdict card (*Normal / Watch / Suspicious / Dangerous · catcher or blacklist pattern*) with a collapsible factor breakdown plus per-tower *Why suspicious / dangerous?* spoilers inside flagged tower rows.
- **Active Microphone Occupant Watch (Zero Extra Permissions, `MicOccupancyAnalyzer`):** reports active Android capture source type (`VOICE_COMMUNICATION`, `VOICE_RECOGNITION`, `MIC`, `CAMCORDER`), lists apps holding granted `RECORD_AUDIO` inside a collapsible spoiler (with 1-tap *Perms* shortcut), and links directly to Android **Privacy Dashboard** from Device Hygiene and Audio.
- **Disable / Remove PIN Anywhere:** **Disable / remove PIN** now sits directly under **Change PIN** even for PIN-bound journals — `EventLogger.unbindPinJournalToKeystore` safely re-encrypts entries back to Android Keystore with read-back verification before removing PIN and secondary Guest/Duress verifiers.
- **Documentation & Screenshots:** refreshed `README.md` / `README.en.md`, synced architecture/security/release docs, unified `*.md` (RU) / `*.en.md` (EN) naming, and 18 fresh bilingual Zero-PII screenshots.

---

## 0.2.5 (`versionCode 7`)

### RU
- **3-полосная автокалибровка триггеров в Авто-профиле:** zero-allocation замер трёх независимых полос шума (общий широкополосный фон → Пик, `300–2500 Гц` → Лай, ВЧ-пол `17.5–21.5 кГц` + разброс IQR → УЗ-пик/SNR) + интерактивный **Мастер калибровки комнаты (10 с)** в Настройках.
- **Анти-спам автоподстройка порогов:** отключаемый плавный подъём (`+2..+8 дБ`) при серии ложняков с возвратом в тишине и мгновенным сбросом при подтверждённой угрозе.
- **Zero-Trust Wi-Fi по умолчанию:** Sentinel не доверяет ни одной сети Wi-Fi без явного отключения режима и держит строгий ЧС БС (1 пропуск).
- **Усиленный фильтр ВЧ-наводок БП и дисплеев:** модальная проверка несущей (`n >= 4`, минимум 2 кадра вне несущей) с иммунитетом к одиночным глитчам и fade-in, удержанием неопределённых кадров и надёжным детектированием медленных FSK-маяков.
- **Оптимизация производительности, батареи и UX:** отдельный высокочастотный поток `latestSampleFlow` с адаптивным троттлингом по активной вкладке (**в 22 раза меньше лишних перерисовок Compose**), zero-allocation кэш настроек через listener в `SentinelMonitorService`, компактный аккордеон **«Профили и автозащита»** и унифицированное именование артефактов (`sentinel-<version>.apk` / `sentinel-offline-<version>.apk`).

### EN
- **3-Band Per-Trigger Auto-Calibration in Auto-Profile:** zero-allocation measurement across three independent noise bands (broadband → Peak, `300–2500 Hz` → Bark, `17.5–21.5 kHz` HF floor + IQR spread → Ultrasonic peak/SNR) plus an interactive **10-second Room Calibration Wizard** in Settings.
- **Toggleable Anti-Spam Threshold Auto-Lift:** smoothly raises thresholds (`+2..+8 dB`) during false-trigger bursts, decays back in quiet periods and resets immediately on confirmed threats.
- **Zero-Trust Wi-Fi Enabled by Default:** never implicitly trusts any Wi-Fi network and keeps strict cellular blacklisting (1 miss), while remaining user-configurable.
- **Hardened PSU/Display Hum Filter:** zero-allocation modal carrier cluster check (`n >= 4`, at least 2 off-carrier frames) immune to single-frame glitches and fade-in SNR ramps, holding undetermined frames while reliably detecting slow-symbol FSK beacons.
- **Performance, Battery & UX Optimization:** split high-frequency telemetry into `latestSampleFlow` with tab-gated throttling (**22x fewer idle Compose redraws**), zero-allocation cached monitor config via change listener in `SentinelMonitorService`, compact collapsible **Profiles & Auto-Protection** accordion and versioned release filenames (`sentinel-<version>.apk` / `sentinel-offline-<version>.apk`).

---

## 0.2.4 (`versionCode 6`)

### RU
- **Фоновый Авто-профиль без ложных переключений:** лёгкий цикл оценки внутри `SentinelMonitorService` с синхронизацией в UI; проверка строго подключённой точки доступа (`ConnectedWifiInspector`) и 15-минутное скользящее окно смены БС (`CellTimelineWindowCounter`).
- **Умный тюнинг триггеров:** широкополосный белый шум по умолчанию для подавления УЗ, гибкая политика триггера лая (`Только на улице` / `Всегда ВКЛ` / `Всегда ВЫКЛ`), замок ручных параметров реакции, настраиваемые ночные часы и 1-тап пауза Авто на 1 час.
- **Доверенные Wi-Fi зоны (Zero-PII):** локальный SHA-256 хэш активной сети без хранения SSID/BSSID.
- **Кнопка «Тихо / Вкл Щит» в шторке уведомлений** и **1-тап игнор помехи комнаты (±150 Гц, `beacon_rules`)** с управлением списком правил на вкладке «Звук».
- **Самотест триггеров (Dry-Run)** в памяти (FSK-маяк, фильтр БП, лай + проверка разрешений, `isClientSilenced` и Doze) и **зашифрованный бэкап профилей (`.sprofile`)** через SAF (`PBKDF2-HMAC-SHA256` 310k + `AES-256-GCM`).

### EN
- **Background Auto-Profile & Hysteresis Fixes:** lightweight background evaluation inside `SentinelMonitorService` synced to UI; strictly checks the connected AP (`ConnectedWifiInspector`) and uses a 15-minute sliding cell-handover window (`CellTimelineWindowCounter`).
- **Smarter Auto-Profile Controls:** broadband white noise default for ultrasonic masking, configurable dog-bark policy, manual reaction tuning lock, customizable night hours and 1-tap 1-hour Auto pause.
- **Zero-PII Trusted Wi-Fi Zones:** stores only a local SHA-256 fingerprint without plaintext SSID/BSSID.
- **Notification-Shade Quiet / Shield Toggle** and **1-tap Room Interference Ignore Rules (±150 Hz, `beacon_rules`)** with per-rule removal on Audio.
- **Built-In Trigger Self-Test (Dry-Run)** and **encrypted `.sprofile` backup** via Android SAF (`PBKDF2-HMAC-SHA256` 310k + `AES-256-GCM`).

---

## 0.2.3 (`versionCode 5`)

### RU
- Zero-permission оповещение о перехвате/заглушении микрофона другой программой (`AudioRecordingConfiguration.isClientSilenced` на Android 10+).
- Настраиваемый источник микрофона (`UNPROCESSED` / `MIC_BOOSTED` / `VOICE_RECOGNITION`) и перенос карточки триггера лая в единый блок **Настройки → Мониторинг и триггеры**.
- Кулдаун триггеров отсчитывается строго **после окончания** аудиореакции (`restartCooldown = true`), а фоновый УЗ-детектор учитывает `beacon_rules` без дискового I/O в аудиоцикле.

### EN
- Zero-permission microphone-silencing alert (`AudioRecordingConfiguration.isClientSilenced` on Android 10+).
- Selectable microphone source (`UNPROCESSED` / `MIC_BOOSTED` / `VOICE_RECOGNITION`) and unified placement of all three background triggers under **Settings → Monitoring & Triggers**.
- Trigger cooldowns now start strictly **after** audio masking completes (`restartCooldown = true`), and background ultrasonic detection applies `beacon_rules` with zero disk I/O in the audio loop.

---

## 0.2.2 (`versionCode 4`)

### RU
- Сворачивание карточек (`▴/▾`) с авто-раскрытием при навигации и текстовый поиск по карточкам на каждой вкладке (с автоочисткой при блокировке).
- Реорганизация раздела «Настройки» по логическим категориям, выбор стартового режима карты (общая карта / последняя БС / последняя ЧС БС) и запоминание фильтров журнала.
- Убран технический жаргон `FLAG_SECURE` из видимых подписей интерфейса (сама защита окна осталась включённой).

### EN
- Collapsible cards (`▴/▾`) with auto-expand on navigation and per-tab text search (auto-cleared on app lock).
- Reorganized Settings by logical categories, configurable map launch focus (full map / last cell / last blacklisted cell) and persisted journal filters.
- Removed internal `FLAG_SECURE` jargon from user-visible labels while keeping window capture protection enabled.

---

## 0.2.1 (`versionCode 3`)

### RU
- Динамическое отображение версии приложения из `BuildConfig` в интерфейсе и полировка форматирования релизов.
- Улучшения стабильности фонового мониторинга и акустического водопада маскировки.

### EN
- Dynamic in-app version display from `BuildConfig` and release metadata polish.
- Stability improvements for background monitoring and the masking spectrogram waterfall.

---

## 0.2.0 (`versionCode 2`)

### RU
- Авто-профиль с автоматической подстройкой триггеров и профилями среды, 3 стиля шапки «Обзора» и цветная история спектрограммы, фиксирующая моменты активной маскировки.
- Zero-permission фильтр системных/app-уведомлений, звонков и медиа телефона с защитной паузой эха.
- Dual-SIM диагностика (включая 2-й слот при Wi-Fi), мини-карты в деталях журнала, `.skeys`-бэкап API-ключей, USB / Anti-Tamper / µT-радар и ART Baseline Profile.
- Выпуск парных сборок: `sentinel-<version>.apk` (Full) и `sentinel-offline-<version>.apk` (Offline без `INTERNET`).

### EN
- Auto-Profile with adaptive trigger tuning, 3 Overview header styles and a color-coded masking waterfall recorded in the journal.
- Zero-permission phone notification, call and media audio filter with configurable echo guard pause.
- Dual-SIM support while on Wi-Fi, journal detail mini-maps, encrypted `.skeys` API-key backup, USB / Anti-Tamper / µT radar and ART Baseline Profile.
- Dual release flavors: `sentinel-<version>.apk` (Full) and `sentinel-offline-<version>.apk` (zero-`INTERNET` Offline).

---

## 0.1.0 (`versionCode 1`)

Подробное описание первого релиза: [docs/releases/v0.1.0.md](./releases/v0.1.0.md).

### RU
- **Акустика и защита:** Pure Kotlin FFT-спектроанализатор, раздельные триггеры УЗ-маяков (18–22 кГц) и лая, оценка АЧХ микрофонного тракта, сервис локального маскирования `AudioMaskingService` (`mediaPlayback`) и безопасный дефолт `NOTIFY_ONLY`.
- **Сотовая сеть и радиопериметр:** оценка шифрования (`A5/0–A5/4`), offline-first проверка БС (Room + зашифрованный кэш + `BeaconDB` → `Unwired Labs` / `OpenCellID`), эвристики `2G`/`3G`-даунгрейда, карта БС и 4 профиля радиопериметра.
- **Криптография, PIN, Duress & Guest Mode:** `AES-256-GCM` + `AndroidKeyStore`, `PBKDF2-HMAC-SHA256` (310 000 итераций), fail-closed Duress Mode, гостевой PIN и `allowBackup=false`.

### EN
- **Acoustic Diagnostics & Protection:** Pure Kotlin FFT spectrum analyzer, separate hardware-gated ultrasonic beacon (18–22 kHz) and bark triggers, microphone response evaluation, `AudioMaskingService` (`mediaPlayback`) and non-intrusive `NOTIFY_ONLY` defaults.
- **Cellular Security & Radio Perimeter:** mobile-network ciphering assessment (`A5/0–A5/4`), offline-first hybrid cell verification (Room + encrypted cache + `BeaconDB` → `Unwired Labs` / `OpenCellID`), 2G/3G downgrade heuristics, cell tower map and 4 Radio Perimeter profiles.
- **Cryptography, PIN, Duress & Guest Mode:** `AES-256-GCM` + `AndroidKeyStore`, `PBKDF2-HMAC-SHA256` (310,000 iterations), fail-closed Duress Mode, Guest PIN and `allowBackup=false`.
