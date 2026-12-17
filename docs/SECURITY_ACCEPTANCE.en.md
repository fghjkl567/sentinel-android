# Security acceptance mapping — M38

[Russian](SECURITY_ACCEPTANCE.md) · [Threat model](THREAT_MODEL.en.md) · [Release gates](RELEASE_ACCEPTANCE.en.md)

OWASP MASVS v2 control groups; reviewed online 2026-12-18. Proposed tailored MAS-L1 baseline, MAS-L2 depth for local auth/crypto/storage and MAS-P privacy, based on the threat model. Not a certification or claim of passing every control. MAS-R is deferred as an explicit risk-based decision, not a blanket pass. Mapping is to existing Sentinel acceptance IDs, not a duplicate roadmap.

Evidence baseline ef59ab6, CI 50166071272 build/API23/API29 PASS. Test classes include AppLockStoreTest, EncryptedVaultStoreTest, EventLoggerTest, PinEncryptedVaultStoreTest, VaultKeyManagerTest, VaultMigrationCoordinatorTest, Pbkdf2HmacSha256Test, AudioDiagnosticsTest and UiTextTest. Suite pass is not complete MASVS evidence. PARTIAL = some code/tests observed; OPEN = unmet verification or implementation; PLANNED = future feature; N/A-current = conditional on current scope, verify before release; DEFERRED = risk decision pending owner approval. All newly mapped acceptance scenarios remain NOT RUN unless a later evidence record establishes a result.

| MASVS control | Flow | Sentinel tests | Evidence state | Required review |
|---|---|---|---|---|
| MASVS-STORAGE-1 | F05/F06/F08 | V01,V05–V07 | PARTIAL | Check AES-GCM readback, legacy upgrade, missing key and no plaintext fallback. |
| MASVS-STORAGE-2 | F01/F04/F07 | V02,V10,V11,R05 | OPEN | Logs, backup, RAM lifetime, clipboard, screenshots, external copies. MASTG-TEST-0203/0216/0262/0289. |
| MASVS-CRYPTO-1 | F05/F06/F08 | V04–V07 | PARTIAL | Verify algorithms, IV uniqueness, AAD/version, KDF vectors, tamper; no FIPS claim. |
| MASVS-CRYPTO-2 | F05/F06/F08 | V02,V05–V10 | OPEN | Key lifecycle, independent aliases, session close, rewrap, no key recreation on corrupt read, revocation. |
| MASVS-AUTH-1 | F05 | R05 | N/A-current | No own backend/account auth; revisit if backend added. |
| MASVS-AUTH-2 | F05/F08 | A03–A04,V04,V08 | OPEN | Local PIN, durable manual latch, grace, process death, delayed callback; PIN vs vault. |
| MASVS-AUTH-3 | F08/F09 | V03–V09 | PLANNED | Re-auth for future export/rekey/destructive actions; not implemented. |
| MASVS-NETWORK-1 | F04 | N03,R05 | PARTIAL | TLS platform trust, no cleartext, redirects, response bounds, request redaction; network trace on test data. |
| MASVS-NETWORK-2 | F04/F09 | N03,R05 | N/A-owned-endpoints | OpenCellID third-party endpoint not controlled by Sentinel; no blind pinning. Review pinning/rotation for owned endpoint. |
| MASVS-PLATFORM-1 | F01/F07/F09 | A03,A05,P09–P11,R05 | OPEN | Merged manifest, exported components, permission denial/revoke, explicit intents, future FGS/Tile gates. |
| MASVS-PLATFORM-2 | F09 | R05 | N/A-current | No WebView in reviewed main components; verify merged artifact and future maps. |
| MASVS-PLATFORM-3 | F05/F07 | V02,V10,R05 | PARTIAL | FLAG_SECURE present; task snapshots, input/IME, overlay, UI lock tests; MASTG-TEST-0289. |
| MASVS-CODE-1 | F02 | R02,R05 | OPEN | API23 minimum as compatibility choice; disclose old OS risk, review security patch/support scope. |
| MASVS-CODE-2 | Release | R06,R07 | OPEN | Trusted update channel, signature continuity, verified upgrade; disclose obsolete builds. |
| MASVS-CODE-3 | Dependencies | R05,R06 | OPEN | Inventory/SBOM, known vulnerabilities, license, Gradle and Actions review; pinning not proof of security. |
| MASVS-CODE-4 | F03/F04/F06/F09 | N03,V01,V06,R05 | OPEN | Bounds/untrusted JSON/legacy/URI/IPC parsing; negative tests and cancellation. |
| MASVS-RESILIENCE-1..4 | Artifact / OS | R05,R06 | DEFERRED | No-root local app does not promise compromised-OS resistance. Review signing, tampering, debug flag; no mandatory Play Integrity/root detection pending decision. |
| MASVS-PRIVACY-1 | F01–F09 | A05,N03,V02,R05 | OPEN | Minimization, just-in-time permissions, typed metadata, no hidden background capture/network. |
| MASVS-PRIVACY-2 | F02/F03/F04 | N01–N03,R05 | OPEN | Prevent unnecessary identification/fingerprinting, no IMEI/IMSI/MAC; external request only with consent. |
| MASVS-PRIVACY-3 | F01–F09 | R07 | OPEN | Clear RU/EN notices, actual fields, retention, limitations, planned vs current. |
| MASVS-PRIVACY-4 | F06/F09 | V03,V08,V10,R07 | PLANNED | Retention/delete/export and privacy choices; no claim of missing controls. |

