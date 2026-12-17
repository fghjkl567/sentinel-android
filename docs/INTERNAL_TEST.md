# Internal test / Закрытое тестирование — 0.1.0 (1)

## RU

Контрольная точка: `d2ab427` — CI [50133043781](https://github.com/fghjkl567/sentinel-android/actions/runs/50133043781), установка, профиль, разрешения и локальный запрос сот на эмуляторах API 23/29; 43 инструментальных теста на API 29. Физические устройства не проверены.

Ветка `dev/0.2-diagnostics` добавляет порог RMS (−60…−10 dBFS, шаг 5 дБ), максимум за сеанс и счётчик пересечений с гистерезисом 3 дБ. Порог задаётся до старта; новый сеанс или изменение порога очищает предыдущие показания. При PIN-блокировке захват отменяется и акустические показания очищаются. Сырые данные и пересечения порога не записываются на диск. Дополнительно проверяйте повторный старт после остановки, блокировку во время захвата и реальное измерение на тестовом устройстве. Статус новой ветки смотрите отдельно в CI.

Только для закрытого тестирования. Android 6.0+ (minSdk 23), без root. APK подписан отладочным ключом, не ключом production. Скачайте APK из Android CI для этой ветки, распакуйте ZIP и установите через `adb install app-debug.apk` либо штатный установщик Android. Если подпись установленной версии отличается, не удаляйте приложение с нужными данными: используйте отдельное тестовое устройство/профиль.

Для проверки: запустить приложение, открыть подробный профиль устройства, обновить его; прокрутить до акустики, сотовых сведений и разрешений. В акустике отдельно выдать разрешение, запустить/остановить измерение. Сотовые сведения требуют точной геолокации и зависят от модема. OpenCellID не нужен для базовой проверки.

Журнал зашифрован AES-256-GCM с ключом Android Keystore; PIN защищает только вход в интерфейс и пока не связан с ключом журнала. PIN-миграция и Duress не включены. Не используйте сборку для чувствительных данных. Нет гарантии обнаружения слежки или ультразвука.

Проверки: unit, Lint и сборка в Android CI; smoke-тест устанавливает именно загруженный CI APK на чистые эмуляторы API 23 и 29. Проверяется состояние разрешения микрофона до и после выдачи через ADB, а также завершение локального запроса сотовых сведений. Это не проверка системного диалога разрешений, реального модема или записи звука. Статус и SHA-256 APK смотрите в соответствующем запуске Actions; наличие теста не означает, что он прошёл. Физические устройства не проверены.

## EN

Baseline: `d2ab427` — CI [50133043781](https://github.com/fghjkl567/sentinel-android/actions/runs/50133043781), installation, profile, permission state and local cell request on API 23/29 emulators; 43 instrumentation tests on API 29. Physical devices have not been tested.

The `dev/0.2-diagnostics` branch adds an RMS threshold (−60…−10 dBFS in 5 dB steps), session peak and crossing counter with 3 dB hysteresis. Set the threshold before starting; a new session or threshold change clears previous readings. PIN lock cancels capture and clears acoustic readings. Raw audio and threshold crossings are not persisted. Also check restart after stopping, lock during capture and actual measurement on a test device. Check this branch's own CI for results.

Closed testing only. Android 6.0+ (minSdk 23), no root. Debug-signed APK, not a production release. Download the branch's Android CI APK artifact, extract the ZIP, then use `adb install app-debug.apk` or Android's package installer. If an installed version has a different signature, do not uninstall an app containing data you need; use a separate test device/profile.

Check startup, detailed device profile and refresh; scroll to acoustic, cellular and permission sections. Grant microphone permission separately, start and stop measurement. Cell metadata requires precise location and depends on the modem. No OpenCellID request is needed for baseline checks.

The journal uses AES-256-GCM with an Android Keystore key; PIN protects UI access only, not the journal key. PIN migration and Duress are not enabled. Do not use this build for sensitive data. It cannot guarantee detection of surveillance or ultrasound.

Unit tests, Lint and build run in Android CI; smoke tests install the downloaded CI APK on fresh API 23 and 29 emulators. The smoke test checks microphone permission before and after an ADB grant and completion of a local cellular request. This does not cover the system permission dialog, a physical modem or audio capture. See the run for actual results and APK SHA-256; a configured test is not a passed test. Physical devices have not been tested.
