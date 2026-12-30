# Локальная разработка Sentinel

## Синхронизация двух ПК

До правок, коммита и отправки выполни в корне репозитория:

```bash
git fetch --all --prune
git branch -a
git log --all --oneline -n 20
git status -sb
```

Сверь текущую ветку с upstream и проверь свежие коммиты во всех ветках. Если дерево чистое и ветка только отстаёт, выполни `git pull --ff-only`. Если fetch не удался, сверь SHA через GitHub и сообщи об ограничении. При расхождении истории сохрани работу с обоих ПК. Не используй force-push.

После каждого проверенного этапа сделай один атомарный коммит и сразу выполни `git push` в рабочую ветку (`feat/...`, `docs/...`), а `main` и релизные теги пушь только после подтверждения пользователя. Проверь, совпадает ли удалённый SHA с локальным. Перед исчерпанием лимитов сохрани незавершённые изменения отдельным WIP-коммитом, отправь его в рабочую ветку и кратко укажи следующий шаг. Не коммить сборки, кэши, данные AVD, файлы окружения или ключи.

## Семь раз отмерь, один раз отрежь

- До изменения файла найди через `rg` все места использования. Прочитай связанные тесты и контракты интерфейсов, проверь граничные случаи.
- Перед нетривиальной правкой, особенно в криптографии, миграциях и Duress Mode, определи план, точный список затрагиваемых файлов и инварианты, которые нужно сохранить.
- Ограничь изменения задачей. Используй существующие утилиты и оставь соседний код без попутного рефакторинга.

## Подготовка Linux x86_64

Нужны JDK 17, Android SDK и KVM. На EndeavourOS для JDK и ADB используй `sudo pacman -S --needed jdk17-openjdk android-tools`. Для sdkmanager и avdmanager подойдут Android SDK Command-line Tools, в том числе пакет AUR `yay -S --needed android-sdk-cmdline-tools-latest`. Держи компоненты в одном доступном для записи SDK. Для Gradle используй проверенный Wrapper 8.9 из репозитория.

```bash
# На ноутбуке с уже настроенным стендом перед командами можно загрузить его env.sh.
if [[ -f "$HOME/.local/share/sentinel-qa/env.sh" ]]; then
  source "$HOME/.local/share/sentinel-qa/env.sh"
fi
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
./gradlew --version
sdkmanager --version
sdkmanager --sdk_root="$ANDROID_HOME" "platform-tools" "emulator" "platforms;android-35" "build-tools;34.0.0" "system-images;android-34;default;x86_64"
emulator -accel-check
adb devices
```

Для первого запуска нужен интернет. В первый раз подтверди лицензии SDK. Храни AVD на диске со свободным местом для раздела данных и снимков. Не используй маленький tmpfs. Проект ограничивает Gradle 3 ГБ, Kotlin 1 ГБ и параллелизм двумя рабочими процессами.

## Проверки

```bash
./gradlew testDebugUnitTest
./gradlew fastCheck
./gradlew assembleDebug assembleDebugAndroidTest
scripts/run-local-ci.sh

# Перед выпуском установи дополнительные образы и проверь границы диапазона по очереди.
sdkmanager --sdk_root="$ANDROID_HOME" "system-images;android-23;default;x86_64" "system-images;android-35;default;x86_64"
SENTINEL_API=23 scripts/run-local-ci.sh --offline
SENTINEL_API=35 scripts/run-local-ci.sh --offline
```

