# Матрица приёмки безопасности — M38

[English](SECURITY_ACCEPTANCE.en.md) · [Threat model](THREAT_MODEL.md) · [Release gates](RELEASE_ACCEPTANCE.md)

Группы OWASP MASVS v2; онлайн-проверка 2026-12-18. Предлагается адаптированный MAS-L1 baseline, углубление MAS-L2 для local auth/crypto/storage и MAS-P privacy по модели угроз. Не сертификация и не заявление о прохождении всех controls. MAS-R отложен как явное решение по риску, не blanket PASS. Привязка к существующим ID приёмки Sentinel, не второй Roadmap.

База ef59ab6, CI 50166071272 build/API23/API29 PASS. В коде есть AppLockStoreTest, EncryptedVaultStoreTest, EventLoggerTest, PinEncryptedVaultStoreTest, VaultKeyManagerTest, VaultMigrationCoordinatorTest, Pbkdf2HmacSha256Test, AudioDiagnosticsTest и UiTextTest. PASS suite не равен полной приёмке MASVS. PARTIAL — часть кода/тестов есть; OPEN — требуется реализация или проверка; PLANNED — будущая функция; N/A-current — условно неприменимо в текущем scope, проверить до релиза; DEFERRED — решение по риску требует владельца. Все новые сценарии NOT RUN до отдельной записи доказательств.

| MASVS control | Flow | Sentinel tests | Статус доказательств | Требуемая проверка |
|---|---|---|---|---|
| MASVS-STORAGE-1 | F05/F06/F08 | V01,V05–V07 | PARTIAL | Проверить AES-GCM readback, legacy upgrade, missing key и no plaintext fallback. |
| MASVS-STORAGE-2 | F01/F04/F07 | V02,V10,V11,R05 | OPEN | Логи, backup, RAM lifetime, clipboard, screenshots, внешние копии. MASTG-TEST-0203/0216/0262/0289. |
| MASVS-CRYPTO-1 | F05/F06/F08 | V04–V07 | PARTIAL | Проверить алгоритмы, IV uniqueness, AAD/version, KDF vectors, tamper; без заявления FIPS. |
| MASVS-CRYPTO-2 | F05/F06/F08 | V02,V05–V10 | OPEN | Key lifecycle, independent aliases, session close, rewrap, no key recreation on corrupt read, revocation. |
| MASVS-AUTH-1 | F05 | R05 | N/A-current | Нет собственного backend/account auth; пересмотреть при добавлении backend. |
| MASVS-AUTH-2 | F05/F08 | A03–A04,V04,V08 | OPEN | Local PIN, durable manual latch, grace, process death, delayed callback; PIN vs vault. |
| MASVS-AUTH-3 | F08/F09 | V03–V09 | PLANNED | Re-auth для будущих export/rekey/destructive actions; не считать реализованным. |
| MASVS-NETWORK-1 | F04 | N03,R05 | PARTIAL | TLS platform trust, no cleartext, redirects, response bounds, request redaction; network trace на тестовых данных. |
| MASVS-NETWORK-2 | F04/F09 | N03,R05 | N/A-owned-endpoints | OpenCellID — сторонний endpoint, не управляемый Sentinel; не добавлять blind pinning. При собственном endpoint оценить pinning и rotation. |
| MASVS-PLATFORM-1 | F01/F07/F09 | A03,A05,P09–P11,R05 | OPEN | Merged manifest, exported components, permission denial/revoke, explicit intents, FGS/Tile future gates. |
| MASVS-PLATFORM-2 | F09 | R05 | N/A-current | WebView отсутствует в проверенных основных компонентах; перепроверить merged artifact и future maps. |
| MASVS-PLATFORM-3 | F05/F07 | V02,V10,R05 | PARTIAL | FLAG_SECURE есть; проверка task snapshots, input/IME, overlay, UI lock; MASTG-TEST-0289. |
| MASVS-CODE-1 | F02 | R02,R05 | OPEN | API23 minimum как compatibility choice; предупреждать о старой ОС, проверить security patch/support scope. |
| MASVS-CODE-2 | Release | R06,R07 | OPEN | Доверенный канал обновления, signature continuity, verified upgrade; не скрывать obsolete builds. |
| MASVS-CODE-3 | Dependencies | R05,R06 | OPEN | Inventory/SBOM, known vulnerabilities, license, Gradle and Actions review; не считать version pin доказательством безопасности. |
| MASVS-CODE-4 | F03/F04/F06/F09 | N03,V01,V06,R05 | OPEN | Bounds/untrusted JSON/legacy/URI/IPC parsing; negative tests and cancellation. |
| MASVS-RESILIENCE-1..4 | Artifact / OS | R05,R06 | DEFERRED | No-root local app не обещает стойкость к compromised OS. Оценить подпись, tampering, debug flag; без обязательной Play Integrity/root detection до отдельного решения. |
| MASVS-PRIVACY-1 | F01–F09 | A05,N03,V02,R05 | OPEN | Минимизация, разрешения just-in-time, typed metadata, no background capture/network. |
| MASVS-PRIVACY-2 | F02/F03/F04 | N01–N03,R05 | OPEN | Предотвращать unnecessary identification/fingerprinting, не собирать IMEI/IMSI/MAC; external request only consent. |
| MASVS-PRIVACY-3 | F01–F09 | R07 | OPEN | Понятные RU/EN notices, actual fields, retention, limitations, planned vs current. |
| MASVS-PRIVACY-4 | F06/F09 | V03,V08,V10,R07 | PLANNED | Управление retention/delete/export, privacy choices; не заявлять отсутствующие controls. |

## MASTG и процедура фиксации доказательств

