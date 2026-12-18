# Sentinel architecture

## Overview

Sentinel is a native Kotlin and Jetpack Compose Android app. The UI coordinates independent diagnostic components using public Android APIs. Results are processed locally except for an OpenCellID request explicitly initiated by the user.

## Components

Status boundary (dev ef59ab6): existing Kotlin diagnostics/PIN/journal are current; diagram/rows for AudioMaskingEngine, WirelessPrivacyController and MapPresentation describe proposed architecture. See [threat model](THREAT_MODEL.en.md) and [implementation evidence](RELEASE_ACCEPTANCE.en.md). No FGS, VPN, map provider or Duress implementation is asserted here.

| Component | Responsibility | Boundary |
|---|---|---|
| `MainActivity` | Compose UI, permissions and lifecycle orchestration | No expensive data processing |
| `AudioDiagnostics` | Starts/stops `AudioRecord`, receives PCM | Raw audio is not persisted by default |
| `AudioMaskingEngine` | [planned] Locally plays generated noise and user-selected tracks | Separate playback path; does not capture microphone audio or guarantee protection from every recording method |
| `WirelessPrivacyController` | [planned] Reads radio-interface state and opens system panels | A regular app cannot freely change protected system settings |
| `LocationFusionAnalyzer` | [planned] Correlates available GNSS, Wi-Fi and cellular observations | Estimates sources and uncertainty; does not guarantee surveillance detection |
| `MapPresentation` | [planned] Renders the map and observation layers through the selected provider | Does not collect location itself; providers have different APIs, licenses and key requirements |
| `SpectrumAnalyzer` | FFT and frequency bands | Does not calibrate the microphone or prove ultrasonic sensitivity |
| `CellularDiagnostics` | Reads cell fields exposed by Android | Availability depends on API, OEM, modem and carrier |
| `CellularRiskAnalyzer` | Explainable anomaly heuristics | Not a forensic conclusion |
| `OpenCellIdLookup` | Explicit external database lookup | No request without user action; API key is not persisted |
| `PrivacyInspector` | Inspects Sentinel's own declared permissions | Does not inventory all installed apps |
| `AppLockStore` | PIN verifier, retry delays and lock preferences | PIN is not cryptographically bound to vault access |
| `DeviceCapabilityProfile` | Local OS, hardware, permission, candidate input rates (getMinBufferSize) and Keystore snapshot | No microphone calibration or network transfer |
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

`AudioDiagnostics` provides a dedicated observation mode: live level meter, rolling spectrum and spectrogram, peak/event markers and an adjustable threshold. This takes inspiration from Skewy's live-graph approach without copying its interface or claims. The 17.8–20 kHz band is shown only when the phone's actual sample rate and input path support it (Nyquist limit, microphone, filters and OEM processing). A high advertised sample rate alone does not prove ultrasonic microphone sensitivity.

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

Duress PIN is a separate irreversible flow. After confirmed activation, the app must first revoke/destroy the key protecting the vault DEK, verify that decryption is no longer possible, and only then perform best-effort ciphertext and temporary-file cleanup. PIN-bound protection uses a random DEK wrapped by a PIN-derived key (KDF) and additionally protected by an Android Keystore-held secret; a short PIN is never used directly as an AES key. Migration from the current format must be crash-safe: the old key must remain available until the new format is written and verified. Migration is a transaction with explicit recovery state: (1) generate a random 256-bit DEK; (2) encrypt the new vault to a temporary AES-256-GCM file and read it back for verification; (3) wrap the DEK with a key derived using versioned PBKDF2-HMAC-SHA-256 parameters and a fresh salt, then apply HMAC using a separate non-exportable Android Keystore key; (4) verify DEK unwrapping and read the new vault; (5) atomically switch the manifest to the new format; (6) only after a second verification of the active format delete the old Keystore key and ciphertext. Before the durable intent, legacy is authoritative. Once migration intent exists, MIGRATION_PENDING permits explicit recovery/resume only, not ordinary legacy access or deletion of the sole decryptable copy. Follow the [M26 contract](VAULT_EVENT_CONTRACT.en.md) and coordinator's authenticated manifest v3. After the switch, authentication failure must not silently fall back to the old format; report corruption and preserve old artifacts for controlled recovery.

Emergency-contact notification is opt-in only. Recipients and message are configured in advance; delivery state and offline failure must be handled explicitly. Delivery, stealth or operation after device shutdown cannot be guaranteed. Sentinel does not promise to wipe Android, other apps' data or physically overwrite NAND flash.

### Storage constraints

Storage limits apply across every subsystem, not only the vault:
- journals, caches and observation history have hard bounds and cleanup policies;
- the acoustic waterfall stays in a bounded in-memory ring buffer; persistent snapshots are created only on request;
- maps and offline assets use quotas and eviction rules;
- imported media should use Storage Access Framework references where possible instead of copying files into Sentinel;
- guest access must not duplicate the complete dataset;
- exports and copies outside Sentinel's app container are included in the threat model.

### Event journal and vault

`EventLogger` stores bounded event history in `EncryptedVaultStore`. The vault uses AES-256-GCM and a non-exportable Android Keystore key. Legacy plaintext data is deleted only after the encrypted copy has been written and read back successfully. The journal stores event summaries, not raw audio or full cell observations.

The PIN gate and live journal vault key are currently separate. Unlocking UI does not derive or unlock that key. Standalone PIN-wrapped DEK, PinEncryptedVaultStore and VaultMigrationCoordinator primitives exist, but EventLogger is not integrated; guest PIN and Duress remain unimplemented.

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

## Proposed acoustic protection architecture (not implemented)
See [design and acceptance gates](ACOUSTIC_ROADMAP.en.md). Extend current capture/DSP with a single session owner and serialized state, separate capture/playback FGS, explicit start/stop, observable degradation and no claim of exclusive microphone access. Preserve PIN-lock stop/clear and independent background mic preference. No manifest/services are added by this documentation change.
