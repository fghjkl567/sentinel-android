# Sentinel architecture

## Overview

Sentinel is a native Kotlin and Jetpack Compose Android app. The UI coordinates independent diagnostic components using public Android APIs. Results are processed locally except for an OpenCellID request explicitly initiated by the user.

## Components

| Component | Responsibility | Boundary |
|---|---|---|
| `MainActivity` | Thin Compose host: screen routing (`LockScreens`, `PinActionForm`, `*Screen`), permissions, lifecycle and `FLAG_SECURE` | No expensive data processing or inline screen layouts |
| `AcousticViewModel` | Manages acoustic capture state, threshold and spectrum history (`AcousticUiState`) for `AcousticScreen` | Single `CaptureOwner`; stops capture on backgrounding and clears readings on lock |
| `AudioDiagnostics` | Starts/stops `AudioRecord`, receives PCM | Raw audio is not persisted by default |
| `AudioMaskingEngine` | Locally plays generated noise (`NoiseGenerator`: white, pink, speech-shaped) over `AudioTrack` with audio-focus and `ACTION_AUDIO_BECOMING_NOISY` handling | Separate playback path; never captures microphone audio, never emits ultrasound (ADR-04), and does not guarantee protection from every recording method |
| `NoiseGenerator` | Pure-Kotlin zero-allocation PCM-16 noise generator (`WHITE`, `PINK`, `SPEECH_SHAPED`) | Zero allocations inside the audio loop; enforces an 85% safe gain ceiling |
| `WirelessPrivacyController` | [planned] Reads radio-interface state and opens system panels | A regular app cannot freely change protected system settings |
| `LocationFusionAnalyzer` | [planned] Correlates available GNSS, Wi-Fi and cellular observations | Estimates sources and uncertainty; does not guarantee surveillance detection |
| `MapPresentation` | [planned] Renders the map and observation layers through the selected provider | Does not collect location itself; providers have different APIs, licenses and key requirements |
| `SpectrumAnalyzer` | FFT and frequency bands | Does not calibrate the microphone or prove ultrasonic sensitivity |
| `NoiseFloorCalibrator` | Adjustable room noise-floor calibration (3–30 s median baseline and `+dB` delta) | Operates in memory on dBFS; not an SPL calibration |
| `UltrasonicBeaconDetector` | Isolated `>= 17.5 kHz` narrowband peak analyzer and rule engine (`ASK` / `NOTIFY_LOG` / `IGNORE`) | Requires `>= 44.1 kHz`; narrow peaks may come from electronics rather than beacons |
| `SpectrumPeakHold` | In-memory FFT band peak-hold tracker (*Peak Hold*) | Resets on lock or explicit clear |
| `PitchDownPreviewGenerator` | Synthesizes a quiet audible pitch-down preview of a `>= 17.5 kHz` peak on demand | Triggered only by explicit tap; amplitude capped at 22% |
| `RoomCheckEvaluator` | Four-step "Room Check" wizard aggregator (noise floor, HF band, device hygiene, radio perimeter) | Reflects device-observable signals, not proof of absence of concealed hardware |
| `CellularDiagnostics` | Reads cell fields exposed by Android | Availability depends on API, OEM, modem and carrier |
| `CellularRiskAnalyzer` | Explainable anomaly heuristics (including regional context via `RegionRadioCatalog` and `RadioChannelDecoder`) | Not a forensic conclusion |
| `RadioChannelDecoder` | Offline 3GPP channel decoder (`ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN` to band and MHz) | Does not scan RF directly; relies on Android-exposed fields |
| `RegionRadioCatalog` | Two-tier offline MCC registry (~240 ITU-T E.212 entries), ITU Regions 1–3, 50/60 Hz mains and 2G/3G sunset overrides | Dated reference table; never forensic proof of spoofing |
| `DiagnosticReportFormatter` | Formats a redacted Markdown report for Android SAF export (`ACTION_CREATE_DOCUMENT`) | Excludes raw audio, PINs, API keys, Cell ID/TAC/LAC, coordinates and journal entry text |
| `CellularViewModel` | Manages local cell snapshots, risk findings and OpenCellID lookup state (`CellularUiState`) for `CellularScreen` | On lock, cancels in-flight work, clears key, cache and observations, and discards late results |
| `OpenCellIdLookup` | Explicit external database lookup | No request without user action; API key is not persisted |
| `HybridCellRepository` | Offline-first hybrid cell verification (`CellTowerDatabase` Room → BeaconDB API → Unwired Labs API), automatic Room caching and 2G downgrade detection (`Downgrade2GAlert`) | International providers only; redirects disabled and no silent network requests |
| `SafeTelephonyCellProvider` | Safe wrapper over `TelephonyManager` for reading serving and neighbor `CellTower` entries | Requires `ACCESS_FINE_LOCATION`; handles `SecurityException` and OEM quirks |
| `PrivacyViewModel` | Owns Sentinel permission inspection and local event journal UI state (`PrivacyUiState`) for `PrivacyScreen` | Serializes journal updates; on lock, cancels in-flight I/O, clears loaded events from memory and discards late results |
| `DeviceHygieneEvaluator` | Evaluates local device hygiene (screen lock, ADB, security patch, active recording sessions, external audio inputs / `Mic-Lock`) | Pure Kotlin without Android SDK; cannot reveal third-party recording app names without root |
| `DeviceHygieneInspector` | Reads public system flags and `AudioManager` input/recording state with zero extra permissions | Field availability depends on API level (active recordings API 24+) and OEM behavior |
| `DeviceHygieneViewModel` | Refreshes device hygiene off the main thread (`DeviceHygieneUiState`) for `DeviceHygieneScreen` | On lock or module disable, cancels refresh and clears in-memory snapshot |
| `RadioPerimeterEvaluator` | Evaluates the "Private meeting" / passive radio-perimeter checklist (airplane mode, Wi-Fi, Bluetooth, NFC, location) | Pure Kotlin without Android SDK; reflects OS flags rather than physical RF silence |
| `RadioPerimeterInspector` | Passively reads radio-interface flags via public Android APIs with zero extra permissions | Never toggles protected system settings silently |
| `RadioPerimeterViewModel` | Refreshes radio-perimeter state off the main thread (`RadioPerimeterUiState`) for `RadioPerimeterScreen` | On lock or module disable, cancels refresh and clears in-memory snapshot |
| `BleTrackerEvaluator` | Passive BLE tracker advertising classifier (Apple Find My, Samsung SmartTag, Tile, Google FMDN, Chipolo) | No background scanning by default; nearby trackers may belong to passersby |
| `WifiSecurityEvaluator` | Passive Wi-Fi cipher classifier (Open, WEP, WPA1, WPA2, WPA3, OWE) and duplicate-SSID mismatch detector | Does not prove an evil-twin attack on its own |
| `WirelessAuditInspector` | Passively reads Android's Wi-Fi scan cache on explicit user refresh | Never runs hidden background BLE/Wi-Fi scans |
| `PrivacyInspector` | Inspects Sentinel's own declared permissions | Does not inventory all installed apps |
| `AppLockStore` | PIN verifier, retry delays and lock preferences | PIN is not cryptographically bound to vault access |
| `ProfileViewModel` | Refreshes the snapshot off the main thread and exposes `ProfileUiState` to the host of `ProfileScreen` | Keeps the latest result in memory and honors permission changes during inspection |
| `DeviceCapabilityProfile` | Local OS, hardware, permission, audio-stream and Keystore snapshot | No microphone calibration or network transfer |
| `EventLogger` | Bounded local event journal and verified legacy-log migration | Must not receive audio, PINs, API keys, cell identifiers or precise location |
| `EncryptedVaultStore` | AES-256-GCM with Android Keystore key and atomic writes | Encrypts journal at rest; no guarantee of physical flash erasure |

