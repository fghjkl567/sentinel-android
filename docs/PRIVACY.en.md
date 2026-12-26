# Privacy and Data Handling

[Русский](PRIVACY.md) · [Threat model](en/THREAT_MODEL_AND_HARDENING.md) · [Documentation hub](README.en.md)

## Principle

Sentinel is a local-first diagnostic tool. Every collection path is explicit, scoped to a single feature, and explained before requesting a permission or making a network call. In the `sentinel-offline-<version>.apk` build (`-Psentinel.offline=true`), `android.permission.INTERNET` is completely removed from the manifest at build time.

## Android Permissions

The current [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) declares 10 permissions (9 in the `offline` build):

| Permission | Purpose | When needed |
|---|---|---|
| `RECORD_AUDIO` | Live acoustic analysis, room calibration, and opt-in background triggers | Only when the user explicitly starts acoustic measurement or background monitoring |
| `ACCESS_COARSE_LOCATION` + `ACCESS_FINE_LOCATION` | Requested together for Android 12+ compatibility; precise access is required to read exposed cell metadata and passive Wi-Fi scan results | Before reading cellular snapshots, Wi-Fi audit results, or plotting current position on the map |
| `ACCESS_WIFI_STATE` | Install-time normal permission for passive Wi-Fi state inspection | Granted at install; zero silent background scanning |
| `ACCESS_NETWORK_STATE` | Install-time normal permission for passive active-transport, DNS, and Private DNS inspection | Granted at install; does not intercept traffic |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE` | Opt-in background monitor (`SentinelMonitorService`) with a persistent notification and inline Stop button | Only when the user explicitly enables background monitoring |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Opt-in background acoustic masking (`AudioMaskingService`) with a persistent notification | Only while background masking playback is active |
| `POST_NOTIFICATIONS` | Foreground-service notifications and quiet trigger alerts (`NOTIFY_ONLY` by default) | Android 13+; requested when enabling background monitoring |
| `INTERNET` | Opt-in tower verification (BeaconDB, OpenCellID, Unwired Labs), online map tiles, and opt-in `LocalDnsVpnService` upstream DNS forwarding | Configurable in Settings → Cell verification & Blacklist; **stripped entirely in the `offline` build** |

Sentinel **does not request** `READ_PHONE_STATE`, `VIBRATE`, `READ_MEDIA_AUDIO`, or `QUERY_ALL_PACKAGES`. Dual-SIM cellular diagnostics run without `READ_PHONE_STATE`, haptic feedback uses zero-permission Compose Haptics, audio tracks and dumps are imported via Android SAF, and app permission auditing (`AppAuditScreen`) honors Android 11+ package-visibility rules.

## Data Handling

| Data | Current Handling (`0.2.5`) |
|---|---|
| **Microphone PCM** | Processed strictly in RAM (reusable buffers); raw audio is never written to disk |
| **Levels, FFT & ultrasonic triggers** | Computed locally; `beacon_rules` are cached in memory with zero disk I/O in the audio loop; mic-hijack detection (`isClientSilenced`, Android 10+) requires zero extra permissions |
| **Cellular metadata** | Read locally on demand (including Dual-SIM while Wi-Fi is active); familiar-cell baseline and Room SQLite cache have user-configurable limits, retention, and manual clear |
| **Zero-Trust Wi-Fi & zones** | Connecting to Wi-Fi never weakens protection by default; user-trusted zones are stored as SHA-256 hashes without plaintext SSIDs in logs |
| **BeaconDB / Unwired Labs / OpenCellID** | In the Full build, configurable in Settings → Cell verification & Blacklist (per-provider switches, per-pass cap, manual-only mode; unavailable in `offline` builds). Only MCC/MNC/LAC/CID are sent (never GPS or IMSI); HTTP redirects are blocked; API keys are stored in `AES-256-GCM` (`noBackupFilesDir`), cleared from RAM on lock, and deletable by the user |
| **Cell Blacklist** | Stored locally encrypted (`AES-256-GCM`, `noBackupFilesDir`, excluded from cloud backups) and destroyed on Duress Mode. Provides early-warning alerts, red map pins, and journal entries |
| **`.sprofile` & `.skeys` backups** | Exported on demand through SAF with password encryption (`PBKDF2-HMAC-SHA-256` 310,000 iterations + `AES-256-GCM`); passwords are never stored on disk |
| **Reports & clipboard** | Redacted reports export via SAF (`ACTION_CREATE_DOCUMENT`) or copy with `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+), excluding PINs, API keys, raw audio, and cell IDs |
| **PIN, Guest PIN & Duress PIN** | Plaintext PINs are never stored; verifiers use `PBKDF2-HMAC-SHA-256` (310k) + non-exportable Android Keystore HMAC. Guest PIN never duplicates the vault; Duress PIN revokes vault keys and verifies decryption fails |
| **Event journal (`EventLogger`)** | Sealed with `AES-256-GCM` (`noBackupFilesDir`) via Android Keystore or PIN-wrapped random DEK (`VaultMigrationCoordinator`, `v2`/`v3` manifests). Bounded at 1,000 entries / 2 MiB with configurable retention and manual clear |
| **Android cloud backups** | Blocked in manifest (`allowBackup="false"`, `fullBackupContent="false"`, `data_extraction_rules.xml`) and verified against `LocalTransport` |

Use of OpenCellID data must comply with CC BY-SA 4.0 and attribution requirements. Encryption protects data at rest while locked; it does not protect an already-unlocked session and does not promise physical NAND flash overwrite.

## What Sentinel Does Not Do

- Does not intercept calls, SMS, or other subscribers' traffic.
- Does not collect third-party subscriber identifiers (IMSI/IMEI).
- Does not perform hidden background audio recording or persist raw audio.
- Does not ship telemetry, crash analytics, or tracking SDKs.
- Does not claim forensic proof of surveillance or its absence.
