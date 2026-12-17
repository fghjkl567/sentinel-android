# Матрица приёмки, релиз и передача разработки — M37–M40

[English](RELEASE_ACCEPTANCE.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md)

[ADDED] Проектный контракт реализации и приёмки; не реализация и не отметка о прохождении тестов. Перед изменением кода сверить фактический SHA.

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