- `fastCheck` запускает JVM-тесты, затем отчёт JaCoCo, проверку покрытия и Android Lint. Требуются минимум 80% строк и 80% ветвей суммарно для VaultMigrationCoordinator, VaultKeyManager, EncryptedVaultStore, PinEncryptedVaultStore, AppLockStore, VaultDestructionMarker, DuressPinPolicy и Pbkdf2HmacSha256. Проверяй, что обе задачи JaCoCo не пропущены.
- HTML и XML лежат в `app/build/reports/jacoco/debug/`, результаты тестов в `app/build/reports/tests/testDebugUnitTest/` и `app/build/reports/androidTests/connected/`. Не считай старый отчёт доказательством нового прогона.
- Для полного прогона отключи другие устройства ADB. Скрипт сначала выполняет fastCheck. Затем он создаёт при необходимости и запускает выделенный AOSP AVD `headless_api34` на порту 5584 с 2048 МБ и 2 vCPU. После готовности Android запускается `connectedDebugAndroidTest` с фильтром AndroidKeyStoreIntegrationTest. При выходе скрипт останавливает собственный эмулятор. Переменная `SENTINEL_API` выбирает API 23, 34 или 35. Каждая версия использует отдельный AVD и лог `build/headless_api<API>.*`.
- После успешного первого прогона используй `./gradlew --offline fastCheck` и `scripts/run-local-ci.sh --offline`. Gradle кэширует обе версии библиотек Android для Robolectric. Установи образ заранее.
- `python3 -m unittest discover -s tools` проверяет вспомогательные инструменты. Для проверки скрипта используй `shellcheck scripts/run-local-ci.sh`.

## Граница тестов

В `app/src/test` проверяй PIN, манифесты v2/v3, миграцию, повреждения и восстановление с Robolectric API 34. Используй отдельный SoftwareKeys для каждого теста и тот же экземпляр при моделировании перезапуска. Не встраивай программные ключи в приложение и не подменяй криптографические операции.

В `app/src/androidTest` проверяй реальный провайдер AndroidKeyStore. Используй только выделенные тестовые устройства, поскольку тесты удаляют ключи и настройки приложения. Перед выпуском проверь также API 23 и 35. Эмулятор не подтверждает аппаратную защиту TEE или StrongBox. Аппаратные тесты аудио находятся в `app/src/deviceTest` и включены в инструментальный APK для полной матрицы. Обычный `./gradlew connectedDebugAndroidTest` без фильтра запускает и их.

## Project Context
- Read `ARCHITECTURE_MAP.md` first to understand existing packages, DI, and UI components.
- Strictly follow existing conventions and reuse existing UI components/theme instead of creating duplicates.
- Приоритет скиллов: для проверки на устройстве, скриншотов документации и релизов используй проектные `.agents/skills/sentinel-*` (`sentinel-device-e2e`, `sentinel-docs-screenshots`, `sentinel-release`). Не активируй конфликтующие глобальные скиллы (`android_ui_verification`, `droidxray-debug`, `testing-setup` с Hilt/Dropshots, `agp-9-upgrade`, `r8-analyzer`) без явного запроса пользователя; при редактировании документации используй только правила простого языка и удаления AI-штампов без маркетингового FOMO и выдуманных метрик.

## Build & Verification
- Fast check: `./gradlew compileDebugKotlin`
- Ignore folders: `**/build/**`, `.gradle/**`, `.idea/**`

## Delegation Policy (Codex -> agy)
- Codex acts as Tech Lead: designs state/logic, edits ViewModels/Repositories, and reviews final diffs.
- Delegate to `agy` (via `agy-worker`): Compose screens, updating existing UI, `@Preview`, `strings.xml`, and boilerplate tests.
- Always pass exact file paths to `agy` and forbid touching unrelated existing files.