## Data flow

### Audio
1. The user starts a measurement and grants microphone permission.
2. `AudioDiagnostics` receives PCM from the available Android audio input.
3. Signal level and spectrum are calculated in memory.
4. Raw audio is not written to disk by default.

The accepted sample rate does not prove the microphone's physical frequency response or ultrasonic sensitivity.

### Acoustic masking (planned)

1. The user explicitly starts generated noise, a selected track or a mix.
2. `AudioMaskingEngine` plays locally generated audio and/or a user-selected file.
3. The user controls level, profile, tracks and stop action; the active output route is visible.
4. Optional background playback uses a foreground service with a persistent notification.

Audio masking cannot guarantee protection against an external microphone, directional microphone or a device recording locally. Output levels must account for hearing safety. Masking does not use `AudioRecord` and does not persist microphone audio.

### Wireless interfaces and privacy modes (planned)

Sentinel displays the available state of airplane mode, Wi-Fi, Bluetooth, mobile network and system location. For protected settings, it opens Android system panels and explains the next user action. A Sentinel profile is a workflow/checklist, not a promise of privileged Android control.

A regular app must not attempt to change protected airplane-mode settings or force a mobile network type through hidden APIs. Direct control depends on Android version, app role, OEM, SIM and carrier privileges.


### Acoustic observation

