# Threat model, data inventory and risk register — M02/M38

[Russian](THREAT_MODEL.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md) · [Privacy](PRIVACY.en.md) · [Security acceptance](SECURITY_ACCEPTANCE.en.md)

Read-only source review dated 2026-12-18, baseline dev/0.2-diagnostics ef59ab6. Not a penetration test, legal assessment or production audit. Draft #11/#12/#13 have CI success but are not integrated; #4/#5/#6 cover existing audit work. This document is authoritative for threat/flow classification, not implementation status.

## Scope and trust assumptions

Protect confidentiality of own diagnostic data, integrity of vault and UI state, consent, safe lifecycle, availability and honest evidence. Trust stock Android sandbox, Keystore and public APIs within their documented boundaries; trust user-controlled inputs only after validation. External recorder, compromised OS/root, privileged OEM apps, coercion, physical room access, malware with accessibility/IME access, and third-party cloud infrastructure are not fully controllable. No guarantee of detecting surveillance or defeating arbitrary audio recording; no access to other subscribers' communications.

## Trust boundaries

- B1 UI / Android IPC: exported launcher, system permission dialogs, keyboard, lifecycle, future tiles and notifications. No implicit authorization from an Intent.
- B2 Sensors / OS: AudioRecord, TelephonyManager, route, timestamps, cached/unknown values; treat samples/metadata as observations, not proof.
- B3 App memory / storage / Keystore: distinguish UI lock from cryptographic session, atomic per-file writes from transaction, encrypted storage from backup exclusion.
- B4 Network / providers: external OpenCellID HTTPS request, untrusted response, third-party retention not controlled; future maps/VPN/contacts require new consent and review.
- B5 Build / distribution: source, CI, dependencies, artifacts, signing, update; debug APK not production.
- B6 Physical environment: speaker/mic hardware, acoustic coupling, other recorders, hearing safety and attribution; calibration external.

## Data inventory (current unless marked planned)

| ID | Data | Flow | Retention / location | External transfer / limitation | Roadmap |
|---|---|---|---|---|---|
| F01 | PCM16 / microphone | AudioRecord → PcmFrameBuffer → RMS/FFT → UI | Memory only; until Stop/Lock, best-effort cleanup; waterfall 48 frames. | No intended PCM transfer/persistence; artifact test required. | M06/M11/M14 |
| F02 | Device / permission metadata | PackageManager, Build, AudioRecord.getMinBufferSize → DeviceCapabilityProfile | Model/OS/permissions in UI; property query does not start recording. | Local; #11 OEM declarations still draft. | M29 |
| F03 | Cell metadata | TelephonyManager → CellularDiagnostics → CellularRiskAnalyzer → UI | In-memory snapshot, may be cached; Lock does not fully clear. | Local until explicit OpenCellID lookup. | M30 |
| F04 | API key / cell identifiers | MainActivity → OpenCellIdLookup → HTTPS GET opencellid.org/cell/get | Key in String during request, input cleared; process cache lacks TTL/bound on dev. | Key, MCC/MNC, TAC/LAC, cell ID, RAT sent; server sees IP and request. GPS coordinates not sent. | M30 |
| F05 | PIN / verifier | MainActivity → AppLockStore → PBKDF2/HMAC Keystore | Salt/verifier, retry state and lock preferences in private SharedPreferences; no intentional raw PIN persistence. | Local; PIN is not active journal key. | M25/M26 |
| F06 | Event history | MainActivity.recordEvent → EventLogger → EncryptedVaultStore | Up to 1000 events/2 MiB serialized; noBackupFilesDir; legacy plaintext on upgrade, removed after read-back. | Local; generic strings, future M23 typed allowlist required. | M23/M26/M28 |
| F07 | Preferences / UI | sentinel_lock, sentinel_appearance; Compose state | PIN settings/theme/view in private prefs; sensitive UI in memory; FLAG_SECURE set. | No guarantee against external camera, IME, OEM transfer or compromised OS. | M25/M28 |
| F08 | PIN wrapped DEK / migration | VaultKeyManager → PinEncryptedVaultStore → VaultMigrationCoordinator | Standalone primitives; wrapper, pepper, intent, MAC manifest; not wired to live EventLogger. | Local; session/transaction integration gate. | M26 |
| F09 | Future media / maps / VPN / export | SAF / provider adapters / VpnService / export | Planned; separate quotas, permissions, consent, deletion. | Not current flows; new review before implementation. | M20/M24/M33–M36 |

## Risk register and implementation handoff

P0 is a release/feature gate, not automatically a confirmed critical vulnerability. P1 requires review/mitigation in the affected scope. SEC identifiers are documentation tracking IDs, not CVEs or new milestones. Findings are static observations and design gaps, not tested exploits.

