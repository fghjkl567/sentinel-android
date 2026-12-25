# Roadmap

## Compatibility baseline
- [x] Set the minimum supported version to Android 6.0 (API 23).
- [x] On 21 December 2026 all API 29 instrumentation tests passed for RC (53) and Diagnostics (55). On API 23 Diagnostics passed two audio tests, permission denial and grant, and measurement start/stop with host audio disabled.
- [x] On API 29 replacing the original RC debug APK with the new RC and then Diagnostics preserved manual lock, PIN, disabled auto-lock, both AUDIO entries and microphone permission. RC rejected a wrong PIN. Diagnostics reflected permission revocation.
- [x] Tested three 0.1.0 release APKs signed with one disposable key on API 29. Both replacements preserved PIN, manual lock, disabled auto-lock, permission and two AUDIO entries. No version code increase was tested.
- [x] Reconciled PR #10 with RC. Retained both hardened workflows and all required checks.
- [x] Reconciled PR #7 with Diagnostics. Linked the contracts and separated historical results from current QA.
- [x] Verify required checks on the exact commits before promotion (`0f73926`: `fastCheck` 345/345 + JaCoCo 98.0%/87.3% + Lint 0, `tools` 22/22, `shellcheck`, `offline` APK, `headless_api34` `AndroidKeyStoreIntegrationTest` 4/4 & `bmgr` backup denial; see [QA_CHECKPOINT.md](QA_CHECKPOINT.md)).
- [x] Google APIs 26 passed all seven checks on a fresh emulator with master APK `018e19a` and a [local runner fix](qa/api26-logcat.patch). No ANR or fatal exception appeared in captured logs.
- [ ] Finish [Google APIs acceptance](QA_CHECKPOINT.md). API 28, 30 and 35 scripts passed with system ANRs. On API 36 the phone process previously stopped responding before installation. Two runs on 22 December stopped at the same stage with System UI ANRs. After two System UI ANRs, API 33 passed all seven checks on a separate KVM host. API 31 passed all seven checks on the same host.
- [x] Verify the debug APK on local AOSP x86_64 emulators (2026-12-20). All four booted, installed the APK and launched the app. Smoke checks passed after UI automation fixes. Permission state was checked using ADB grants.
  - RC (app sources from `557bea4`): 29/29 unit tests. Lint reported 0 errors and 13 warnings. Instrumentation passed 53/53 on **each** API (29, 23, 35 and 36), including Keystore and vault tests.
  - Diagnostics (`60bb2df`): 43/43 unit tests. Lint reported 0 errors and 17 warnings. Instrumentation passed 46/46 on each API after fixing the PIN retry delay exposed on API 29.
  - No app crashes or ANRs appeared in the collected logs. The first API 36 RC run recorded an ANR in the system phone process (`com.android.phone`). Monitor it if startup stalls recur.
- [x] On the API 23 RC emulator, deny microphone access in the Android dialog, request it again and allow it. Start and stop measurement. The UI reported 48.0 kHz and a sample level of −82.7 dBFS, then “Measurement stopped”. Host audio was disabled. This validates the emulator flow only.
- [ ] Validate installation, runtime permissions, real microphone capture and Keystore behavior on a physical Android 6.0 device.
- [x] Evaluate a separate API 19 / Android 4.4 legacy client; do not weaken the primary app security model for compatibility (see [API 19 evaluation ADR](ADR_API19_LEGACY_EVALUATION.en.md))