## MASTG references and evidence procedure

- [MASTG-TEST-0203 — runtime logging](https://mas.owasp.org/MASTG/tests/android/MASVS-STORAGE/MASTG-TEST-0203/) → F04/F05/F06, V11/R05.
- [MASTG-TEST-0216 — backup exclusion](https://mas.owasp.org/MASTG/tests/android/MASVS-STORAGE/MASTG-TEST-0216/) → F05/F06/F07, V10/R05.
- [MASTG-TEST-0262 — backup configuration](https://mas.owasp.org/MASTG/tests/android/MASVS-STORAGE/MASTG-TEST-0262/) → F05/F06/F07, V10/R05.
- [MASTG-TEST-0289 — background screenshots](https://mas.owasp.org/MASTG/tests/android/MASVS-PLATFORM/MASTG-TEST-0289/) → F05/F07, V02/V10/R05.

MASTG references are selected verified examples, not exhaustive test coverage. OWASP changes its test/weakness identifiers over time; review the linked current test and applicability, record version/date. MASWE v1.0.0 was released 2026-08-17; avoid copying historical weakness IDs without checking the current mapping. Use authorized own/synthetic emulator and physical-device fixtures, do not collect real user secrets or conversations. Preserve FLAG_SECURE; no weakening the app for acceptance. Runtime network evidence may use synthetic endpoint/controlled test build only, never ship debug trust overrides.

## Release evidence record

For each applicable row: MASVS control, SEC/acceptance IDs, variant, source SHA, artifact SHA-256/signature, test environment/API/OEM, method, result PASS/FAIL/SKIPPED/NOT RUN/N/A, sanitized evidence link, reviewer and residual risk. N/A requires rationale; PARTIAL is not PASS. P0 feature gates cannot be waived by green debug CI. Fix high-severity verified issues or disable affected feature; explicit owner review for residual risks. Keep no private logs in public issues/artifacts.

## References

- https://mas.owasp.org/MASVS/
- https://mas.owasp.org/Profiles/Using-MAS-Profiles/
- https://mas.owasp.org/MASTG/
- https://mas.owasp.org/news/2026/08/17/maswe-v100-release/
- https://developer.android.com/identity/data/autobackup

## M38/M39 — dependency and license baseline (2026-12-18)

Source inspection ef59ab6, not a resolved SBOM or vulnerability scan. GitHub repository license metadata is null and no LICENSE/NOTICE/COPYING file was found in the inspected tree; do not select a Sentinel source license or change repository visibility without owner decision. No gradle.lockfile or verification-metadata.xml was found. The integration branch has separate wrapper/signing hardening; inspect final RC rather than extrapolate from dev.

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

License labels above describe upstream projects, not a complete notice list for the final APK. Resolve releaseRuntimeClasspath, debug and androidTest separately; inventory coordinates/version/hash/source/license and transitive dependencies, generated/embedded assets and tooling. Verify per-artifact license/NOTICE and distribution obligations; SBOM and third-party notices must refer to exact release SHA/artifact. Obtain owner approval of project license and third-party obligations before external distribution; private/internal testing is a separate scope, not a legal conclusion. Review OpenCellID data terms separately from software licenses; do not copy competitor code/assets or vendor demos without permission/license review. Future maps, codecs, AI and native DSP libraries require a fresh dependency/privacy review. No dependency upgrade, lockfile, generated SBOM or license file created by this docs PR.

Integrity checklist: pin/lock resolved versions where appropriate, verify trusted checksums/signatures from independently reviewed provenance (do not blindly trust generated metadata), scan known vulnerabilities on resolved graph, review workflow dependencies and trusted sources, then verify exact signed APK/AAB. A matching checksum is not proof of vulnerability-free code. R05/R06 remain OPEN.

- [AndroidX upstream license](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt)
- [Kotlin upstream license](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt)
- [Coroutines upstream license](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt)
- [JUnit 4 license](https://junit.org/junit4/license.html)
- [Android test runner source license header](https://github.com/android/android-test/blob/main/runner/android_junit_runner/java/androidx/test/runner/AndroidJUnitRunner.java)
- [Gradle dependency verification](https://docs.gradle.org/current/userguide/dependency_verification.html)
- [Gradle dependency locking](https://docs.gradle.org/current/userguide/dependency_locking.html)