The live display shows the level, FFT bands and up to 48 recent spectra. Adjustable thresholds and peak markers are outside this branch. See [the roadmap](ROADMAP.en.md).

Observation does not identify the signal source: peaks may come from electronics, interference or microphone artifacts. Sentinel does not save raw audio by default; local history may contain metadata and spectrograms without PCM. Observation is separate from masking playback.

### Presentation and themes

Map and acoustic views support a concise overview and an optional detailed technical panel. The user can select System / Light / Dark appearance; the choice is stored locally. Theme changes must not make status meanings depend on color alone.

### Maps and observation layers (planned)

The user selects a map provider: Google Maps, Yandex Maps or OpenStreetMap. Sentinel's internal overlay remains provider-neutral and displays only user-authorized data: current position when requested, observed cellular cells, user annotations and uncertainty areas. The source and age of each observation must remain visible.

Commercial map keys must not be committed to the repository or treated as secret inside an APK; use provider-recommended key restrictions and delivery methods. OpenStreetMap requires attribution and compliance with the selected tile/data provider's policy. The public OSM tile server must not be treated as an unlimited offline service or bulk-downloaded. Offline maps may be added only through permitted downloads/providers.

Map rendering is separate from location acquisition. Background location tracking is off by default.

### Triangulation and location sources (planned)

The analyzer may correlate timestamps and available estimates from GNSS, Wi-Fi and cellular cells. It must show data provenance, observation age, accuracy/radius (when available) and confidence. It must not present an estimated position as exact or treat a missing source as proof of an attack. External geolocation lookup requires separate explicit consent.

### Cellular
1. The user requests a cell snapshot.
2. `CellularDiagnostics` reads fields exposed by Android for the device's own serving and neighbour cells.
3. `CellularRiskAnalyzer` compares the current snapshot with the previous observation and emits conservative indicators.
4. OpenCellID is contacted only after a separate explicit user action. Required cell identifiers and the API key are sent for that lookup.

Missing fields are not evidence of an attack. Heuristic findings are not proof of an IMSI-catcher.

### Cellular air-interface ciphering

Sentinel should explain radio-interface protection without conflating it with application-layer or end-to-end encryption. For GSM, the reference material covers A5/0 (no GSM air-interface ciphering), legacy A5/1 and A5/2, A5/3 (based on KASUMI), and A5/4 (a 128-bit-key variant). The UI must identify the network generation, algorithm scope and known limitations; a reference list does not imply that a particular network is using any listed algorithm.

