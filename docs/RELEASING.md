# Сборка и публикация подписанного релиза

[English](RELEASING.en.md) · [Распространение](DISTRIBUTION.md) · [CI/CD](CI_CD.md) · [Разработка](DEVELOPMENT.md)

Все официальные релизы Sentinel (`v0.1.0`–`v0.2.5+`) подписываются единым сертификатом, чтобы обновления устанавливались поверх без потери PIN, журнала и зашифрованных API-ключей.

- **SHA-256 сертификата подписи:** `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`
- **Заголовок GitHub Release:** `Sentinel <version>` (без `Android` и префикса `v` в заголовке; git-тег — `v<version>`)
- **Именование артефактов:**
  - `sentinel-<version>.apk` — полная сборка (совместима с фильтром [obtainium.json](obtainium.json));
  - `sentinel-offline-<version>.apk` — автономная сборка без разрешения `android.permission.INTERNET`;
  - `SHA256SUMS.txt` — контрольные суммы всех файлов релиза.

## 1. Первичная настройка ключа подписи

Создайте release-keystore на доверенной офлайн-машине и храните зашифрованную резервную копию отдельно. Никогда не коммитьте keystore, `signing.env` или пароли в Git.

```bash
keytool -genkeypair -v \
  -keystore sentinel-release.jks \
  -alias sentinel \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

Для CI-публикации закодируйте keystore в одну строку Base64 (`base64 -w0 sentinel-release.jks`) и добавьте секреты в **Settings → Secrets and variables → Actions**:

| Secret | Значение |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 содержимое keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Пароль keystore |
| `ANDROID_KEY_ALIAS` | `sentinel` или выбранный alias |
| `ANDROID_KEY_PASSWORD` | Пароль приватного ключа |

## 2. Предрелизная подготовка

1. Обновите `versionCode` и `versionName` в [app/build.gradle.kts](../app/build.gradle.kts).
2. Добавьте заметки версии в `fastlane/metadata/android/{ru-RU,en-US}/changelogs/<versionCode>.txt` и [CHANGELOG.md](CHANGELOG.md).
3. Выполните последовательно (не одной командой Gradle):
   ```bash
   ./gradlew fastCheck
   ./gradlew assembleRelease
   ./gradlew -Psentinel.offline=true assembleRelease
   ```
4. Проверьте подпись обоих APK через `apksigner verify --print-certs` (совпадение SHA-256 сертификата) и отсутствие `android.permission.INTERNET` в `sentinel-offline-<version>.apk`.
5. Проверьте `AndroidKeyStoreIntegrationTest` (`scripts/run-local-ci.sh`) и in-place обновление `adb install -r` на тестовом устройстве без потери PIN/ключей.

## 3. Публикация релиза

Публикация выполняется только после явного одобрения владельца проекта на проверенном `HEAD` ветки `main`.

- **Через CI (`.github/workflows/release.yml`):** запускается аннотированным тегом `vMAJOR.MINOR.PATCH` (`git tag -a v0.2.5 -m "Sentinel 0.2.5"`). До чтения секретов `tools/verify_release_ref.py` сверяет тег, `versionName`, вершину `main` и успешный Android CI (`build`, `vault-instrumented`, `audio-api23`, `release-validation`). Отдельная job `publish` публикует проверенные артефакты и `SHA256SUMS.txt`.
- **Локальная публикация владельцем:** после прохождения `fastCheck`, проверки подписей `apksigner` и формирования `SHA256SUMS.txt` для `sentinel-<version>.apk` и `sentinel-offline-<version>.apk` создаётся аннотированный тег `v<version>` и релиз через GitHub API/CLI.

## 4. Хранение ключа

Ключ подписи определяет идентичность приложения при обновлениях. Ограничьте доступ к keystore и секретам, держите зашифрованную офлайн-копию и не меняйте ключ без крайней необходимости.
