# CI/CD Sentinel — архитектура и эксплуатация (M39)

> Срез на 18 декабря 2026 года. Текущие результаты и решения по CI приведены в [отчёте о приёмке](QA_CHECKPOINT.md).

[English](CI_CD.en.md) · [Разработка](DEVELOPMENT.md) · [Релиз](RELEASING.ru.md) · [Приёмка](RELEASE_ACCEPTANCE.md)

Read-only аудит 2026-12-18. Описаны фактические workflows на перечисленных SHA, а не утверждённая конфигурация всех веток. Этот документ — актуальная точка входа для CI/CD; исторические результаты в RELEASE_ACCEPTANCE сохраняют дату и SHA. Документационный поток не меняет pipelines и не запускает публикацию.


## Актуальная конфигурация (`main`)

- Основной workflow `.github/workflows/android-ci.yml`: `build` запускает `:app:fastCheck` (JVM-тесты `:core:model:test` + `:app:testDebugUnitTest`, JaCoCo >= 80%/80% на критических классах хранилища, Android Lint) и собирает debug + instrumentation APK; `vault-instrumented` проверяет smoke и реальный набор `AndroidKeyStoreIntegrationTest` + `deviceTest` на API 29 (после переноса unit-тестов на JVM); `audio-api23` проверяет smoke и `AudioDiagnosticsTest` на API 23; `release-validation` собирает и проверяет подпись release APK/AAB на временном ключе.
- Релизный workflow `.github/workflows/release.yml` и `tools/verify_release_ref.py`: проверяют тег `vMAJOR.MINOR.PATCH` на вершине ветки по умолчанию (`main`, с совместимостью для `master`), успешный push CI, затем подписывают и публикуют `app-release.apk`, `app-release.aab`, `SHA256SUMS.txt` и курируемые заметки `docs/releases/<tag>.md`.

## Исторический срез конфигурации — 2026-12-18

Этот раздел приоритетен над предыдущим описанием rollout для текущей конфигурации; исторические доказательства сохранены.

