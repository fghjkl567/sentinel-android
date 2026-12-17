# Разработка и проверка

## Требования

- JDK 17
- Android SDK Platform 35
- Gradle 8.9 (CI использует эту версию)
- Android Studio с поддержкой Kotlin и Jetpack Compose

Минимальная версия приложения — Android API 23 (Android 6.0). Jetpack Compose допускает более низкий API, но Android 6 выбран также из-за используемого Android Keystore и API неблокирующего чтения AudioRecord.

Android 4.4 (API 19) не входит в текущую матрицу: для него нужен отдельный интерфейс на Views, legacy-путь чтения аудио и отдельная модель защиты без эквивалентных Android Keystore примитивов. Не понижайте minSdk до 19 без такого отдельного клиента и явного security review.

## Локальная проверка

Из корня репозитория:

```bash
gradle --no-daemon --build-cache --parallel :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
```

Проверки соответствуют основному CI workflow:

1. JVM unit-тесты;
2. сборка debug APK;
3. Android Lint.

## Результат сборки

Debug APK создаётся в:

```
app/build/outputs/apk/debug/
```

CI публикует APK как временный artifact. Он не подписан ключом production-релиза и не должен восприниматься как готовый релиз.

## Правила разработки

- Объединять связанные изменения в один логический коммит.
- Не отключать lint или тесты ради зелёного CI; исправлять причину предупреждения/ошибки.
- Добавлять unit-тесты для чистой логики анализаторов и парсеров.
- Для Android Keystore, разрешений, жизненного цикла и аудиотракта добавлять instrumented/device tests.
- Проверять минимум на API 26 и на актуальной версии Android; отдельно учитывать различия OEM.
- Не добавлять разрешения, SDK аналитики и сетевые зависимости без документированной необходимости.
- Не включать неподтверждённые security claims в UI и README.

## Предрелизная проверка

- Установка и обновление на реальных устройствах.
- Разрешения: отказ, повторный запрос, отзыв в Settings.
- Микрофон: запуск, остановка, сворачивание, возврат, блокировка экрана.
- PIN: холодный запуск, grace period, manual lock, rate limiting.
- Сотовая диагностика: отсутствующие поля, отсутствие SIM/сети, stale cache, разные RAT.
- OpenCellID: ошибочный ключ, неизвестная ячейка, timeout, сетевой отказ.
- Подпись APK/AAB и проверка обновления поверх предыдущей версии.

Подробности подписи см. в [RELEASING.md](RELEASING.md).

## Передача этапов между чатами
Следовать [M01–M40](ACOUSTIC_ROADMAP.md): один логический change/PR, точный baseline SHA, тесты и ссылки на CI, без неутверждённого merge/tag. SDK 35 выше описывает текущую ветку; переход на SDK 36 отдельно. API 36 matrix 50144904362 завершился ошибкой; не заявлять подтверждённую совместимость.

## Актуальные ветки и доказательства тестов

CI содержит изменения SDK cache и branch-local warm cache; точные SHA и результаты в [приёмке релиза](RELEASE_ACCEPTANCE.md). Использовать Gradle-вызов, доступный на выбранной ветке; не переносить wrapper-инструкции RC на ревизию без wrapper. Cache hit и debug build PASS не доказывают release/device/security acceptance. API36 Google APIs quick smoke RC 018e19a прошёл, полная матрица — нет. См. [руководство](USER_GUIDE.md) и [сообщение об ошибке](REPORTING.md) для закрытого тестирования.

## CI/CD rollout

[Архитектура и эксплуатация CI/CD](CI_CD.md) — workflows по веткам, SDK/Gradle caches, единая загрузка эмулятора, проверка точного артефакта и текущие результаты. В hardened integration использовать проверенный Gradle Wrapper 8.9 (`./gradlew` с `--no-configuration-cache`), не установленный Gradle; текущие dev/internal используют установленный Gradle. Не переносить release/cache настройки между ветками без ревью различий.