## Приватность репозитория и гигиена Git (Zero-PII)
- Никогда не записывай и не коммить модель/серийный номер устройства, локальный логин/пути домашнего каталога, личный email, IP/MAC/SSID, реальные GPS-координаты, реальные Cell ID или API-ключи в код, документацию, скриншоты, ответы и сообщения коммитов.
- Не упоминай сторонние пентест-дистрибутивы и хакерские дистрибутивы (и их названия) в коде, документации и коммитах.
- Для коммитов используй GitHub noreply-идентичность репозитория (не личную почту). Лицензия проекта — строго `The Unlicense`.
- Никогда не пушь отчёты/артефакты бенчмарков (сравнительных и эмуляторных), временные AI-чекпоинты и локальные заметки с запретом отправки в удалённый репозиторий — сохраняй такие материалы только локально (на отдельной локальной ветке без upstream, например `local/...`, и/или в именованном `git stash`), оставляя `main` чистой и синхронизированной с `origin/main`.
- Крупные пакеты фич и обновления документации веди в отдельных ветках (`feat/...`, `docs/...`); проверяй пользовательские изменения на подключённом устройстве (если оно доступно) и не торопись пушить в `main` или публиковать релиз без подтверждения пользователя.
- Двуязычная документация: основной язык — русский (`README.md`, `docs/*.md`), английские зеркала — строго `*.en.md` (`README.en.md`, `docs/*.en.md`), без дубликатов `*.ru.md`. Держи `README.md` / `README.en.md` краткими и живыми (без канцелярита, AI-штампов и неуместных формулировок), а кириллицу в URL бейджей `shields.io` всегда percent-кодируй по RFC 3986 для корректного рендера через GitHub Camo.
- Не печатай и не коммить содержимое `signing.env`, пароли, токены или файлы хранилищ ключей подписи. Заголовки GitHub Releases оформляй чисто: `Sentinel <version>` (без `Android` и префикса `v` в заголовке; git-тег остаётся `v<version>`), артефакты именуй по версии приложения: `sentinel-<version>.apk` (Full, совместимость с `docs/obtainium.json`) и `sentinel-offline-<version>.apk` (Offline), при обновлении версии обновляй `fastlane/metadata/android/{ru-RU,en-US}/changelogs/<versionCode>.txt`. Не публикуй релизы и теги без явного запроса пользователя.
- Не начинай следующий крупный этап роадмапы (например, `0.5` и повышение `versionName`/`versionCode`), пока пользователь явно об этом не попросит. Не фабрикуй проверки на непроверенном железе или версиях API.