## 0.1 — foundation
- [x] The device profile refreshes off the main thread without extra permissions or network requests. On failure the card keeps the last successful result and offers a retry.
- [x] Compose application shell
- [x] Local-first privacy policy
- [x] Structured local encrypted event journal (`AES-256-GCM`) with redacted SAF export and `EXTRA_IS_SENSITIVE` clipboard copy
- [x] Explicit microphone permission flow
- [x] User-started AudioRecord session with visible measurement state
- [x] Live RMS signal level in dBFS; samples discarded in memory
- [x] Live FFT spectrum with dynamic bands selected from actual AudioRecord sample rate
- [x] Device Capability Profile: Android/API level, audio probes, telephony/microphone features, granted permissions and Keystore availability
- [x] Device-specific audio input capability report (`AudioInputResponseReport`: Nyquist limit, max band, source, and HPF/ultrasonic hardware caveats)
- [x] Probe microphone sample rates (48/44.1/32/16 kHz)
- [x] Respect Nyquist limit and omit unsupported bands
- [x] Calibrate and estimate microphone path response (`MicrophoneResponseEvaluator`, audible 440 Hz–12 kHz test tones & `AudioInputResponseReport`); high sample rate does not guarantee ultrasonic sensitivity
- [x] Ultrasonic analysis gated on hardware and audio path support (`AudioHardwareCapabilities` + `BeaconScanResult.HardwareUnsupported`)
- [x] Low-frequency/infrasound assessment bounded by sensor HPF roll-off (`AudioInputResponseReport.lowFrequencySummary`)
- [x] Audible test tones (`CalibrationToneGenerator` 440 Hz–12 kHz, zero ultrasound), noise-floor baseline and repeatable spectrogram snapshots
- [x] Add adjustable room noise-floor calibration (3–30 s median baseline with `+dB` delta) and automatic 50/60 Hz mains-hum markers from the regional profile
- [x] GitHub Actions debug build, JVM tests, Android Lint and APK artifact workflow
- [x] Tag-triggered signed APK/AAB workflow (requires signing secrets)
- [ ] Configure signing secrets and publish first signed release

## 0.2 — device privacy
- [x] Installed-app permission inventory honoring Android 11+ package-visibility rules (`AppAuditScreen` / `AppPermissionAuditor` / `AppPermissionAuditInspector`, without `QUERY_ALL_PACKAGES`)
- [x] Inspect Sentinel's own sensitive permissions and grant state
- [x] Link to Android privacy dashboard and Sentinel app settings
- [x] App-op/privacy guidance using public Android APIs (`AppPrivacyGuidanceCatalog`)
- [x] User-triggered read-only cellular snapshot through public Android telephony APIs
- [x] Explain permission/device limits; no silent scanning or upload
- [x] Persistent local diagnostic event history with stale-cache freshness checks (`ageSeconds > 60 s`) and familiar-cell baseline comparison
- [x] Local environment baseline with confidence, timestamps and user-controlled retention (`CellBaselineTracker`, `CellChangeTimeline`, `StorageLimitsConfig`; zero automatic upload)
- [x] Broader cellular coverage across radio technologies and OEM variants (`SafeTelephonyCellProvider` / `CellularDiagnostics` for 5G NR, LTE, WCDMA, TD-SCDMA, GSM, CDMA, API 23–35 guards and `Top25DeviceMatrixTest`)