- Dev 0bb5413, internal b4167ad и main rollout 971744c вернули workflow до SDK-cache ради экономии минут (skip-ci commits). В фактическом исходнике установленный Gradle 8.9, запись Gradle cache только default branch, restore/save чистого AVD snapshot API23 и холодная загрузка API29. Предыдущие зелёные результаты не доказывают текущий head. Сам main остаётся d87f8c4.
- Integration cac9f11 содержит budget-matrix-v2: обязательные build/API23/API29/release-validation, опциональные API35 Google APIs и API36 AOSP default по workflow_dispatch full_matrix либо PR с меткой ci-full-matrix до обновления; max-parallel 2, fail-fast false. Обычный push сам по себе не включает modern matrix. Gradle cache write только main/master по ref; PR refs read-only. avd_cache и configuration_cache по умолчанию false; SDK и чистый API23 snapshot опциональны, генерация snapshot только manual main/master dispatch при KVM и известном runner image. Не кэшировать установленные APK и данные пользователя. API29/modern cold boot. Wrapper и проверка точного APK hash сохранены; release-ref script требует четыре core master push jobs, modern — отдельный gate приёмки.
- API29/modern исключают AudioDiagnosticsTest при наличии; instrumentation count не-API23 минимум 45. Опциональный modern SKIPPED не означает успешный device test.
- Оба последних integration runs неуспешны; более ранний budget-matrix attempt 2 прошёл все шесть jobs. Логи последних ошибок недоступны. См. [актуальные доказательства релиза](RELEASE_ACCEPTANCE.md#актуальная-контрольная-точка-2026-12-18). Не объявлять rollout завершённым, не измерять ускорение по разным suites. Не запускать дополнительные CI ради документации.

## 1. Историческая контрольная точка rollout (предыдущие варианты)

| Ветка | Head | Run | Состояние при проверке |
|---|---|---|---|
| dev/0.2-diagnostics | c21844e | [50183890698](https://github.com/fghjkl567/sentinel-android/actions/runs/50183890698) | SUCCESS; build PASS; vault-instrumented PASS; audio-api23 PASS |
| test/0.1.0-internal | 5a68d9b | [50183880640](https://github.com/fghjkl567/sentinel-android/actions/runs/50183880640) | SUCCESS; build PASS; vault-instrumented PASS; audio-api23 PASS |
| integration/0.1.0-audit | e52b110 | [50183910658](https://github.com/fghjkl567/sentinel-android/actions/runs/50183910658) | SUCCESS; build PASS; release-validation PASS; vault-instrumented PASS; audio-api23 PASS |
| ci/rollout-main (#10, draft) | 60c2a5f | [50181735107](https://github.com/fghjkl567/sentinel-android/actions/runs/50181735107) | SUCCESS; build/API29 PASS; API23 SKIPPED |

Предыдущие SDK-cache прогоны dev [50181433824](https://github.com/fghjkl567/sentinel-android/actions/runs/50181433824) на 091d3d1, internal [50181424829](https://github.com/fghjkl567/sentinel-android/actions/runs/50181424829) на 06d4edf, integration [50181477073](https://github.com/fghjkl567/sentinel-android/actions/runs/50181477073) на 712c1f2 завершены success. Не переносить PASS на новые SHA. master 018e19a — прежний RC; main d87f8c4 — default branch, не обновлён этими изменениями. PR #5/#10 пока draft. В PR run github.sha может быть test-merge SHA; записывать и head SHA PR, и фактический checkout SHA из build/artifact, а не считать их тождественными.

## 2. Схема Android CI

```mermaid
flowchart TD
    A["Checkout: exact revision"] --> B["JDK 17 / Gradle 8.9 / cache"]
    B --> C["Unit + Lint + build two APKs once"]
    C --> D["SHA-named debug + androidTest artifacts"]
    D --> E["API 23: smoke / audio"]
    D --> F["API 29: smoke / instrumentation"]
    A --> G["Integration only: release-validation with disposable key"]
    E --> H["Test evidence"]
    F --> H
    G --> H
```

| Job | Назначение |
|---|---|
| build | JVM unit, Lint, debug APK + androidTest APK |
| vault-instrumented | API29 x86_64 |
| audio-api23 | API23 x86 |
| release-validation | Ephemeral signing (integration) |

Семейство dev/internal/rollout-main: ubuntu-24.04, Temurin JDK 17, setup-gradle@v5 с Gradle 8.9, единый Gradle-вызов с --no-daemon --build-cache --parallel для :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest. Проверка наличия AudioDiagnosticsTest и internal_smoke.py определяет применимые тесты. API23 условный; на API29 исключён AudioDiagnosticsTest при наличии класса. Если smoke есть, он выполняется до instrumentation на одном эмуляторе, приложение удаляется, viewport сбрасывается, затем APK и test APK устанавливаются заново. Проверять JUnit-результат и ненулевое число тестов, а не один exit code ADB. На API23 без audio-класса возможен smoke-only.

Интеграционный hardened вариант: ./gradlew, проверка SHA-256 wrapper JAR и distributionSha256Sum Gradle 8.9, --no-configuration-cache. Обязателен internal_smoke.py, обе emulator jobs обязательны; API29 запускает весь набор с контролем минимум 45 тестов и количества успешно завершённых тестов. API23 — smoke и AudioDiagnosticsTest при наличии класса. Перед smoke проверяется отсутствие app/test package. SHA-256 обоих APK передаются через outputs build и сверяются после скачивания. Release-validation выполняется отдельной параллельной job без production secrets.

CI artifacts: sentinel-debug-{checkout SHA}, sentinel-androidtest-{checkout SHA}, sentinel-test-results-api{API}-{checkout SHA}; 14 дней. APK не пересобираются в emulator jobs. В dev/internal проверяется фактическая API и выводится SHA APK, но нет эквивалента интеграционной сверки обоих хешей с build outputs. Не называть эти варианты одинаково строгими. Логи содержат синтетические данные; проверять редактирование секретов до распространения.

## 3. Cache и производительность

| Слой | Правило |
|---|---|
| Gradle | setup-gradle@v5; --build-cache --parallel; без clean на CI/release. Запись только на push default branch или разрешённые master/dev/internal/integration refs. PR, workflow_dispatch и release используют read-only. |
| SDK tools | Отдельный exact key android-sdk-tools-v1: OS, runner arch, ImageVersion, build-tools 37.0.0. Кэшируются emulator, platform-tools, build-tools/37.0.0. |
| SDK image | Отдельный exact key android-sdk-image-v1: OS, runner arch, ImageVersion, API, target, AVD arch. Кэшируются конкретный system image и platform. |
| AVD | Не кэшировать snapshots, userdata, установленные APK, permissions или ключи. Одна чистая загрузка на job, -no-snapshot. |
| Release | Gradle cache read-only; signing configuration cache выключен. Signing secrets и временный keystore не входят в SDK/Gradle cache и artifacts. Проверять соблюдение на фактическом release workflow. |

При неизвестном ImageVersion кэш SDK не используется; restore/save best-effort. При miss или неполных пакетах sdkmanager из cmdline-tools (fallback поиска исполняемого файла) устанавливает нужные пакеты, до трёх попыток с задержкой. Проверяются package.xml, system.img, android.jar, исполняемые файлы и метаданные ревизий. Это проверка наличия, а не независимая криптографическая верификация SDK. Cache save SDK разрешён только для branch push в пределах триггеров workflow; Gradle allowlist не следует автоматически переносить на SDK save. В integration push trigger не включает integration/0.1.0-audit, хотя allowlist Gradle включает её: текущий PR run read-only, не считать локальный warm cache гарантированно прогретым. Проверять scope/branch access, cache eviction и runner ImageVersion. Не восстанавливать широким fallback prefix случайный SDK.

Перед запуском эмулятора проверяются свободное место и KVM; при нехватке места на hosted runner очищаются неиспользуемые toolchains, при отсутствии KVM возможен медленный software fallback. Не переносить sudo cleanup на self-hosted runner без отдельного review. Сравнивать длительность cold/warm runs на одинаковых suites, variant, runner и cache-hit; фиксировать queue time, build, SDK install, boot, instrumentation, upload отдельно. Cache hit не является критерием корректности; при повреждении — контролируемая инвалидация владельцем CI и повторная проверка, без пропуска тестов. Доказанного процента ускорения пока нет.

## 4. Подписанный релиз: две разные схемы

Dev/internal/rollout-main содержат tag-triggered release.yml с проверкой secrets, сборкой release APK/AAB, удалением временного ключа, проверкой подписей и SHA256SUMS.txt. В них нет строгого master-tip CI gate из integration и разделения publish/signing jobs; не использовать как подтверждённый production путь.

Интеграционный вариант e52b110:

```mermaid
flowchart TD
    A["Approved stable version tag on current main tip"] --> B["verify_release_ref.py: exact tag / latest main push CI"]
    B --> C["Wrapper integrity + release policy tests"]
    C --> D["Read-only signing job: release unit / lint / APK / AAB"]
    D --> E["Verify signing alias + SHA256SUMS"]
    E --> F["Remove temporary key / upload verified files"]
    F --> G["Separate publish job: verify checksums"]
    G --> H["GitHub Release"]
```

- verify_release_ref.py выполняется до signing secrets: только push стабильного vMAJOR.MINOR.PATCH, совпадение app versionName, checkout/tag/event commit; HEAD равен текущей вершине ветки по умолчанию (`main`, совместимо с `master`). Через read-only GitHub token проверяется последний matching push Android CI для точного SHA. Все четыре job build, vault-instrumented, audio-api23, release-validation должны быть completed/success, не SKIPPED; PR run, старый PASS или неполный список jobs не принимается.
- tools/build_signed_release.sh общий для release-validation с одноразовым PKCS12 и production signing. Release unit/lint выполняются повторно на release variant; clean отсутствует. Wrapper/JAR и distribution checksum, parser/ref regression tests обязательны. --no-configuration-cache исключает сохранение signing configuration.
- tools/verify_release.sh требует ровно один APK и один AAB; APK проверяется apksigner и SHA-256 сертификата сопоставляется с выбранным alias, AAB — jarsigner -verify -strict с keystore/alias. Создаётся SHA256SUMS.txt. Временный production keystore удаляется always; в CI disposable key удаляется trap. Не обещать физическое стирание диска.
- Release job только contents:read/actions:read; publish job contents:write, скачивает sentinel-release-{checkout SHA}, проверяет SHA256SUMS и публикует APK/AAB/checksums. 30 дней хранения промежуточного release artifact. Publish не пересобирает приложение и не получает signing secrets.
- Действующие настройки защищённых веток/тегов, environment approval и доступ к secrets требуют отдельной проверки владельцем; сам скрипт не заменяет ref protection. Проверить immutable pinning Actions, resolved SBOM и независимую идентичность ожидаемого production сертификата перед выпуском. Нельзя запускать тег старой/непроверенной ветки. CI disposable key не production.

## 5. Эксплуатация и передача

- Триггеры различаются: dev/internal/main-rollout игнорируют docs/** и Markdown в push/PR; hardened integration не содержит paths-ignore. Для docs PR смотреть фактическую базу и runs, не обещать отсутствие CI. workflow_dispatch запускает read-only Gradle cache. Concurrency Android CI отменяет предыдущие прогоны того же ref, release — не отменяет.
- При отказе зафиксировать SHA, job, step, cache keys/hit, стадию provisioning/install/UI/instrumentation, отчёт и артефакт. Сбой SDK/ANR до APK не доказывает баг приложения; нулевые тесты, checksum mismatch, пропуск обязательной job и signing mismatch — FAIL gate. Не ослаблять проверку.
- До переключения production схемы: согласованная интеграция #5/#10 без потери hardened gates, полная проверка exact master push, physical/upgrade/privacy/security acceptance, owner approval. API35/36 matrix пока неполная; production signing и публикация не подтверждены. Не создавать tag из документационного потока.
- После завершения текущих runs обновить только таблицу rollout в этом документе и при необходимости R01/R06 в [приёмке](RELEASE_ACCEPTANCE.md); не менять milestones в DONE только по зелёному CI.

Ссылки на исходники: [dev android-ci c21844e](https://github.com/fghjkl567/sentinel-android/blob/c21844ee726fb1463ff428589f3ebe9503dcc20c/.github/workflows/android-ci.yml) · [integration android-ci e52b110](https://github.com/fghjkl567/sentinel-android/blob/e52b1109a74433269e027a8ccac398417c46c9dd/.github/workflows/android-ci.yml) · [integration release](https://github.com/fghjkl567/sentinel-android/blob/e52b1109a74433269e027a8ccac398417c46c9dd/.github/workflows/release.yml) · [ref gate](https://github.com/fghjkl567/sentinel-android/blob/e52b1109a74433269e027a8ccac398417c46c9dd/tools/verify_release_ref.py).
