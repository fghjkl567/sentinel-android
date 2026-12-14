# Sentinel architecture

## Overview

Sentinel is a native Kotlin and Jetpack Compose Android app. The UI coordinates independent diagnostic components using public Android APIs. Results are processed locally except for an OpenCellID request explicitly initiated by the user.

## Components

| Component | Responsibility | Boundary |
|---|---|---|
| `MainActivity` | Compose UI, permissions and lifecycle orchestration | No expensive data processing |
| `AudioDiagnostics` | Starts/stops `AudioRecord`, receives PCM | Raw audio is not persisted by default |
| `SpectrumAnalyzer` | FFT and frequency bands | Does not calibrate the microphone or prove ultrasonic sensitivity |
| `CellularDiagnostics` | Reads cell fields exposed by Android | Availability depends on API, OEM, modem and carrier |
| `CellularRiskAnalyzer` | Explainable anomaly heuristics | Not a forensic conclusion |
| `OpenCellIdLookup` | Explicit external database lookup | No request without user action; API key is not persisted |
| `PrivacyInspector` | Inspects Sentinel's own declared permissions | Does not inventory all installed apps |
| `AppLockStore` | PIN verifier, retry delays and lock preferences | PIN is not cryptographically bound to vault access |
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

### Cellular
1. The user requests a cell snapshot.
2. `CellularDiagnostics` reads fields exposed by Android for the device's own serving and neighbour cells.
3. `CellularRiskAnalyzer` compares the current snapshot with the previous observation and emits conservative indicators.
4. OpenCellID is contacted only after a separate explicit user action. Required cell identifiers and the API key are sent for that lookup.

Missing fields are not evidence of an attack. Heuristic findings are not proof of an IMSI-catcher.

### Event journal and vault

`EventLogger` stores bounded event history in `EncryptedVaultStore`. The vault uses AES-256-GCM and a non-exportable Android Keystore key. Legacy plaintext data is deleted only after the encrypted copy has been written and read back successfully. The journal stores event summaries, not raw audio or full cell observations.

The PIN gate and vault key are separate. Unlocking the UI does not derive or unlock the vault key. Duress Mode is not implemented.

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
