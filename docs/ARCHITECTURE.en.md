# Sentinel Architecture

[Русский](ARCHITECTURE.md) · [Code map](../ARCHITECTURE_MAP.md) · [ADR register](ARCHITECTURE_DECISIONS.en.md) · [Documentation hub](README.en.md)

## Overview

Sentinel is a native Kotlin (`2.4.21`) and Jetpack Compose Material 3 Android application split into two Gradle modules: a pure-Kotlin domain/DSP engine (`:core:model`, zero `android.*` dependencies) and the Android shell (`:app`, `minSdk 23`, `targetSdk 35`). The UI coordinates **12 independent toggleable modules** (`11` in the `offline` build with `INTERNET` stripped). Every diagnostic calculation runs locally on-device; external tower lookups (BeaconDB, Unwired Labs, OpenCellID) and online map tiles run only on explicit user choice.

## Component Diagram

```mermaid
flowchart TB
    UI["Jetpack Compose · MainActivity (5 tabs, 12 modules)"]
    UI --> Audio["AcousticViewModel · AudioDiagnostics"]
    UI --> Trig["SentinelMonitorService · TriggerActionExecutor"]
    UI --> Mask["AudioMaskingViewModel · AudioMaskingEngine"]
    UI --> Cell["CellularViewModel · HybridCellRepository"]
    UI --> Map["MapLayerViewModel · MapLayerScreen"]
    UI --> Priv["PrivacyViewModel · EventLogger"]
    UI --> Lock["AppLockStore · LockSession · DuressDestructionCoordinator"]
    Audio -->|PCM in RAM| FFT["SpectrumAnalyzer · UltrasonicBeaconDetector"]
    Trig -->|in-memory rules| TrEng["AcousticTriggerEngine · DeviceAudioSelfFilter"]
    Cell -->|Room / heuristics| Risk["CellularRiskAnalyzer · RegionRadioCatalog"]
    Cell -. opt-in .-> Net["BeaconDbApi · UnwiredLabsApi · OpenCellIdLookup"]
    Priv -->|AES-256-GCM| Vault["EncryptedVaultStore · PinEncryptedVaultStore"]
```

## Core Components