Show the actually negotiated cipher only when an explicit value is supplied by a trusted modem/diagnostic source, together with source and observation time. Ordinary public Android APIs generally do not expose the negotiated A5 algorithm. The correct state is therefore “unknown / not exposed by device”, not an inference from signal strength, Cell ID or 2G registration. Lack of radio-interface ciphering does not automatically make HTTPS or other end-to-end protected content readable to an operator or observer.

UMTS, LTE and 5G use different security mechanisms and must not be labelled as A5. Sentinel does not intercept radio traffic, collect other subscribers' identifiers, force network downgrades or perform active network attacks. Risk indicators remain explainable heuristics, not proof of an IMSI catcher.

### Emergency protection and restricted access (planned)

The access model distinguishes ordinary lock, primary PIN, guest PIN and Duress PIN. If implemented, the guest PIN opens a restricted projection of explicitly allowlisted data; it must not create a full duplicate vault. Emergency Lock only ends the session and clears sensitive UI state without destroying keys.

Duress PIN is a separate irreversible flow. After confirmed activation, the app must first revoke/destroy the key protecting the vault DEK, verify that decryption is no longer possible, and only then perform best-effort ciphertext and temporary-file cleanup. PIN-bound protection uses a random DEK wrapped by a PIN-derived key (KDF) and additionally protected by an Android Keystore-held secret; a short PIN is never used directly as an AES key. Migration from the current format must be crash-safe: the old key must remain available until the new format is written and verified. Migration is a transaction with explicit recovery state: (1) generate a random 256-bit DEK; (2) encrypt the new vault to a temporary AES-256-GCM file and read it back for verification; (3) wrap the DEK with a key derived using versioned PBKDF2-HMAC-SHA-256 parameters and a fresh salt, then apply HMAC using a separate non-exportable Android Keystore key; (4) verify DEK unwrapping and read the new vault; (5) atomically switch the manifest to the new format; (6) only after a second verification of the active format delete the old Keystore key and ciphertext. Before the atomic switch, the old format remains authoritative and incomplete temporary files may be discarded during recovery. After the switch, authentication failure must not silently fall back to the old format; report corruption and preserve old artifacts for controlled recovery.

Emergency-contact notification is opt-in only. Recipients and message are configured in advance; delivery state and offline failure must be handled explicitly. Delivery, stealth or operation after device shutdown cannot be guaranteed. Sentinel does not promise to wipe Android, other apps' data or physically overwrite NAND flash.

### Storage constraints

Current journal and spectrum limits are listed below. The other limits are design requirements for future features.
- journals, caches and observation history have hard bounds and cleanup policies;
- the waterfall keeps up to 48 spectra in memory. There is no snapshot export in this branch.
- maps and offline assets use quotas and eviction rules;
- imported media should use Storage Access Framework references where possible instead of copying files into Sentinel;
- guest access must not duplicate the complete dataset;
- exports and copies outside Sentinel's app container are included in the threat model.

### Event journal and vault

`EventLogger` stores bounded event history in `EncryptedVaultStore`. The vault uses AES-256-GCM and a non-exportable Android Keystore key. Legacy plaintext data is deleted only after the encrypted copy has been written and read back successfully. The journal stores event summaries, not raw audio or full cell observations.

The PIN gate and vault key are currently separate. Unlocking the UI does not derive or unlock the vault key. Isolated PIN-bound key wrapping, session storage and migration are implemented but not connected to EventLogger. Guest PIN and Duress Mode are not implemented. See [migration status and limits](APP_LOCK_SECURITY.en.md).

## Modularity and evolution boundaries (forward-looking)

The first pure-Kotlin/JVM Gradle module **`:core:model`** is now extracted (DSP, cellular heuristics, OpenCellID limits, `DiagnosticsDisplay` and the `EventSink` contract, with fast JVM tests free of Android SDK and Robolectric). The remaining Android layers and vault code stay in `:app` until heavy optional SDKs arrive, keeping JaCoCo/Lint straightforward.