| ID | Priority | Roadmap | Evidence / risk | Acceptance | Handoff |
|---|---|---|---|---|---|
| SEC-01 | P0 / feature gate | M23/M26 | PIN is a UI gate; EventLogger uses independent Keystore AES key; PIN coordinator not wired. | V02,V05–V07 | PIN-bound writer only after verified transaction and session lifecycle. Do not claim current journal is PIN-encrypted. |
| SEC-02 | P0 | M05/M25 | AppLockStore.shouldLockOnLaunch depends on autoLockEnabled; dev lacks durable manual latch. PR #4/#5 already address scope. | V04,V08 | Reconcile existing fix; test recreation, process death, write failure, manual lock with auto-lock off. |
| SEC-03 | P1 | M05/M23/M30 | MainActivity.lockInterface clears audio/PIN/key field but not cellObservations, cellFindings, openCellIdResult or every lookup/job. Journal state clears in a separate effect. Late completion/retained state risk. | A02–A04,V02,N03 | Make Lock a generation boundary for sensitive results; test races and cancellation; no physical RAM-erasure claim. |
| SEC-04 | P1 | M05/M25 | AppLockStore and lifecycle use currentTimeMillis for grace/rate limits; clock-change risk, no device bypass demonstrated. | A04,V04 | Test clock/timezone changes, reboot, commit failure, cancellation; monotonic live deadline, fail closed on ambiguity. |
| SEC-05 | P1 | M28 | allowBackup=false, noBackupFilesDir vault; no explicit backup rules in source manifest; OEM transfer and merged manifest unverified. | V10,R05 | Test API23/31+/OEM D2D, prefs/wrappers, legacy log; no universal transfer exclusion claim. |
| SEC-06 | P1 | M30 | Dev OpenCellIdLookup reads unbounded body and uses unbounded map; PR #6 adds bounds but is unmerged. Redirect/TTL/privacy separate. | N03,R05 | Integrate #6 after review; test bounded response, cache, cancellation, redirects, redacted URL and key. |
| SEC-07 | P1 / docs | M29 | getMinBufferSize gives candidates, not AudioRecord creation/start. PR #11 adds OEM declarations, not physical verification. | D05,D11,N01 | Corrected in PRIVACY/ARCHITECTURE in this PR; separately verify actual source/rate/route. |
| SEC-08 | P1 / docs | M02/M40 | Planned masking, maps, wireless/VPN and emergency flows sometimes written in present tense. | R07 | Explicitly separate deployed, draft and planned; prohibit absolute claims. |
| SEC-09 | P1 | M23/M28 | Dev EventLogger.parseLegacy limits first 4000 lines before takeLast(1000); #5 fixes tail. Journal accepts generic strings, not typed allowlist. | V01,V11 | Do not duplicate #5; verify migration fixture and M23 allowlist, preserve last valid ciphertext. |
| SEC-10 | P1 | M04/M07/M19 | Future service foreground start and PIN gate unimplemented; manifest only launcher Activity. Future expansion risk, not current exposed service. | A01–A10,P09–P11 | Check merged manifest and authorized commands, notification Stop, revoke, no hidden starts. |
| SEC-11 | P1 | M13/M17/M18 | Digital level/FFT cannot establish hearing safety or unrecoverable speech. Misleading-claim risk. | D09–D11,P12–P13,R04 | External calibrated lab evidence; NUHF research-only, ordinary masking not a guarantee. |
| SEC-12 | P1 | M38/M39 | Debug CI PASS does not prove production security, signing, dependency integrity or MASVS compliance. | R05–R07 | Verify exact signed artifact, SBOM, dependency review, no secrets, release variant. |

## External leakage surfaces outside Sentinel's vault (0.45)

Encrypted storage under `noBackupFilesDir` and Duress key revocation protect only data inside Sentinel's app sandbox. The threat model explicitly accounts for five external surfaces where derived data can leave the vault:

1. **Exports (SAF: redacted Markdown reports, spectrogram snapshots, PCAP/JSON, GeoJSON):** created only by explicit user action (`ACTION_CREATE_DOCUMENT`), excluding raw PCM audio, PINs and API keys. Once written outside the sandbox, the copy is controlled by the OS/storage provider, is not encrypted by Sentinel's keys, and is not removed by Duress erasure.
2. **Android backups & device-to-device transfer:** `AndroidManifest.xml` sets `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:dataExtractionRules="@xml/data_extraction_rules"` excluding all domains (`root`, `file`, `database`, `sharedpref`, `external`) for both `cloud-backup` and `device-transfer` (verified by `VaultFailureAndBackupMatrixTest` and `bmgr` LocalTransport). Root-level backups or non-compliant OEM transfer tools remain outside an ordinary app's control.
3. **Screenshots & screen recording:** `MainActivity` sets `FLAG_SECURE`, blocking system screenshots, Recents thumbnails and standard screen capture. It cannot defend against external cameras, shoulder-surfing or a compromised OS.
4. **Notification previews:** ongoing notifications (`SentinelMonitorService`, `AudioMaskingService`) and trigger alerts exclude PINs, API keys, raw journal rows and full tower IDs, and offer global/per-trigger toggles plus a Stop action. Notification presence on the lock screen still depends on system lock-screen settings.
5. **Clipboard & external copies:** copying reports or snapshots uses `SensitiveClipboard` (`ClipDescription.EXTRA_IS_SENSITIVE` on Android 13+). Third-party IMEs, clipboard managers, cloud drives or messaging apps receiving pasted/shared content are outside Sentinel's control and are not erased by app cleanup.

## Residual risk and evidence discipline

Confidentiality of data at rest does not cover unlocked/in-process access, compromised OS, screenshots from another camera or exported copies. Authentication is not authorization for every later asynchronous result. No app can guarantee complete memory zeroization or physical NAND erase. Require feature-specific opt-in, clear stop/revoke, bounded retention, explicit unknown status and no hidden network/capture. M38 must map evidence to exact SHA and artifact; static review, test authored, CI pass, physical validation and signed production validation are distinct. A risk is closed only by verified integration and applicable tests, or explicit owner acceptance with restricted scope and known limitations.