## 0.25 — cellular security
- [x] Read available serving/neighbor-cell metadata through permitted Android APIs
- [x] Track Cell ID, TAC/LAC, MCC/MNC, RAT, channel/band and signal changes where exposed (`CellChangeTimeline` with adjustable cap)
- [x] Initial conservative indicators for 2G registration, serving-cell changes and large signal steps
- [x] Added RAT-aware heuristics (2G downgrade, RAT/MCC/MNC/TAC/LAC changes, >60 s stale cache warning, multiple registered cells, neighbor-list drop and same-RAT-only signal-step comparison)
- [x] Broader RAT-aware heuristics for possible rogue BTS / IMSI-catcher indicators (`CellularRiskAnalyzer`: 5G/4G→2G & →3G downgrades, regional 2G/3G sunsets, unusually strong 2G signal, intra-RAT signal jumps, neighbor wipeout, OpenCellID/hybrid absence)
- [x] Add an offline radio-channel decoder (`ARFCN`, `UARFCN`, `EARFCN`, `NR-ARFCN` to band and MHz) and a two-tier ITU-T E.212 registry covering ~240 countries/territories (MCC, ITU Region 1/2/3, 50/60 Hz mains and 2G/3G sunset overrides including CIS, Turkey, Germany/EU, US and UAE) with auto-by-MCC and manual override
- [x] Store a local baseline of familiar cells with user-adjustable optional limits/retention and manual clear (distinguishing familiar vs newly observed cells)
- [x] Explicit OpenCellID lookup with per-request key, response validation and session cache
- [x] Hardened OpenCellID lookup with redirect blocking, HTTP 200 error parsing without raw server echoes, configurable cache TTL (15-minute default) cleared on lock and pre-send field preview
- [x] Add international cell database sources (offline Room cache for OpenCelliD/MLS SAF CSV dumps + BeaconDB → Unwired Labs fallback chain with automatic Room caching)
- [x] Provider API keys (OpenCellID / Unwired Labs / maps) stored encrypted (`AES-256-GCM` / Android Keystore in `noBackupFilesDir`) and cleared from RAM on lock; per-BS auto-verification and Cell Blacklist rules are configurable in Settings
- [x] OpenCellID attribution and CC BY-SA 4.0 disclosure
- [x] Encrypted persistent cache (`EncryptedCellCacheStore`, AES-256-GCM in `noBackupFilesDir` under `KeySlot.CELL_CACHE` with TTL & cap) and pluggable provider adapters (`CellLookupProviderAdapter`: BeaconDB, Unwired Labs, fallback chain)
- [x] Explain missing fields, platform restrictions, cache age and non-forensic limits
- [x] Calibrated confidence rationale across multiple observations (`CellBaselineTracker`: low/medium/high confidence accounting for Android cache age)
- [x] No silent scanning, interception or collection of other subscribers' identifiers (enforced in manifest and `PrivacyBoundaryAuditTest`)

## 0.26 — mobile-network ciphering
- [x] Display the negotiated GSM air-interface cipher only when a trusted modem/diagnostic source explicitly exposes it; never infer it from signal strength or RAT alone (`CellularCipherAssessment`)
- [x] Explain A5/0 (no GSM air-interface ciphering), legacy A5/1 and A5/2, A5/3 (KASUMI), and A5/4 (128-bit key variant), with security status and historical context in the expandable cellular cipher reference
- [x] Distinguish GSM A5 ciphering from UMTS/LTE/5G security algorithms (UEA/EEA/NEA + SUCI) and end-to-end app encryption (E2EE)
- [x] Attach source, availability and timestamp to every cipher observation (`source`, `availability`, `observedAtMs`); display “unknown/not exposed” when Android does not expose the negotiated algorithm
- [x] No passive interception, IMSI capture, downgrade attempts, or definitive IMSI-catcher claims

## 0.3 — network diagnostics
- [x] Opt-in local VPN metadata inspection (`LocalDnsVpnService`, DNS-only route without intercepting or breaking normal traffic)
- [x] DNS and connection event logging (`NetworkMetadataLog` with adjustable optional cap, lock cleanup and passive `LinkProperties` audit)
- [x] Export redacted network metadata (PCAP / JSON) via SAF for external inspection (`NetworkMetadataExporter`)
- [x] Clear limits and no unsupported attribution claims

