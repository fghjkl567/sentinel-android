# Сборка и публикация подписанного релиза

Workflow `.github/workflows/release.yml` запускается при отправке тега, например `v0.1.0`. Он выполняет unit-тесты, Android Lint, собирает подписанные APK/AAB и создаёт GitHub Release.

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

```bash
git tag v0.1.0
git push origin v0.1.0
```

Workflow запускает `testReleaseUnitTest`, `lintRelease`, `assembleRelease` и `bundleRelease`, затем прикрепляет APK/AAB к GitHub Release.

## Хранение ключа

Ключ подписи определяет идентичность приложения при обновлениях. Ограничьте доступ к secrets, храните зашифрованную офлайн-копию и не меняйте keystore без необходимости. Релиз считается успешным после успешного workflow и проверки подписи, установки и обновления на физических устройствах.

## Проверка подписи

CI дополнительно проверяет release APK/AAB временным ключом без production secrets и без публикации. При запуске по тегу `tools/verify_release.sh` проверяет APK через `apksigner`, сравнивает сертификат с выбранным alias, проверяет AAB через `jarsigner -strict` и выводит SHA-256 обоих файлов до публикации. Файл ключа удаляется даже при ошибке. Проверка тестовым ключом не доказывает наличие или идентичность production-ключа.
