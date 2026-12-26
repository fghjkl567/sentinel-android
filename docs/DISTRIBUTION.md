# Установка и распространение Sentinel (GitHub Releases · Obtainium · F-Droid)

[Главная (README)](../README.md) · [English README](../README.en.md) · [Релиз и подпись](RELEASING.md) · [Карта документации](README.md)

Sentinel распространяется как открытое ПО под лицензией **The Unlicense** без рекламы, трекеров и зависимостей от Google Play Services.

## 1. GitHub Releases и обновление через Obtainium (рекомендуется)

[Obtainium](https://github.com/ImranR98/Obtainium) отслеживает подписанные релизы GitHub напрямую и проверяет совпадение сертификата подписи APK при каждом обновлении поверх установленной версии (PIN, журнал, API-ключи и настройки сохраняются).

- **Именование артефактов релиза:**
  - `sentinel-<version>.apk` — полная сборка (отслеживается профилем Obtainium);
  - `sentinel-offline-<version>.apk` — автономная сборка без разрешения `android.permission.INTERNET`;
  - `SHA256SUMS.txt` — контрольные суммы всех файлов релиза.
- **Подключение в Obtainium:** импортируйте профиль [obtainium.json](obtainium.json) **или** добавьте `https://github.com/fghjkl567/sentinel-android` с фильтром APK `^sentinel-[0-9]+\.[0-9]+\.[0-9]+\.apk$`.
- **Официальный SHA-256 отпечаток сертификата подписи:**
  `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`
- **Проверка контрольной суммы перед ручной установкой:**
  ```bash
  sha256sum --check --strict SHA256SUMS.txt
  ```

## 2. Fastlane-метаданные (F-Droid / IzzyOnDroid)

Репозиторий содержит стандартную структуру Fastlane для описаний и чейнджлогов на русском и английском языках:
- `fastlane/metadata/android/ru-RU/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/<versionCode>.txt`)
- `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/<versionCode>.txt`)

## 3. Воспроизводимая сборка (Reproducible Builds / F-Droid)

Сборка детерминирована с JDK 17 и Gradle Wrapper `8.9` из репозитория (без закрытых зависимостей и Google Play Services). Запускайте проверку и сборку последовательно:

```bash
./gradlew --offline :app:fastCheck
./gradlew --offline :app:assembleRelease
```

Для автономного варианта без разрешения `android.permission.INTERNET` (`app/src/offline/AndroidManifest.xml`):

```bash
./gradlew --offline -Psentinel.offline=true :app:assembleRelease
```

### Чек-лист F-Droid / IzzyOnDroid
- `License`: `The Unlicense`
- `ApplicationId`: `dev.sentinel.android`
- `minSdk`: `23`, `targetSdk`: `35` (Android 6.0–15)
- `allowBackup`: `false`, `fullBackupContent`: `false`, `dataExtractionRules`: все домены исключены
- Zero proprietary blobs / zero trackers / zero telemetry.
