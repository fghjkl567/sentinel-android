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
