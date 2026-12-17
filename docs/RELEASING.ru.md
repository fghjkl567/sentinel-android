# Сборка и публикация подписанного релиза

> **Не запускать публикацию по этой инструкции до согласования rollout.** Текущие ветки содержат разные release.yml. Hardened integration требует stable tag на текущем master tip и последний успешный master push CI со всеми четырьмя обязательными jobs. См. [CI/CD](CI_CD.md) и [приёмку](RELEASE_ACCEPTANCE.md). Старый workflow не обеспечивает эти gates.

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

После согласованной интеграции hardened workflow, полной приёмки конкретного SHA, проверки protected refs и явного разрешения владельца, тег должен совпасть с versionName и указывать на проверенный текущий master tip. Не создавать тег заранее; команды публикации намеренно не приводятся как автоматический следующий шаг.

Workflow запускает `testReleaseUnitTest`, `lintRelease`, `assembleRelease` и `bundleRelease`, затем прикрепляет APK/AAB к GitHub Release.

## Хранение ключа

Ключ подписи определяет идентичность приложения при обновлениях. Ограничьте доступ к secrets, храните зашифрованную офлайн-копию и не меняйте keystore без необходимости. Релиз считается успешным после успешного workflow и проверки подписи, установки и обновления на физических устройствах.
