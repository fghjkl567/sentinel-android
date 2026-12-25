# Установка и распространение Sentinel (Obtainium · IzzyOnDroid · F-Droid)

Sentinel распространяется как полностью открытое ПО под лицензией **The Unlicense** без рекламы, трекеров и закрытых бинарных SDK.

## 1. Обновление напрямую через Obtainium (рекомендуется)
[Obtainium](https://github.com/ImranR98/Obtainium) отслеживает официальные подписанные релизы GitHub напрямую и проверяет совпадение подписи APK при каждом обновлении поверх установленной версии (ключи и настройки сохраняются).

1. Импортируйте готовый профиль [obtainium.json](obtainium.json) в Obtainium **или** добавьте URL `https://github.com/fghjkl567/sentinel-android` с фильтром APK `app-release\.apk$`.
2. Официальный SHA-256 отпечаток сертификата подписи релиза:
   `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`
3. Перед ручной установкой сверяйте `SHA256SUMS.txt` из релиза:
   ```bash
   sha256sum --check --strict SHA256SUMS.txt
   ```

## 2. Fastlane-метаданные (F-Droid / IzzyOnDroid)
Репозиторий содержит стандартную структуру Fastlane для автоматического подхвата описаний и чейнджлогов на русском и английском языках:
- `fastlane/metadata/android/ru-RU/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/1.txt`)
- `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/1.txt`)

## 3. Воспроизводимая сборка (Reproducible Builds / F-Droid)
Сборка детерминирована с JDK 17 и Gradle Wrapper из репозитория (без закрытых зависимостей и Google Play Services):

```bash
./gradlew --offline :app:fastCheck :app:assembleRelease
```

Для строго офлайнового варианта без разрешения `android.permission.INTERNET` предусмотрен product flavor `offline`:
```bash
./gradlew --offline :app:assembleOfflineRelease
```

### F-Droid / IzzyOnDroid checklist
- `License`: `Unlicense`
- `ApplicationId`: `dev.sentinel.android`
- `minSdk`: `23` (`targetSdk`: `35`; для устройств Android 4.0–5.1 см. отдельную ветку `feat/legacy-min-sdk` с модулем `:legacy`, `minSdk 14`)
- `allowBackup`: `false`, `FLAG_SECURE`: всегда активен
- Zero proprietary blobs / zero trackers / zero telemetry.