## 0.3.1 — modular architecture and module toggles
- [x] Extract device profile, acoustic, cellular, privacy and lock/setup screens from `MainActivity` into independent MVVM/UDF components with no cross-feature references
- [x] Document forward-looking module boundaries and Gradle split triggers (`:core:model`, `:core:vault`, `:core:ui`, `:feature:*`, `:data:*`) in architecture docs and ADR-09
- [x] Add a diagnostic module registry with local preference persistence so users can disable and re-enable modules (all enabled by default) without disabling core protection (`FLAG_SECURE`, PIN lock and journal)
- [x] Ensure disabling a module immediately stops active resources and clears sensitive memory (microphone capture, cell snapshots, OpenCellID API key and cache) and lazily instantiates ViewModels only for enabled modules
- [x] Allow disabling external OpenCellID lookup independently while keeping local cellular diagnostics active
- [x] Define narrow module lifecycle and journal-sink contracts and prepare staged extraction of a pure-Kotlin `:core:model` module (DSP, heuristics, schemas) and isolated `:core:vault` without weakening JaCoCo gates
- [x] Verify performance, accessibility (320 dp / 200%, TalkBack) and focus order across module toggle states without unnecessary scrolling
- [x] Add quick-jump navigation chips for active modules, an `offline` build flavor without `INTERNET` permission, and a redacted diagnostic report export via Android SAF (`ACTION_CREATE_DOCUMENT`)

