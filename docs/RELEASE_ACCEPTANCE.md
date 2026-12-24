# Матрица приёмки, релиз и передача разработки — M37–M40

> Срез на 18 декабря 2026 года. Текущие результаты и решения по CI приведены в [отчёте о приёмке](QA_CHECKPOINT.md).

[English](RELEASE_ACCEPTANCE.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md)

[ADDED] Проектный контракт реализации и приёмки; не реализация и не отметка о прохождении тестов. Перед изменением кода сверить фактический SHA.


## Актуальная контрольная точка (2026-12-18)

Read-only снимок в 13:30 UTC. Предыдущие абзацы и таблицы ниже — исторические записи, не live-статус. main d87f8c4 и master 018e19a не изменены; опубликованных релизов нет. Dev 0bb5413, internal b4167ad и main rollout 971744c вернули прежний workflow до SDK-cache с skip-ci для экономии минут; см. [CI/CD](CI_CD.md). Текущий #5 — cac9f11; #19 объединяет аудит на db8e0e3; оба draft, последние изученные прогоны неуспешны. #11–13 остаются draft; их feature gates не DONE.

| Run | Head / контекст | Результат |
|---|---|---|
| [50192107744](https://github.com/fghjkl567/sentinel-android/actions/runs/50192107744) | cac9f11 · ci/budget-matrix-v2 · PR attempt 2 | PASS: 6 jobs (build, release-validation, API23/29/35/36) |
| [50190872242](https://github.com/fghjkl567/sentinel-android/actions/runs/50190872242) | 4d442d5 · QA API36 AOSP artifact diagnostic | PASS: 45 instrumentation tests; distinct artifact |
| [50265264796](https://github.com/fghjkl567/sentinel-android/actions/runs/50265264796) | cac9f11 · integration/0.1.0-audit · PR #5 | FAIL: build/release-validation PASS, API23/29 FAIL, modern matrix SKIPPED |
| [50266442765](https://github.com/fghjkl567/sentinel-android/actions/runs/50266442765) | db8e0e3 · integration/rc-audit-consolidated · PR #19 | FAIL: build/release-validation FAIL, emulator jobs SKIPPED |

Лог 50190872242 подтверждает OK (45 tests) и успешный instrumentation code; артефакт другого checkout, не текущего RC. Для двух новых failed runs endpoint job logs вернул 404/BlobNotFound; подтверждены только conclusions jobs. Причина — квота, SDK, дефект приложения или подпись — по этим conclusions не установлена. R01/R02/R05/R06 открыты для точного финального candidate. Предыдущий full-matrix PASS на том же PR head не отменяет поздний failure на другом PR/test merge. Физические тесты, production-подпись, resolved SBOM и решение по лицензии не подтверждены.

Integration #19 добавляет tools/test_documentation.py. Glob ARCHITECTURE*.md ожидает таблицу компонентов в каждом подходящем документе, включая реестр ADR. Это предполагаемая несовместимость теста при объединении, не установленная причина последнего failed job. Владельцу реализации сузить тест до инвентарей компонентов, не добавлять фиктивные строки ADR. В ARCHITECTURE проектируемые компоненты явно помечены [план]. Проверить также пересекающиеся изменения README/Architecture/Privacy в #1/#5/#19; сохранить доказательства и требования при объединении.

## Фактическая база и правила статуса

main d87f8c4; dev/0.2-diagnostics e5bbb19 (CI 50138415768 success); integration/0.1.0-audit 6898262 включает P2, PR #5 draft; PR #6 bounds отдельно; PR #7 документация на dev. CI #50158953927 для c210636: build/vault-instrumented PASS, audio-api23/internal-smoke SKIPPED. CI #50161870898 для 8ff93d7 на момент проверки выполнялся (build PASS, vault-instrumented in progress, audio/internal smoke skipped); не переносить результат на финальный SHA. d2ab427/50133043781: API23/29 installed-APK smoke, 43 instrumented API29 по INTERNAL_TEST, не физический микрофон. QA 93bd944/50144904362 API35 PASS, API36 NOT VERIFIED из-за system image ZIP error/ADB connection refused до проверки APK. Проверять финальный run и exact APK hash. ci/optimize-android-pipeline и integration/ci-p2-optimized принадлежат параллельной работе; не изменять.

## M37 [MODIFIED] Device Lab

Матрица: API23 minimum; 24 tiles; 26 channels/focus; 28 FGS; 29 sharing/cell; 30 privacy-sensitive; 31 background FGS/Mic access; 33 notifications; 34 typed FGS/while-in-use/tile; 35 target/focus; 36 compatibility/SDK upgrade отдельно. API19 отдельный feasibility, не часть основной поддержки. Emulator: install exact APK, startup, permission deny/grant/revoke, lifecycle, Keystore, PIN, smoke; physical: минимум доступные старый API и современный, минимум два OEM для заявлений о route/mic, звонки/VoIP, Bluetooth/USB, screen-off, thermal/battery, modem and actual calibration. Недоступный API/OEM отметить NOT RUN и ограничить заявленный scope, не выдумывать PASS. QA infra error повторять на исправном образе с boot readiness и хешем, не подавлять failure.

## M38 [ADDED] Security Regression

OWASP MASVS/MASTG: map applicable STORAGE, CRYPTO, AUTH, NETWORK, PLATFORM, CODE, RESILIENCE, PRIVACY controls to source and test IDs, N/A rationale; это не сертификация. Negative tests: untrusted intents/IPC, PendingIntent mutability, exported components, permission revocation, parsing bounds, corrupt data, backup/restore, logging secrets, dependency/license/SBOM, network default-deny features, no cleartext, release signing. Review current threat model and actual behavior, no root/privileged bypass. Critical/high issues must be fixed or feature disabled; documented owner acceptance for residual lower severity. No false claims of absolute privacy/anti-surveillance.

## M39 [MODIFIED] Release Hardening

P2 и CI optimization отдельные PR; сверить их фактические изменения и gates, не дублировать. Gradle wrapper/distribution checksum, pinned dependencies/actions reviewed, least privilege token, signing secrets только trusted release job, untrusted PR без production credentials; ephemeral test signing, verify APK/AAB certificate identity и SHA-256, SBOM, artifact provenance. R8 только отдельный measured regression; release tests/lint должны соответствовать tagged commit и варианту, debug pass не заменяет release. Не запускать публикацию/tag из docs PR. Target SDK policy проверять для конкретного канала; sideload debug не Play release.

## M40 [MODIFIED] Release Candidate

Не ждать всех 40 этапов для первого 0.1.x: закрытый debug — ограниченный тест текущей функциональности, signed RC — только прошедшие соответствующие gates, расширенные функции выключены/не заявлены. Никаких Duress/NUHF/VPN/FGS claims до соответствующей приёмки. Release gate: точный SHA, clean reviewed PR, build/unit/lint, applicable instrumented/physical tests, APK/AAB identity/hash/install/upgrade, security review, changelog, RU/EN privacy, rollback/upgrade notes, known limitations, owner approval. Нельзя считать skipped успешным. Если device gate не выполнен, ограничить scope/закрытое тестирование, не публиковать как полностью проверенную совместимость. Не обещать rollback после необратимой vault migration; recovery и совместимость проверить до релиза.

## Единый порядок и зависимости

M01/M03 — интеграция аудита и QA; M02 — threat model; M26/M28 — текущая независимая security work, перед PIN-bound writer switch M23/M25. M04→M05→M06→M07→M08/M09→M10; M11→M12→M13/M14→M15→M16, M23 contract до M09/M15. M17 foreground→M19→M20, M18 optional после M13/safety, M21/M22 после M07/M09/M19. M24 после M23; M27 после M26 и M28/security review. M29→M30→M31; M32 отдельная работа, M33 independent opt-in, M34 после M29/M30/M32, M35 после M34, M36 после M24/M30/M34. M37–M40 recurring gates для каждого scope. P0 — обязательные для затрагиваемой функции, P1 — core, P2 — optional. Номера версий исходного Roadmap сохраняются. Настраиваемая полоса наблюдения сохраняет исходный вариант 17.8–20 kHz наряду с проектным 18–22 kHz, только при доступной полосе.

## Передача задачи между чатами

Шаблон задачи: ID, цель, base branch/SHA, scope/non-goals, зависимые контракты, affected files, acceptance IDs, security/privacy gates. Начало: fetch HEAD, открытые PR, CI, прочитать актуальные документы и исходники, проверить overlap. Новая ветка от согласованной базы, минимальный diff, тесты. Конец: commit SHA, PR URL, changed files, run ID, actual PASS/FAIL/SKIPPED/NOT RUN, APK hash если применимо, ограничения/решения, следующий шаг. Не создавать второй PR для того же scope, не merge main/релиз без явного согласования. Перед интеграцией #7 согласовать общие docs с #1/#5 и P2/optimization; не заменять целые файлы. Статус документации и реализации раздельно.

## Критерии приёмки

| ID | Проверка | Статус нового критерия |
|---|---|---|
| R01 | Exact commit CI + unit/lint/build; release variant separately | NOT RUN |
| R02 | API matrix install/start/permission/lifecycle | NOT RUN |
| R03 | Keystore/PIN/upgrade/recovery instrumentation | NOT RUN |
| R04 | Physical device capture/playback/route/modem/battery | NOT RUN |
| R05 | MASVS/MASTG mapped evidence and dependency review | NOT RUN |
| R06 | Signing identity/hash/SBOM/provenance; install/upgrade | NOT RUN |
| R07 | Scope/known limits, RU/EN privacy/changelog, owner approval | NOT RUN |

Это будущие критерии; сохранить существующие регрессионные тесты. Указывать точный SHA/run, фактический результат и окружение; существующая частичная проверка не означает прохождение нового критерия.

## Источники

- https://mas.owasp.org/MASVS/
- https://mas.owasp.org/MASTG/
- https://developer.android.com/studio/publish/app-signing

## Ответственность документационного потока и актуальная контрольная точка (2026-12-18)

Эта ветка отвечает за Roadmap, архитектуру, приватность/модель угроз, совместимость API, критерии тестирования и ревью документации. Читать исходники и CI для проверки фактов, но не писать и не изменять код приложения, тесты, build scripts, workflows, ветки реализации или настройки релиза. Дефекты и критерии приёмки передавать владельцу реализации. Не создавать новых PR с кодом, не выполнять merge/tag/release из этого потока. Существующие #11–#13 оставить для ревью владельцу реализации, без автоматического закрытия, отката или слияния. RU/EN синхронно, небольшие проверяемые изменения в текущей документационной ветке #7. Решения по коду и выполнение — в основном потоке разработки.

Актуальная контрольная точка (исторические SHA в других разделах обозначают ранее изученную ревизию, не текущий HEAD): main d87f8c4; dev/0.2-diagnostics ef59ab6, [CI 50166071272](https://github.com/fghjkl567/sentinel-android/actions/runs/50166071272) PASS; integration/0.1.0-audit 018e19a, [CI 50167439433](https://github.com/fghjkl567/sentinel-android/actions/runs/50167439433) PASS, PR #5 остаётся draft. #7 head d2a8bda до текущего обновления, [CI 50165721386](https://github.com/fghjkl567/sentinel-android/actions/runs/50165721386) build/vault PASS, audio-api23/internal-smoke SKIPPED. RC QA: три неуспешных прогона и новая попытка 50171348602; доказательства M03/M37 ниже. Новых подтверждений физических испытаний или production-подписи в этом ревью нет.

| Milestone / PR | Head | CI | Integration |
|---|---|---|---|
| M29.1 [#11](https://github.com/fghjkl567/sentinel-android/pull/11) | 163dcac | [50166429103](https://github.com/fghjkl567/sentinel-android/actions/runs/50166429103) PASS (build, API23, API29) | Draft / unmerged |
| M06.1 [#12](https://github.com/fghjkl567/sentinel-android/pull/12) | 833b04a | [50167129249](https://github.com/fghjkl567/sentinel-android/actions/runs/50167129249) PASS (build, API23, API29) | Draft / stacked on #11 |
| M11.1 [#13](https://github.com/fghjkl567/sentinel-android/pull/13) | b403f83 | [50169597392](https://github.com/fghjkl567/sentinel-android/actions/runs/50169597392) PASS (build, API23, API29) | Draft / independent of #11/#12 |

Отметки milestone не менять до интеграции и соответствующей приёмки. M29.1 — read-only декларации OEM, не реальный маршрут или калиброванная полоса. M06.1 — fallback источника и заявленная клиентская sample rate, не завершённый controller/FGS/route quality. M11.1 — нормализованный внутренний API FFT, ещё не подключён к живому потоку; M11.2 reuse workspace не реализован. #12 проверить относительно #11 и переназначить базу/повторно проверить после интеграции зависимости; #13 независим. Не дублировать открытые PR. Приоритет передачи в основной поток: M01/M03 release/device evidence, M04–M09 lifecycle/ownership, M26/M28 безопасность; M11.2/M12 только после соответствующих зависимостей. Не считать все 40 этапов реализованными.

Дистрибуция: [политика Google Play](https://developer.android.com/google/play/requirements/target-sdk) перепроверена 2026-12-18: для новых стандартных мобильных Android-приложений и обновлений target API 36 с 2026-08-31; порог доступности существующих приложений отличается. Для sideload и публикации в Google Play разные gates. SDK в документационном PR не повышать.

## M03/M37 [MODIFIED] Доказательства RC QA — 2026-12-18

Первоначальная ошибка API36 ZIP/ADB (50144904362) — историческая. Новые RC matrix failures отличаются. Read-only ревью логов Actions и QA-коммита 7a00064; QA-код в документационном потоке не изменялся.

| Run / head | Наблюдаемый результат | Классификация |
|---|---|---|
| [50166068519](https://github.com/fghjkl567/sentinel-android/actions/runs/50166068519) / 6d4fb52 | Plan/build PASS; оба профиля fail на SDK preinstall; API35 log: sdkmanager command not found | Сбой подготовки, результата приложения нет |
| [50167321686](https://github.com/fghjkl567/sentinel-android/actions/runs/50167321686) / bbd9c44 | Plan/build PASS; оба UI jobs FAIL; лог API35 подтверждает установку точного APK, затем App did not render | UI startup gate не пройден |
| [50169421275](https://github.com/fghjkl567/sentinel-android/actions/runs/50169421275) / d4bd780 | Логи API35/36 подтверждают установку точного APK, фактический API и только android в UI hierarchy | UI startup gate не пройден; причина не установлена только по job log |
| [50171348602](https://github.com/fghjkl567/sentinel-android/actions/runs/50171348602) / 7a00064 | Plan/build PASS; оба профиля FAIL до install, checks=[]; Emulator did not settle at initial boot | Readiness gate не пройден, результата приложения нет |
| [50173320686](https://github.com/fghjkl567/sentinel-android/actions/runs/50173320686) / 3fe7997 | Plan/build и API36 Google APIs quick smoke PASS; API35 fail до install (ANR Google setup) | Частичная проверка профиля; matrix FAIL |

Для d4bd780 оба отчёта указывают одинаковый SHA-256 APK: 2c0dbd684eba7212e9b4adc4f1fa606a93f4769ffaab9dc4e9c5c90fcb299727 (из отчёта, самостоятельно не пересчитан). [API35 job](https://github.com/fghjkl567/sentinel-android/actions/runs/50169421275/job/154714961216), [API36 job](https://github.com/fghjkl567/sentinel-android/actions/runs/50169421275/job/154714961348). В run есть неистёкшие отчёты обоих профилей и APK; содержимое артефактов отдельно не изучено. [QA DEVICE_LAB на 7a00064](https://github.com/fghjkl567/sentinel-android/blob/7a0006487b865aff98e8221ba6c1eb78d6daae7e/docs/DEVICE_LAB.md) сообщает am start Status: ok, Sentinel top-resumed, системные ANR-диалоги на переднем плане (launcher на API35, system на API36), crash buffer без падения приложения. Это диагноз автора QA, не доказательство корректности приложения. Последний QA-коммит уже увеличивает ресурсы эмулятора и проверяет стабильную загрузку/viewport; не дублировать и не ослаблять проверки.

Этапы приёмки (уточнение R02, без нового milestone): подготовка/стабильная загрузка → SHA/install точного APK → явный запуск Activity → Sentinel foreground hierarchy с ожидаемыми элементами → полная проверка профиля. У каждого этапа отдельные доказательства; успешная установка или am start не равны UI PASS. Сохранять ошибки и отчёты; не закрывать ANR, не пропускать проверки, не ослаблять FLAG_SECURE и не принимать неизвестные диалоги ради зелёного CI. Использовать свежий эмулятор с синтетическими данными, сохранять допустимую редактированную диагностику foreground/window/activity/ANR/crash. Если UI failure повторяется на стабильной системе, передать владельцу реализации воспроизведение точного APK и исследование startup, не списывать автоматически на инфраструктуру. P0-блокер для заявления совместимости RC на API35/36, не подтверждённый P0-дефект приложения. Физические устройства и подписанный релиз NOT VERIFIED.

Политика CI: текущий dev workflow на ef59ab6 использует paths-ignore для docs/Markdown. Новый Android CI для документационного изменения по этому workflow не ожидается; отмечать NOT TRIGGERED только после проверки фактической базы/workflow и runs, не PASS. Прежний CI относится к своему SHA; не делать посторонних изменений кода или релиз ради запуска тестов.

## Индекс доказательств M02/M38

[Модель угроз](THREAT_MODEL.md) (F01–F09, SEC-01–SEC-12) и [приёмка безопасности](SECURITY_ACCEPTANCE.md) задают актуальный mapping ревью исходников для R05/R07. Все новые сценарии проверки NOT RUN, если нет отдельных доказательств. Без новых milestones и утверждений о реализации.

Дополнительные доказательства: [API35](https://github.com/fghjkl567/sentinel-android/actions/runs/50171348602/job/154721480195), [API36](https://github.com/fghjkl567/sentinel-android/actions/runs/50171348602/job/154721480217) сообщают checks=[] и boot-settle failure, SHA-256 APK из отчёта 7a90f808899c9d527b1b01706203f491011bccf48336ec3a69f4eb16abf97caf (самостоятельно не пересчитан). QA commit 3fe7997 уточняет поиск focus через activity diagnostics, если узкий window dump не содержит focus; это ещё не подтверждение boot/UI PASS. Не дублировать параллельное QA-исправление. См. [реестр ADR](ARCHITECTURE_DECISIONS.md) и [зависимости/лицензии](SECURITY_ACCEPTANCE.md) для M38/M39.

## Актуальные доказательства RC и CI (2026-12-18, дополнение)

RC candidate **master 018e19a**, не последние integration e52b110 или dev c21844e. Исходный [CI 50169342755](https://github.com/fghjkl567/sentinel-android/actions/runs/50169342755) PASS, debug artifact ID 17169119558, заявленный SHA-256 2cc7d2666d6d63645978130f2ebcb96cffe44750bbb5932c0fac734b06d823e6 (самостоятельно не пересчитан). [QA run 50178622457](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457) на 1a49fd2 использует этот артефакт.

| Профиль | Результат | Этап/доказательство |
|---|---|---|
| [API36 Google APIs](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439498) | PASS — только quick | Установка, главный экран, подробный профиль и refresh, акустический раздел, исходное отсутствие разрешения микрофона, инспектор после выдачи через ADB |
| [API35 Google APIs](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439685) | FAIL | Initial boot ANR: NexusLauncher; checks=[] |
| [API35 AOSP](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439572) | FAIL | Initial boot ANR: launcher3; checks=[] |
| [API36 AOSP](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439415) | FAIL | Initial boot ANR: SystemUI; checks=[] |

Ранее 50173320686 также прошёл API36 Google APIs quick smoke с другим заявленным хешем APK; не объединять результаты как один точный артефакт. Run 50177735655: fail всех четырёх SDK-install jobs (exit 127 в API36); 50177014468 cancelled. R02 остаётся OPEN; есть узкое положительное доказательство API36 для RC, не полная совместимость Android 16, без физического аудио, модема, системного диалога разрешений и production-подписи. Неуспешные профили не дали результата приложения, не доказанные баги. Не менять candidate ради исключения ошибок из истории.

CI-only: dev 091d3d1 (SDK cache, #15), [50181433824](https://github.com/fghjkl567/sentinel-android/actions/runs/50181433824) все три jobs PASS; dev c21844e (#16, warm Gradle caches/single emulator boot), [50183890698](https://github.com/fghjkl567/sentinel-android/actions/runs/50183890698) выполнялся при проверке. Integration e52b110 [50183910658](https://github.com/fghjkl567/sentinel-android/actions/runs/50183910658) и internal 5a68d9b [50183880640](https://github.com/fghjkl567/sentinel-android/actions/runs/50183880640) выполнялись; предыдущие heads успешны, но не доказательство новых. main d87f8c4 не изменён. #11–13 остаются draft. Документационный поток не менял приложение.

[Руководство пользователя](USER_GUIDE.md) и [порядок сообщения об ошибках](REPORTING.md) уточняют R07 и закрытое тестирование; не являются выполненными тестами приёмки.

## M39 — эксплуатационная документация CI/CD

[Архитектура и эксплуатация CI/CD](CI_CD.md) — актуальная точка контроля rollout. Разделяет dev/internal/main-rollout и hardened integration e52b110, описывает точный master-tip release gate; исторические записи runs выше сохраняются. Новая production-подпись, полный rollout и R06 пока не подтверждены.