Boundaries for the remaining layers are enforced **logically now** so further Gradle splits remain mechanical:

- **Logical boundaries already established:**
  - each main diagnostics section is an independent `*ViewModel` / `*UiState` / `*Screen` triad (`Profile`, `Acoustic`, `Cellular`, `Privacy`);
  - lock, setup and blocked-storage screens are isolated in `LockScreens` and `PinActionForm`;
  - feature ViewModels never reference one another — cross-feature events (`onEvent`, `onLocked()`) flow exclusively through the host (`MainActivity`) and `LockSession`;
  - pure algorithms and data formats (`SpectrumAnalyzer`, `NormalizedSpectrum`, `AudioLevelSummary`, `AudioSourcePolicy`, `CellularRiskAnalyzer`, `CellularCipherAssessment`, `CellSnapshot`, `DiagnosticsDisplay`, `OpenCellIdLimits`, `DuressPinPolicy`, `Pbkdf2HmacSha256`) stay free of Compose and UI-lifecycle dependencies.

- **Target future Gradle module map:**
  - `:core:model` (pure Kotlin/JVM, no Android SDK) — domain models, risk heuristics, DSP math, event schemas and display formatters; fast pure-JVM tests without Robolectric and platform-neutral reuse;
  - `:core:vault` (Android library with strict JaCoCo >= 80% gate) — `AppLockStore`, `EventLogger`, `EncryptedVaultStore`, `PinEncryptedVaultStore`, `VaultKeyManager`, `VaultMigrationCoordinator`, `VaultDestructionMarker`, `KeyStoreBridge`, `CredentialCommit`, `Pbkdf2HmacSha256`, `DuressPinPolicy`; exposes only a narrow event-sink interface so features cannot reach keys or vault files;
  - `:core:ui` (Compose Material 3) — `SentinelTheme`, `SentinelHeading`, shared accessible primitives (`RowSwitch`, `PinInput`, `StatusCard`) and typography/TalkBack conventions;
  - `:feature:*` (`profile`, `acoustic`, future separate playback contour `masking`, `cellular`, `privacy`, future `wireless` and `maps`) — independent screens and ViewModels depending only on `:core:*`, never on sibling features;
  - `:data:opencellid` (and future pluggable map provider adapters for OSM / Google / Yandex) — isolated network/provider adapters behind interfaces, enabling strictly offline or proprietary-free build variants;
  - `:app` — thin assembly shell (`AndroidManifest.xml`, `MainActivity` with `FLAG_SECURE`, `LockSession`, navigation wiring and dependency composition).

- **Working rules before splitting Gradle:**
  - keep dependencies one-way (`Screen -> UiState`, `ViewModel -> Domain/Adapter`, `MainActivity -> ViewModels + Screens`), with no back-references to `Activity` or Compose;
  - separate Android platform adapters from pure domain analyzers so new logic stays testable without `Context`;
  - place every future external SDK (maps, media engines, network clients) behind an adapter interface from day one;
  - trigger the physical Gradle split when heavy optional dependencies arrive (map SDKs, audio masking foreground service, flavor-specific stripping of proprietary SDKs) or when `:app` incremental build/test time becomes a bottleneck. See [ADR-09](ARCHITECTURE_DECISIONS.en.md).

## Platform baseline

- Minimum Android: API 23 (Android 6.0).
- Compile/target SDK: 35.
- JDK 17, Kotlin and Jetpack Compose.
- Android 4.4 (API 19) requires a separate legacy client and is not supported by the current app.

## Rules

- Keep collection local unless the user explicitly initiates a network operation.
- Do not add permissions without a documented feature requirement.
- Keep secrets out of logs, analytics and persistent preferences.
- Use bounded storage and versioned encrypted formats.
- Describe platform limitations in the UI and documentation.
- Treat anomaly scores as contextual indicators, never as forensic certainty.