## 0.35 — active privacy controls
- [x] Audio masking mode, separate from microphone diagnostics, with explicit start/stop and visible playback state
- [x] Locally generated noise with adjustable level, spectrum/profile and safe output-level guidance
- [x] User-imported audio tracks through Android Storage Access Framework (`OpenMultipleDocuments`, URI links only without copying files); selectable track/noise mix, playback order and per-profile settings (`MaskingMixConfig`)
- [x] Audio focus, output-route changes, interruption handling (`AudioMaskingEngine`) and foreground-service notification with Stop action for background playback (`AudioMaskingService`)
- [x] Masking must not capture microphone audio or upload audio; imported files remain user-controlled
- [x] Wireless privacy profiles showing airplane mode, Wi-Fi, Bluetooth, mobile-network and location state
- [x] Add a "Private meeting" radio-perimeter checklist (including NFC and 2.4/5/6 GHz Wi-Fi bands) and an active recording-session and audio-route indicator via public APIs (`AudioManager.activeRecordingConfigurations`, `AudioDeviceInfo`)
- [x] Add a Device Hygiene & audio-route checklist (screen lock, `ADB_ENABLED`, developer options, security patch, active recording session count via `AudioManager.activeRecordingConfigurations`, and external audio inputs / `Mic-Lock` via `AudioDeviceInfo`, zero extra permissions)
- [x] Add a passive BLE unknown-tracker detector, passive Wi-Fi inspector (encryption and duplicate-SSID context) and Room Check wizard
- [x] Add an ultrasonic beacon rule engine (`>= 17.5 kHz` band isolation, `ASK` / `NOTIFY_LOG` / `IGNORE` / optional location-scoped `locationTag` rules, audible pitch-down preview), explicit opt-in `ForegroundService` background monitoring (`SentinelMonitorService`) with a persistent notification and Stop action, and explicit opt-in beacon counter-noise/triggers with hearing/pet/speaker safety warnings (see [reference](ACOUSTIC_PROTECTION_REFERENCE.en.md))
- [x] Add speech-shaped masking noise, engineering FFT mode (window functions `HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`, *Peak Hold*) and an optional microphone-hold mode with honest Android 10+ concurrent-capture status
- [x] Open relevant Android system panels/settings where direct control is restricted; never silently toggle protected system settings
- [x] Read-only cellular network-mode status and guided links to preferred-network settings; direct 2G/3G/LTE/5G switching only where explicitly permitted by platform/OEM
- [x] Location-source and triangulation analysis combining available cell, Wi-Fi and GNSS observations with timestamps and confidence (`LocationContextEvaluator`)
- [x] User-controlled privacy profiles (`PrivacyProfile`) and checklists; clearly distinguish observed state from actions the app cannot perform (`RadioControlBoundary`)
- [x] Live acoustic observation mode inspired by Skewy's live sound/frequency graphs: level meter, rolling spectrum (`SpectrumHistoryTracker`) and spectrogram (`SpectrumWaterfall`)
- [x] Configurable ultrasonic observation band (including 17.8–20 kHz only when the device's actual input path supports it via `UltrasonicBandPreset`); show sample rate, Nyquist limit and hardware caveats
- [x] Live peak/event markers, adjustable sensitivity/threshold, event timeline and optional local spectrogram snapshots (`SpectrogramSnapshotFormatter` via SAF / `EXTRA_IS_SENSITIVE`); never save raw microphone audio by default
- [x] Separate "observe" from "mask": observation is read-only analysis; masking playback is a distinct explicit action
- [x] Main / detailed information switch for map and acoustic views (`detailedView`; concise overview by default, technical metadata on demand)
- [x] App appearance settings: System / Light / Dark theme, persisted locally
- [x] Bring the Sentinel cover and feature illustrations to both README files. Keep screenshots separate.
- [x] Apply the Sentinel palette to light and dark Compose themes. Test text and control contrast.
- [x] Acoustic diagnostics distinguish waiting for samples, live levels and the last reading. Charts and threshold counts appear after the first sample.
- [x] Cellular diagnostics separate local device observations from the optional external OpenCellID lookup and label unavailable values explicitly.
- [x] Privacy, lock and journal settings are grouped together and distinguish app-access PIN protection from journal encryption.
- [x] Update the audio, cellular and privacy sections incrementally. Review [design tasks](DEVELOPMENT.en.md#sentinel-design) after each change.
- [x] Map screen with a user-selectable provider: Google Maps, Yandex Maps and OpenStreetMap (`MapProvider`)
- [x] Provider-neutral map layer for current location (only after permission and explicit user action), cell observations (with Safe/Dangerous tower toggles and Room loader), user annotations and confidence/accuracy overlays (`MapLayerScreen`)
- [x] Provider settings, attribution, API-key handling and graceful fallback (embedded offline `Canvas`); never embed private provider keys in the APK
- [x] Optional offline map/point import only through provider-approved downloads or compliant OpenStreetMap / GeoJSON via SAF; respect licensing and attribution
- [x] Keep map rendering separate from location collection; no background location tracking by default

## 0.4 — protected local vault
- [x] Specify App Lock and Duress PIN flow
- [x] Initial optional PIN setup and unlock UI
- [x] PBKDF2-HMAC-SHA-256 verifier plus Android Keystore HMAC key
- [x] Escalating delay after repeated incorrect PIN attempts
- [x] Background lifecycle handling with process lifecycle ON_STOP
- [x] Auto-lock toggle and configurable grace period (immediate/1/5/15/30/60 minutes)
- [x] Independent stop-microphone-on-background setting
- [x] Manual lock action
- [x] Configurable lifecycle timeout
- [x] Reauthenticate and commit the new PIN verifier and rewrapped journal key together. JVM tests cover four interruption points.
- [x] Offer PIN change with reauthentication. Allow PIN removal only before journal key enrollment.
- [x] JVM tests simulate write failures during PIN setup, removal and all three rotation writes. Previous access and successful retries are verified.
- [x] Standalone AES-256-GCM vault primitive with dedicated Android Keystore key
- [x] EventLogger integrated with authenticated AES-GCM vault; legacy migration requires read-back verification
- [x] Isolated PIN pair validation and Duress route rehearsal with retry delay checks. No activation, PIN storage or data deletion.
- [x] Implement a distinct Duress PIN (`DuressAndGuestPinStore` + `DuressDestructionCoordinator`) with an irreversible, clearly documented emergency flow; destructive behavior must never run during setup or verification
- [x] Wrap a random 256-bit DEK with PIN-based PBKDF2-HMAC-SHA-256 and a dedicated Keystore HMAC pepper.
- [x] Implement the isolated AES-256-GCM PIN-session store with the unwrapped DEK, AtomicFile, bounded payloads and a persistent destruction marker.
- [x] EventLogger supports explicit PIN access via `openPinJournal`, verified migration, resume and session closure.
- [x] Bind the primary PIN to the active EventLogger vault through crash-safe migration. Never derive the AES key directly from a short PIN.
- [x] Two simulated key wrapping commit failures preserved the original journal. Migration succeeded on retry. AOSP API 34 passed UI enrollment, process restart, unlock and relock.
- [x] Implement isolated `VaultMigrationCoordinator` with intent marker, authenticated manifest and read-back before legacy cleanup.
- [x] Separate the manifest authentication key in v3 and retain v2 read compatibility. Check CI for the specific commit.
- [x] The destruction marker blocks key unwrapping and initialization. AOSP API 34 rejects the old wrapping after Keystore key replacement under the same alias.
- [x] Isolated PIN vault cleanup can resume after key revocation. Requires a complete destruction marker. No app entry point.
- [x] JVM recovery after failed legacy key revocation preserves both copies on wrong PIN. Successful retry retains original and new entries without duplication.
- [x] Robolectric API 34 covers interrupted first writes of the migration intent, PIN journal and manifest. Retry with the correct PIN preserves entries. Ambiguous state blocks migration.
- [x] Robolectric API 34 simulates a full disk (`ENOSPC`) after a partial write of the migration intent, PIN journal or manifest. Tests verify migration retry and retention of the last committed entry after a failed append in both journal formats.
- [x] On AOSP API 34 the `bcbf751` → `dc2947a` debug upgrade retained the manual lock and both journal records across migration, PIN rotation and restart. See [QA results](QA_CHECKPOINT.md).
- [x] Test every migration interruption point: before/after temporary ciphertext write, wrapped-key write, manifest switch and old-key deletion (`VaultFailureAndBackupMatrixTest`); recovery selects one complete format and never silently discards the only decryptable copy
- [x] Test wrong PIN, corrupted wrapper, missing Keystore pepper, tampered ciphertext, process restart and device reboot (`VaultFailureAndBackupMatrixTest`); every failure remains fail-closed
- [x] Reopen a migrated journal after PIN verification and close it on lock, background timeout and UI disposal. Discard late sign-in results.
- [x] Keep the unwrapped DEK only in a short-lived in-memory session; clear session references on Emergency Lock, auto-lock, background timeout and app exit

- [x] Validate the marker and key revocation in individual stores. An incomplete marker blocks access. File cleanup waits for confirmation of revocation.
- [x] Revoke/destroy the wrapped vault key first, verify the vault is no longer decryptable, then perform best-effort ciphertext/file cleanup (`DuressDestructionCoordinator`)
- [x] Add optional emergency-contact notification (`EmergencyContactNotifier`) with explicit opt-in, preconfigured recipients/message, delivery-state reporting and a clear offline/failure path; do not promise silent or guaranteed delivery
- [x] Locking clears in-memory cell and journal views and rejects stale session results. Manual lock, restart and unlock verified on AOSP API 34.
- [x] Add a guest PIN as a restricted view over explicitly allowlisted data (`GuestAccessScope`), not a duplicate full vault or second copy of app data (`DuressAndGuestPinStore`)
- [x] Add a non-destructive Emergency Lock distinct from Duress; clear sensitive UI/session state without deleting keys or history
- [x] Define retry and explicit reset requirements after confirmed revocation in the [Duress design](DURESS_MODE_DESIGN.en.md).
- [x] A marker blocks access on launch and resume. On AOSP API 34 an unfinished `.new` write left the PIN journal and both migration files unchanged.
- [x] Implement startup recovery (`DuressDestructionCoordinator.inspectStartupRecovery` / `resumeCleanupOffline`) and explicit reset (`confirmExplicitReset`). Test interrupted migration with both journal formats (`DuressAndGuestSecurityTest`).
- [x] On Robolectric API 34 a partial destruction marker write on a full disk rolls back, preserves the key and files, and leaves the original journal readable after restart. An explicit retry completes key revocation and cleanup.
- [x] Test process death, interrupted erasure, Keystore invalidation, storage-full conditions, notification failure and repeated activation (`DuressAndGuestSecurityTest`)
- [x] All four AndroidKeyStore tests passed on each AOSP image (API 23, 34 and 35). JVM tests cover migration and tampering. See [QA results](QA_CHECKPOINT.md). Physical device validation remains open.
- [x] AOSP API 34 with LocalTransport denied backup of the installed app.
- [x] Verify backup/restore exclusions (`data_extraction_rules.xml`, `allowBackup=false`, `VaultFailureAndBackupMatrixTest`, `PrivacyBoundaryAuditTest`)

## 0.45 — emergency security and storage discipline
- [x] Document bounds and cleanup for every cache, journal, snapshot and imported-file workflow (`StorageBudgetCatalog` + user-adjustable optional `StorageLimitsStore`)
- [x] Keep rolling acoustic history in memory with a user-adjustable frame bound (24/48/96/192 frames, 0 audio files on disk)
- [x] Bound event-journal size/retention (`EventLogger.pruneRetention` + `JournalRetentionWindow`) and provide user-controlled cleanup (`EventLogger.clearEntries`)
- [x] Do not duplicate imported media (SAF URI references only in `AudioMaskingViewModel`) or create full duplicate vaults for guest/decoy access (`GuestAccessScope`, verified in `DuressAndGuestSecurityTest`)
- [x] Apply user-adjustable and optional quotas and eviction rules to caches and offline resources (`StorageLimitsConfig`, including unlimited/no-expiry modes and manual clear)
- [x] Do not claim secure physical overwrite on NAND flash; cryptographic erasure of per-vault keys is the primary emergency destruction mechanism
- [x] Include exports, Android backups, screenshots, notification previews and copies outside Sentinel's vault in the threat model (see [threat model](THREAT_MODEL.en.md))
- [x] Mark sensitive clipboard operations (`EXTRA_IS_SENSITIVE` on Android 13+) and prevent API-key or report leakage through clipboard history (`SensitiveClipboard`)
- [x] Document that ordinary Android apps cannot wipe the whole device or other apps' data without separate system authority

## Security notes
- In Diagnostics the PIN initially gates app access. **Protect journal with PIN** optionally migrates the AES-256-GCM journal to a random key protected by both the PIN and Android Keystore. After migration a cold start requires the PIN, even with auto-lock off.
- The PIN verifier is a salted PBKDF2 result additionally keyed with a non-exportable Android Keystore HMAC key. This is not a substitute for vault encryption.
- Duress Mode and Guest PIN are implemented (`DuressAndGuestPinStore`, `DuressDestructionCoordinator`, `EmergencyContactNotifier`), disabled by default, and require explicit acknowledgement of irreversible key revocation; setup and verification never erase data. Physical Android 6.0 validation and signed production release remain open.
- Duress Mode must not promise a full-device wipe or reliable NAND overwrite. Its supported target is cryptographic erasure of Sentinel-controlled data followed by best-effort file cleanup.
- Guest access, if implemented, is a restricted projection of explicitly allowed data; it must not require a second full data store. Storage constraints apply across all features, not only the vault.
- At least one completed CI run has passed. Debug APKs are temporary CI artifacts, not signed production releases.

## Cross-platform compatibility
- Keep vault and event schemas versioned and platform-neutral.
- Implement platform-specific secure-key-store adapters; do not assume identical capabilities.
- Run shared cryptographic test vectors on every supported platform.
- Publish build variants from a shared codebase rather than maintaining duplicate apps.

## Acoustic measurement notes
- Microphone response and sample rate vary by handset.
- Ultrasonic analysis is possible only if the actual input hardware and audio path preserve those frequencies.
- Detected sound energy is not evidence of covert surveillance.
- A loudspeaker-as-microphone hardware modification cannot be reliably identified by a normal Android app.