| Component | Responsibility | Boundary |
|---|---|---|
| `MainActivity` | Thin Compose host: 5 tabs, `LazyModelHandle` for 12 modules, `LockScreens`, `PinActionForm`, permissions, lifecycle and `FLAG_SECURE` | No heavy data processing or blocking I/O on the main thread |
| `SentinelModule` | Registry of 12 toggleable modules (`11` in `offline`), quick navigation and region policy (`AUTO`/`ISO2`/`OFF`) | Disabling a module immediately stops its resources and clears memory |
| `AcousticViewModel` | Manages live acoustic capture, thresholds, calibration and rolling spectrum history (`AcousticUiState`) for `AcousticScreen` | Single `CaptureOwner`; tab-gated UI throttling; clears state on lock |
| `AudioDiagnostics` | Starts/stops `AudioRecord` and reads PCM into reusable buffers | Never writes raw audio to disk; bounded by handset microphone hardware |
| `SentinelMonitorService` | Opt-in `ForegroundService` (`microphone`) for background ultrasonic monitoring, cached `beacon_rules` matching and mic-hijack detection (`isClientSilenced`, API 29+) | Zero disk I/O in the audio loop; defaults to quiet `NOTIFY_ONLY` alerts and never steals foreground focus |
| `AcousticTriggerEngine` | Ultrasonic (`17.5–21.5 kHz`), acoustic-peak and bark triggers with modal PSU-hum rejection and post-reaction cooldown restart | Pure Kotlin (`:core:model`); a spectral peak is never forensic proof of surveillance |
| `TriggerBandCalibrator` | 10-second 3-band room calibration (`1–4`, `4–10`, `17.5–21.5 kHz`) and automatic threshold tuning | Operates on relative dBFS in RAM; not a calibrated SPL meter |
| `DeviceAudioSelfFilter` | Suppresses false triggers caused by Android's own notifications and media playback together with `AndroidDevicePlaybackMonitor` | Uses public Android playback APIs without root |
| `TriggerSelfTestEvaluator` | 1-second Self-Test validating synthetic FSK beacon detection, PSU hum filtering and OS permissions | Records and transmits zero user data |
| `AutoAdaptiveProfile` | Auto-protection profile and context adaptation (including Zero-Trust Wi-Fi by default with SHA-256 trusted-zone hashes) | Never weakens protection on unknown Wi-Fi; stores no plaintext SSIDs in logs |
| `AudioMaskingEngine` | Local playback of generated noise (`NoiseGenerator`) and/or SAF tracks over `AudioTrack` with audio focus and `ACTION_AUDIO_BECOMING_NOISY` | Separate playback path; never captures mic audio or emits ultrasound (ADR-04) |
| `AudioMaskingService` | `ForegroundService` (`mediaPlayback`) for background masking playback with persistent notification and Stop action | Stops immediately on lock or explicit user stop |
| `NoiseGenerator` | Pure-Kotlin zero-allocation PCM-16 noise generator (`WHITE`, `PINK`, `SPEECH_SHAPED`) | Zero allocations inside the audio loop; enforces an 85% amplitude ceiling |
| `SpectrumAnalyzer` | FFT (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`) and bands strictly bounded by the Nyquist limit | Does not calibrate physical mic response or guarantee ultrasonic pickup |
| `NoiseFloorCalibrator` | Adjustable room noise-floor calibration (3–30 s median baseline and `+dB` delta) | Operates in RAM on dBFS; not an SPL calibration |
| `UltrasonicBeaconDetector` | Isolated `>= 17.5 kHz` narrowband analyzer, modal PSU-hum filter and rule engine (`ASK` / `NOTIFY_LOG` / `IGNORE`) | Requires `>= 44.1 kHz`; narrowband peaks may come from nearby electronics |
| `SpectrumPeakHold` | In-memory FFT band peak-hold tracker (*Peak Hold*) | Resets on lock or manual clear |
| `PitchDownPreviewGenerator` | Synthesizes a quiet audible pitch-down preview of a `>= 17.5 kHz` peak on demand | Triggered only by explicit tap; amplitude capped at 22% |
| `RoomCheckEvaluator` | Four-step "Room Check" wizard aggregator (noise floor, HF band, device hygiene, radio perimeter) | Reflects device-observable signals, not proof of absence of concealed hardware |
| `CellularViewModel` | Manages local Dual-SIM snapshots, anomaly heuristics, Cell Blacklist policy and opt-in lookups (`CellularUiState`) for `CellularScreen` | On lock, cancels work, clears keys/cache/snapshots and discards late results |
| `CellularDiagnostics` | Reads Android-exposed cell metadata without `READ_PHONE_STATE` | Field availability depends on API, OEM, modem and carrier |
| `CellularRiskAnalyzer` | Explainable anomaly heuristics (2G/3G downgrades, regional sunsets, intra-RAT signal jumps, blacklisted towers) | Contextual indicator, never a forensic conclusion |
| `RadioChannelDecoder` | Offline 3GPP channel decoder (`ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN` to band and MHz) | Relies on Android-exposed fields; does not scan RF directly |
| `RegionRadioCatalog` | Two-tier offline MCC registry (~240 ITU-T E.212 codes), ITU Regions 1–3, 50/60 Hz mains and 2G/3G sunset overrides | Dated reference table; never standalone proof of spoofing |
| `HybridCellRepository` | Offline-first tower verification (`CellTowerDatabase` Room → `BeaconDbApi` → `UnwiredLabsApi`), automatic Room caching and 2G downgrade detection | International providers only; HTTP redirects disabled; zero silent network requests |
| `SafeTelephonyCellProvider` | Safe wrapper over `TelephonyManager` for Dual-SIM serving and neighbor `CellTower` entries | Handles `SecurityException` and OEM quirks without `READ_PHONE_STATE` |
| `OpenCellIdLookup` | Explicit opt-in OpenCellID lookup (`HttpsURLConnection`, redirects disabled, TTL LRU cache) | Never sends requests without user action; disabled in `offline` builds |
| `MapLayerViewModel` | Coordinates provider-neutral map overlays (OSM, Google, Yandex, offline Canvas), Safe/Blacklist filters and GeoJSON SAF for `MapLayerScreen` | No background location tracking; no commercial API keys embedded in APK |
| `LocationContextEvaluator` | Correlates available cellular, Wi-Fi and GNSS observations with observation age and confidence | Estimates context and uncertainty, not proof of spoofing |
| `NetworkDiagnosticsViewModel` | Manages opt-in local DNS-VPN inspection (`LocalDnsVpnService`), passive `LinkProperties` audit and SAF PCAP/JSON export | Strictly opt-in; does not intercept or decrypt application traffic |
| `DeviceHygieneEvaluator` | Evaluates local device hygiene (screen lock, ADB, security patch, active recording sessions, external audio inputs / `Mic-Lock`) | Pure Kotlin; cannot reveal third-party recording app names without root |
| `DeviceHygieneInspector` | Reads public system flags and `AudioManager` input/recording state with zero extra permissions | Field availability depends on API level and OEM behavior |
| `DeviceHygieneViewModel` | Refreshes device hygiene off the main thread (`DeviceHygieneUiState`) for `DeviceHygieneScreen` | Clears in-memory snapshot on lock or module disable |
| `RadioPerimeterEvaluator` | Evaluates the "Private meeting" / passive radio-perimeter checklist (airplane mode, Wi-Fi, Bluetooth, NFC, location) | Reflects OS flags; regular apps cannot silently toggle protected settings |
| `RadioPerimeterInspector` | Passively reads radio-interface flags via public APIs with zero extra permissions | Opens Android system panels when direct control is restricted |
| `RadioPerimeterViewModel` | Refreshes radio-perimeter state off the main thread (`RadioPerimeterUiState`) for `RadioPerimeterScreen` | Clears in-memory snapshot on lock or module disable |
| `BleTrackerEvaluator` | Passive BLE tracker advertising classifier (Apple Find My, Samsung SmartTag, Tile, Google FMDN, Chipolo) | No hidden background scanning; nearby tags may belong to passersby |
| `WifiSecurityEvaluator` | Passive Wi-Fi cipher classifier (Open, WEP, WPA1, WPA2, WPA3, OWE) and duplicate-SSID context | Does not prove an evil-twin attack on its own |
| `WirelessAuditInspector` | Passively reads Android's Wi-Fi scan cache on explicit user refresh | Never runs hidden background scans |
| `AppPermissionAuditor` | Audits risky permission combinations across installed apps without `QUERY_ALL_PACKAGES` (with `AppPermissionAuditInspector`) | Honors Android 11+ package-visibility rules |
| `PrivacyViewModel` | Owns Sentinel permission inspection, journal filters and encrypted journal state (`PrivacyUiState`) for `PrivacyScreen` and `JournalScreen` | Serializes journal I/O; cancels work and clears loaded events on lock |
| `PrivacyInspector` | Inspects Sentinel's own declared permissions | Distinct from installed-app auditing |
| `ProfileViewModel` | Refreshes `DeviceCapabilityProfile` off the main thread for `ProfileScreen` | Keeps the last good snapshot in memory and reacts to permission changes |
| `DeviceCapabilityProfile` | Local OS, hardware, AudioRecord probe, permission and Keystore snapshot | Zero network calls and zero extra permissions |
| `DiagnosticReportFormatter` | Formats a redacted Markdown report for Android SAF export (`ACTION_CREATE_DOCUMENT`) | Excludes raw audio, PINs, API keys, Cell ID/TAC/LAC, coordinates and raw journal text |
| `AppLockStore` | PIN verifier (`Pbkdf2HmacSha256` 310k + Keystore HMAC), escalating retry delays, auto-lock and manual lock | Never stores plaintext PIN; fail-closed on storage errors |
| `EventLogger` | Bounded local journal (`EncryptedVaultStore` / `PinEncryptedVaultStore`), verified migration, retention pruning and manual clear | Never receives raw audio, PINs, API keys or precise coordinates |
| `EncryptedVaultStore` | AES-256-GCM with an Android Keystore key and atomic writes (`AtomicFile`) | Protects journal at rest; does not promise physical NAND overwrite |
| `PinEncryptedVaultStore` | PIN-session AES-256-GCM vault with a random DEK wrapped by PIN + Keystore HMAC and `VaultDestructionMarker` checks | Holds unwrapped DEK only in a short-lived in-memory session |
| `VaultMigrationCoordinator` | Crash-safe journal migration transaction (`v2`/`v3` manifests, intent marker, read-back verification before deleting old key) | On interruption or `ENOSPC`, preserves one intact decryptable copy |
| `DuressDestructionCoordinator` | Irreversible Duress PIN workflow: revokes/destroys wrapped key first, confirms decryption fails, then runs best-effort file cleanup | Scoped strictly to Sentinel data; setup and verification never erase data |
| `DuressAndGuestPinStore` | Stores Guest PIN policy (restricted `GuestAccessScope` projection, no duplicate vault) and Duress PIN policy | Disabled by default; requires explicit user confirmation |
| `ProfileBackupCrypto` | Password-encrypted configuration (`.sprofile`) and key (`.skeys`) backup/restore (`PBKDF2` 310k + `AES-256-GCM`) | Password is never stored on disk; fail-safe recovery if Keystore fails |

## Data Flows

### 1. Acoustics, Background Triggers and Masking
- **Live observation (`AcousticViewModel`):** `AudioRecord` reads PCM into reusable in-memory buffers (`SpectrumAnalyzer`, `UltrasonicBeaconDetector`, `NoiseFloorCalibrator`); raw audio is never written to disk.
- **Background monitoring (`SentinelMonitorService`):** Strictly opt-in `ForegroundService` (`microphone`) applying cached `beacon_rules`, modal PSU-hum filtering, Android playback suppression (`DeviceAudioSelfFilter`) and zero-permission mic-hijack detection (`isClientSilenced`, API 29+). Defaults to quiet `NOTIFY_ONLY` alerts and restarts cooldown after reaction playback finishes.
- **Masking (`AudioMaskingEngine` / `AudioMaskingService`):** Separate playback path (`AudioTrack`, locally generated white/pink/speech-shaped noise plus SAF URI links without copying media files). Mutually exclusive with microphone capture (ADR-02) and never emits ultrasound (ADR-04).

### 2. Cellular, Map and Opt-In Network
- **Local diagnostics:** `SafeTelephonyCellProvider` reads serving and neighbor cells (including Dual-SIM while Wi-Fi is active) without `READ_PHONE_STATE`; `RadioChannelDecoder`, `RegionRadioCatalog`, `CellBaselineTracker` and `CellularRiskAnalyzer` run fully locally.
- **Zero-Trust Wi-Fi:** Connecting to Wi-Fi never weakens protection by default; user-trusted zones are stored as SHA-256 hashes.
- **Opt-in external verification and map:** `HybridCellRepository` (Room → BeaconDB → Unwired Labs, redirects disabled), `OpenCellIdLookup` and provider-neutral `MapLayerScreen` (OSM / Google / Yandex / offline Canvas + GeoJSON SAF). In `offline` builds, `INTERNET` is stripped at build time.
- **Air-interface ciphering:** Negotiated GSM A5 algorithms are shown only when explicitly exposed by the modem/system with provenance and timestamp; otherwise displayed honestly as unknown.

### 3. Vault, PIN, Guest Mode and Duress Mode
- **Default protection:** `EventLogger` and `EncryptedApiKeyStore` seal data with `AES-256-GCM` backed by `AndroidKeyStore` in `noBackupFilesDir`.
- **PIN-bound vault:** `VaultMigrationCoordinator` migrates the journal to a random 256-bit DEK wrapped by `PBKDF2-HMAC-SHA-256` (310,000 iterations) plus a non-exportable Keystore HMAC key, using authenticated `v3` manifests (with `v2` read compatibility).
- **Emergency Lock, Guest PIN and Duress PIN:**
  - *Emergency Lock* immediately ends the session and clears in-memory snapshots, keys, search queries and loaded journal entries without erasing storage.
  - *Guest PIN* opens a restricted view (`GuestAccessScope`) without duplicating the vault.
  - *Duress PIN* (`DuressDestructionCoordinator`) revokes the wrapping key first, verifies decryption fails, writes `VaultDestructionMarker`, and runs best-effort file cleanup. Optional `EmergencyContactNotifier` is opt-in without claiming covert or guaranteed delivery.

### 4. Storage Discipline and Quotas
- Caches, waterfall history (`24..192` frames), journal retention (`JournalRetentionWindow`, 1,000 entries / 2 MiB cap), familiar-cell baseline and Room CSV import limits are configurable via `StorageLimitsStore` / `StorageBudgetCatalog` with manual clear actions.
- Imported masking tracks stay as SAF URI references without copying files into Sentinel.
- Cloud backups and device transfers are blocked (`allowBackup="false"`, `data_extraction_rules.xml`); sensitive clipboard copies set `EXTRA_IS_SENSITIVE` on Android 13+.

## Modularity and Evolution Boundaries

The pure-Kotlin **`:core:model`** module (62 `.kt` files, 172 unit tests free of Android SDK) isolates DSP, heuristics, parsers and domain contracts. Inside `:app`, dependencies stay strictly one-way (`Screen -> UiState`, `ViewModel -> Domain/Adapter`, `MainActivity -> LazyModelHandle + LockSession`) with zero cross-feature imports. Future Gradle split targets (`:core:vault`, `:core:ui`, `:feature:*`, `:data:*`) are documented in [ADR-09](ARCHITECTURE_DECISIONS.en.md).

## Architectural Rules

- Minimum permissions (prefer zero-permission APIs) and just-in-time permission requests.
- Zero hidden background capture; foreground services run only on explicit opt-in with a persistent notification and Stop action.
- Zero transmission of audio, identifiers or coordinates without explicit consent; full support for `offline` builds without `INTERNET`.
- Zero secrets, commercial map keys or PII in source code, resources, logs or CI.
- Expose provenance, age, uncertainty and hardware boundaries on every indicator.
