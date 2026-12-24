# Internal test / Закрытое тестирование — 0.1.0 (1)

## RU

В сборке Skewy приложение называется Sentinel (`dev.sentinel.android`). Результаты для `52616c7` относятся только к тому коммиту. На более поздней отладочной сборке RC из `557bea4` проверили запуск и по 53 инструментальных теста на AOSP API 23, 29, 35 и 36. На API 23 также проверили системный запрос разрешения и управление измерением при отключённом звуке хоста. [Результаты и ограничения](ROADMAP.md).

Только для закрытого тестирования. Android 6.0+ (minSdk 23), без root. APK подписан отладочным ключом, не ключом production. Сверьте SHA коммита с запуском Android CI и распакуйте ZIP. Если артефакт недоступен, используйте локальную сборку ниже. В каталоге APK выполните `adb install app-debug.apk` либо используйте штатный установщик Android. Если подпись установленной версии отличается, не удаляйте приложение с нужными данными: используйте отдельное тестовое устройство или эмулятор.

Для проверки: запустить приложение, открыть подробный профиль устройства, обновить его; прокрутить до акустики, сотовых сведений и разрешений. В акустике отдельно выдать разрешение, запустить/остановить измерение. Сотовые сведения требуют точной геолокации и зависят от модема. OpenCellID не нужен для базовой проверки.

Журнал зашифрован AES-256-GCM с ключом Android Keystore; PIN защищает только вход в интерфейс и пока не связан с ключом журнала. PIN-миграция и Duress не включены. Не используйте сборку для чувствительных данных. Нет гарантии обнаружения слежки или ультразвука.

Проверки: unit, Lint и сборка в Android CI; smoke-тест устанавливает именно загруженный CI APK на чистые эмуляторы API 23 и 29. Проверяется состояние разрешения микрофона до и после выдачи через ADB, а также завершение локального запроса сотовых сведений. Это не проверка системного диалога разрешений, реального модема или записи звука. Статус и SHA-256 APK смотрите в соответствующем запуске Actions; наличие теста не означает, что он прошёл. Физические устройства не проверены. Для API 35/36 в `qa/rc-device-matrix` сверяйте SHA коммита, ID запуска и артефакта, SHA-256 архива и APK в `qa/rc-candidate.json`. Быстрый набор охватывает AOSP и Google APIs. Для проверки обновления используйте отдельную установку с той же подписью и тестовыми событиями. После `adb install -r` проверьте ручную блокировку, PIN и сохранность журнала.

## EN

This Skewy build appears as Sentinel (`dev.sentinel.android`). Evidence for `52616c7` applies only to that commit. The later RC debug build from `557bea4` launched and passed 53 instrumentation tests on each AOSP API (23, 29, 35 and 36). API 23 also covered the system microphone prompt and measurement controls with host audio disabled. See [results and limits](ROADMAP.en.md).

Closed testing only. Android 6.0+ (minSdk 23), no root. Debug-signed APK, not a production release. Match the Android CI run to the commit SHA and extract the ZIP. If the artifact is unavailable, build locally as shown below. From the APK directory use `adb install app-debug.apk` or Android's package installer. If an installed version has a different signature, do not uninstall an app containing data you need; use a separate test device or emulator.

Check startup, detailed device profile and refresh; scroll to acoustic, cellular and permission sections. Grant microphone permission separately, start and stop measurement. Cell metadata requires precise location and depends on the modem. No OpenCellID request is needed for baseline checks.

The journal uses AES-256-GCM with an Android Keystore key; PIN protects UI access only, not the journal key. PIN migration and Duress are not enabled. Do not use this build for sensitive data. It cannot guarantee detection of surveillance or ultrasound.

Unit tests, Lint and build run in Android CI; smoke tests install the downloaded CI APK on fresh API 23 and 29 emulators. The smoke test checks microphone permission before and after an ADB grant and completion of a local cellular request. This does not cover the system permission dialog, a physical modem or audio capture. See the run for actual results and APK SHA-256; a configured test is not a passed test. Physical devices have not been tested. For API 35/36 on `qa/rc-device-matrix`, verify the commit, run and artifact IDs and both ZIP and APK SHA-256 values in `qa/rc-candidate.json`. Quick profiles cover AOSP and Google APIs. Test upgrades on a dedicated installation with matching signatures and sample events. After `adb install -r`, check manual lock, PIN and retained events.

## Локальная сборка / Local build

Из корня репозитория соберите оба APK один раз. Сохраните SHA коммита и контрольные суммы для всей матрицы устройств.

From the repository root, build both APKs once. Record the commit and checksums for the entire device matrix.

```sh
set -e
git rev-parse HEAD
./gradlew --no-daemon --build-cache --parallel --max-workers=2 :app:assembleDebug :app:assembleDebugAndroidTest
cd app/build/outputs/apk
sha256sum debug/app-debug.apk androidTest/debug/app-debug-androidTest.apk
```