## Архитектура Kotlin, UX-инварианты и неприкосновенность тестов
- 100% Kotlin: новую бизнес-логику, DSP/аудиоматематику и тесты пиши на Kotlin. Новую чистую логику держи в `:core:model` без `android.*`/`Context`; внутри аудиоциклов переиспользуй `ShortArray`/`FloatArray` без лишних аллокаций; вызовы Android SDK оборачивай в интерфейсы.
- Не добавляй новые тестовые скрипты на `.py` или `.sh`; при доработке покрытых ими областей переноси проверки на быстрые JVM-тесты Kotlin (JUnit + MockK + Turbine).
- Принцип Zero-Trust по умолчанию: не доверяй автоматически произвольным Wi-Fi сетям, базовым станциям или внешнему окружению без явного выбора пользователя.
- Лимиты, таймауты, кулдауны, фильтры ложных ВЧ-наводок, источник микрофона (`UNPROCESSED` / `MIC_BOOSTED` / `VOICE_RECOGNITION`) и уведомления триггеров должны оставаться настраиваемыми и отключаемыми пользователем. Кулдаун сработавшего триггера должен отсчитываться **после окончания** аудиореакции (`restartCooldown = true`); фоновый УЗ-детектор обязан учитывать `beacon_rules` без дискового I/O в аудиоцикле и сохранять zero-permission детектор перехвата микрофона (`isClientSilenced` на API 29+); все 3 фоновых триггера (`trigger_us`, `trigger_peak`, `trigger`) держи в `SettingsCategory.MONITORING_AND_TRIGGERS`.
- Фоновые детекторы/триггеры по умолчанию должны использовать неинвазивную реакцию (`NOTIFY_ONLY`) и не имеют права перехватывать активный передний экран Sentinel (например, открывать системные настройки авиарежима), пока пользователь явно не включил такой режим.
- Сохранность данных и навигация: не выполняй `adb uninstall dev.sentinel.android` на подключённом телефоне без явного разрешения пользователя (предпочитай in-place обновление `adb install -r` с той же подписью); хранение API-ключей должно оставаться fail-safe при сбоях Keystore и совместимым с `.skeys`-бэкапом; держи действие **«Отключить / удалить PIN»** сразу под **«Сменить PIN»** (включая PIN-связанный журнал через crash-safe `EventLogger.unbindPinJournalToKeystore` с побайтовой проверкой чтения, не ослабляя `AppLockStore.canDisable()`/`disablePin()`); глубокие экраны и диалоги должны перехватывать системную кнопку «Назад» (`BackHandler`) вместо выхода из приложения.
- UI-инварианты и карточки: не показывай технический жаргон вроде `FLAG_SECURE` в видимых подписях интерфейса (сам флаг окна остаётся включён в `MainActivity`); версию приложения всегда бери динамически из `BuildConfig`; новые карточки вкладок интегрируй через `ReorderableCardSlot` + `CardOrderConfig` (перемещение, сворачивание `▴/▾` и авто-раскрытие при навигации); длинную диагностику атрибуции (разбор УЗ-маяка, причины риска БС, список приложений с `RECORD_AUDIO`) прячь под сворачиваемые спойлеры (`▼/▲`) без добавления `QUERY_ALL_PACKAGES`; пользовательские фильтры и настройки вида сохраняй между перезапусками; очищай поисковые запросы вкладок при блокировке приложения, а кнопкой сброса очищай и фильтры категорий, и текстовый поиск.
- Карта БС и GPS-free инварианты: трекинг, триангуляция, сохранение фейк-БС и автоподгрузка соседних вышек (`autoLoadNearbyAreaTowers`, с порогом смещения и принудительным `false` в Offline-сборке) не должны зависеть от спутников GPS; при выключенной системной геолокации Android (`location_mode = 0`, когда ОС обнуляет `getAllCellInfo()`) показывай явный баннер с переходом в настройки и автообновлением в `ON_RESUME`. Оценочные PCI-маркеры радара (`isEstimatedNeighbor = true`) не перехватывают начальный фокус реальной БС (`MapInitialFocusMode.resolveFocusPin`) и не попадают в счётчик подтверждённых опасных БС (`dangerousPins`), а пассивные слабые 2G-соседи (`< -55 dBm`) остаются `SAFE_VERIFIED`. В авто-чёрном списке всегда используй константы `CellBlacklistEvaluator.RULE_*` (без «сырых» строк) и при автолечении снимай только устаревший `RULE_NOT_FOUND`, не трогая ручные записи и RF-аномалии.
- Состояние Compose, поворот и IME: сохраняй активную вкладку, подкатегорию настроек, поисковые запросы и флаг стартового диалога через `rememberSaveable` (в `TabSearchBar` игнорируй чисто пробельный ввод); `navigateTo(tab, section)` остаётся на запрошенной вкладке, если `section` уже есть на ней, и только затем проверяет `CardOrderConfig.CROSS_TAB_POOL`; скрывай `bottomBar` при открытой клавиатуре (`WindowInsets.ime`) и держи шапку карты компактной в Landscape, чтобы Canvas оставался пригодным к взаимодействию.
- Сеть, разрешения и Release-проверка: сотовые детекторы обязаны работать на Dual-SIM (включая активную SIM во 2-м слоте при включённом Wi-Fi) без добавления `READ_PHONE_STATE`; не добавляй лишние Android-разрешения (`VIBRATE`, `READ_MEDIA_AUDIO` и т.п.), предпочитай zero-permission API (Compose `LocalHapticFeedback`, SAF); после нетривиальных правок запускай `fastCheck` и `assembleRelease` последовательно (не одной командой Gradle) и держи `app/src/main/baseline-prof.txt` без устаревших классов (`L...;` без `HSP`). При одновременно подключённых телефоне и эмуляторе всегда указывай `-s emulator-5584` для отладочных и Keystore-тестов.
- Неприкосновенность тестов: запрещено ослаблять, пропускать или удалять тесты ради «зелёного» прогона. Сохраняй `FLAG_SECURE`, AES-256-GCM хранилище, fail-closed инварианты Duress Mode и порог JaCoCo >= 80% строк и >= 80% ветвей в `fastCheck`.