- [MASTG-TEST-0203 — runtime logging](https://mas.owasp.org/MASTG/tests/android/MASVS-STORAGE/MASTG-TEST-0203/) → F04/F05/F06, V11/R05.
- [MASTG-TEST-0216 — backup exclusion](https://mas.owasp.org/MASTG/tests/android/MASVS-STORAGE/MASTG-TEST-0216/) → F05/F06/F07, V10/R05.
- [MASTG-TEST-0262 — backup configuration](https://mas.owasp.org/MASTG/tests/android/MASVS-STORAGE/MASTG-TEST-0262/) → F05/F06/F07, V10/R05.
- [MASTG-TEST-0289 — background screenshots](https://mas.owasp.org/MASTG/tests/android/MASVS-PLATFORM/MASTG-TEST-0289/) → F05/F07, V02/V10/R05.

MASTG — выбранные проверенные примеры, не полное покрытие тестами. OWASP меняет идентификаторы тестов/слабостей; сверять актуальный тест и применимость, фиксировать версию/дату. MASWE v1.0.0 выпущен 2026-08-17; не переносить старые IDs без проверки mapping. Использовать разрешённые собственные/синтетические fixtures на эмуляторе и устройстве, не собирать реальные секреты/переговоры. Сохранять FLAG_SECURE, не ослаблять приложение ради приёмки. Сетевая проверка — synthetic endpoint/контролируемая test build, не поставлять debug trust overrides.

## Запись доказательств релиза

Для каждой применимой строки: MASVS control, SEC/acceptance IDs, variant, source SHA, SHA-256/подпись артефакта, окружение/API/OEM, метод, результат PASS/FAIL/SKIPPED/NOT RUN/N/A, ссылка на очищенные доказательства, ревьюер и остаточный риск. N/A требует обоснования; PARTIAL не PASS. P0 gates не снимаются зелёным debug CI. Исправить подтверждённые high-severity проблемы или отключить затронутую функцию; владелец явно принимает остаточные риски. Не публиковать приватные логи в issues/artifacts.

## References

- https://mas.owasp.org/MASVS/
- https://mas.owasp.org/Profiles/Using-MAS-Profiles/
- https://mas.owasp.org/MASTG/
- https://mas.owasp.org/news/2026/08/17/maswe-v100-release/
- https://developer.android.com/identity/data/autobackup

## M38/M39 — зависимости и лицензии, исходная контрольная точка (2026-12-18)

Изучены исходники ef59ab6, не resolved SBOM и не сканирование уязвимостей. GitHub license metadata = null, LICENSE/NOTICE/COPYING в изученном tree не найдены; не выбирать лицензию Sentinel и не менять видимость репозитория без решения владельца. gradle.lockfile и verification-metadata.xml не найдены. В integration отдельно проведено wrapper/signing hardening; проверять конечный RC, не переносить выводы dev автоматически.

| Component | Declared version | Scope | Upstream license note (preliminary) |
|---|---|---|---|
| AGP | com.android.application 8.7.3 | build plugin | upstream Android build tools / exact artifact license review |
| Kotlin / Compose plugin | 2.0.21 | build / runtime stdlib resolved | Apache-2.0 upstream; exact artifact review |
| Compose BOM | 2024.12.01 | platform; resolved Compose versions not read | AndroidX upstream Apache-2.0; check each artifact |
| Activity Compose | 1.10.0 | runtime | AndroidX upstream Apache-2.0 |
| Compose UI / tooling-preview / Material3 | BOM-managed | runtime | AndroidX upstream Apache-2.0 |
| Lifecycle runtime/process | 2.8.7 | runtime | AndroidX upstream Apache-2.0 |
| Coroutines Android | 1.9.0 | runtime | Apache-2.0 upstream |
| Compose ui-tooling | BOM-managed | debug only | AndroidX upstream Apache-2.0 |
| JUnit | 4.13.2 | JVM test only | EPL-1.0 upstream |
| AndroidX Test runner/rules/ext:junit | 1.6.2 / 1.6.1 / 1.2.1 | instrumentation only | Apache-2.0 upstream examples; exact artifacts verify |

Лицензии выше относятся к upstream-проектам, не полный список notices конечного APK. Разрешить releaseRuntimeClasspath, debug и androidTest отдельно; инвентарь coordinates/version/hash/source/license, transitive dependencies, generated/embedded assets и tooling. Проверить license/NOTICE каждого артефакта и требования распространения; SBOM и third-party notices привязать к точному release SHA/artifact. Решение владельца по лицензии проекта и обязательствам третьих сторон до внешнего распространения; private/internal testing — отдельный scope, не юридическое заключение. Условия данных OpenCellID проверять отдельно от лицензий кода; не копировать код/ресурсы конкурентов или vendor demos без разрешения/license review. Будущие maps/codecs/AI/native DSP требуют нового dependency/privacy review. Этот docs PR не обновляет зависимости, не создаёт lockfile, SBOM или LICENSE.

Чек-лист целостности: pin/lock разрешённых версий где применимо, trusted checksums/signatures из независимо проверенного provenance (не доверять слепо сгенерированным metadata), проверка известных уязвимостей на resolved graph, review workflow dependencies и доверенных источников, затем проверка точного подписанного APK/AAB. Совпадающий checksum не доказывает отсутствие уязвимостей. R05/R06 остаются OPEN.

- [AndroidX upstream license](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt)
- [Kotlin upstream license](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt)
- [Coroutines upstream license](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt)
- [JUnit 4 license](https://junit.org/junit4/license.html)
- [Android test runner source license header](https://github.com/android/android-test/blob/main/runner/android_junit_runner/java/androidx/test/runner/AndroidJUnitRunner.java)
- [Gradle dependency verification](https://docs.gradle.org/current/userguide/dependency_verification.html)
- [Gradle dependency locking](https://docs.gradle.org/current/userguide/dependency_locking.html)
