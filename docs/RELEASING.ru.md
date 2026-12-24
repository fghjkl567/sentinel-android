# Сборка и публикация подписанного релиза

До чтения ключа workflow проверяет тег, версию и последний push CI для точного HEAD ветки по умолчанию (`main`). Обязательны успешные `build`, `vault-instrumented`, `audio-api23` и `release-validation`. Локальные проверки не заменяют этот этап.

## Настройка подписи

Создайте release-keystore на доверенной офлайн-машине и храните зашифрованную резервную копию отдельно.

```bash
keytool -genkeypair -v \
  -keystore sentinel-release.jks \
  -alias sentinel \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

Не коммитьте keystore и пароли в Git. Закодируйте файл в Base64:
- Linux: `base64 -w0 sentinel-release.jks`
- macOS: `base64 < sentinel-release.jks | tr -d '\n'`

В GitHub откройте **Settings → Secrets and variables → Actions** и создайте secrets:

| Secret | Значение |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 содержимое keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Пароль keystore |
| `ANDROID_KEY_ALIAS` | `sentinel` или выбранный alias |
| `ANDROID_KEY_PASSWORD` | Пароль приватного ключа |

Workflow декодирует keystore во временную директорию runner. Файл не коммитится и не публикуется как artifact.

## Публикация

Только после приёмки RC, проверки реальных устройств и обновления без потери данных, подтверждения production-ключа и явного разрешения владельца. Workflow запускается тегами `v*`, но до чтения секретов проверяет стабильный тег `vMAJOR.MINOR.PATCH`, соответствие versionName и точному текущему HEAD ветки по умолчанию (`main`), а также успешный последний Android CI push со всеми четырьмя обязательными job. Это не заменяет защищённые ветки/теги и согласование доступа к ключу. Не создавайте тестовые теги для CI. Пример для будущего разрешённого релиза:

```bash
git tag -a v0.1.0 -m "Sentinel Android v0.1.0"
git push origin v0.1.0
```

Job `release` с `contents: read` вызывает `tools/build_signed_release.sh` через Gradle Wrapper 8.9 с build cache и parallel, без `clean` и configuration cache. Выполняются `testReleaseUnitTest`, `lintRelease`, `assembleRelease` и `bundleRelease`, строгая проверка APK/AAB, создание `SHA256SUMS.txt` и подготовка текста релиза из `docs/releases/<tag>.md`. Keystore удаляется до выгрузки артефакта. Только отдельный tag-only job `publish` получает `contents: write`, скачивает проверенные файлы, повторно сверяет контрольные суммы и публикует релиз с `app-release.apk`, `app-release.aab` и `SHA256SUMS.txt`.

## Хранение ключа

Ключ подписи определяет идентичность приложения при обновлениях. Ограничьте доступ к secrets, храните зашифрованную офлайн-копию и не меняйте keystore без необходимости. Релиз считается успешным после успешного workflow и проверки подписи, установки и обновления на физических устройствах.

## Проверка подписи

CI дополнительно проверяет release APK/AAB временным ключом без production secrets и без публикации. При запуске по тегу `tools/verify_release.sh` проверяет APK через `apksigner`, сравнивает сертификат с выбранным alias, проверяет AAB через `jarsigner -strict` и выводит SHA-256 обоих файлов до публикации. Файл ключа удаляется даже при ошибке. Проверка тестовым ключом не доказывает наличие или идентичность production-ключа.
