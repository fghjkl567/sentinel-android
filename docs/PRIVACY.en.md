# Privacy and data handling

## Principle

Sentinel is a local-first diagnostic tool. Collection must be explicit, limited to a feature, and explained before a permission request or data transfer.

## Android permissions

| Permission | Purpose | When needed |
|---|---|---|
| `RECORD_AUDIO` | Acoustic signal measurement | When the user starts a microphone measurement |
| `ACCESS_COARSE_LOCATION` + `ACCESS_FINE_LOCATION` | Requested together for Android compatibility; precise permission is required for cell metadata and passive Wi-Fi list exposed by Android | Before reading cell information; approximate-only access does not start a cell snapshot |
| `ACCESS_WIFI_STATE` | Install-time normal permission for reading Wi-Fi state in the passive wireless audit module | Granted at install; no silent background scanning |
| `ACCESS_NETWORK_STATE` | Install-time normal permission for passive inspection of active transport, DNS servers, and Private DNS mode | Granted at install; does not intercept traffic |
| `INTERNET` | Cell-tower verification across international providers (BeaconDB, OpenCellID, Unwired Labs), online map tiles, and opt-in `LocalDnsVpnService` upstream DNS forwarding; completely stripped in `-Psentinel.offline=true` builds | In standard builds, per-BS verification is configurable and toggleable per provider in Settings → Cell verification & Blacklist |

Cell-field availability also depends on Android version, OEM, modem, carrier and registration state.

Privacy Inspector checks **Sentinel's own permissions**. It does not scan every installed app and does not request `QUERY_ALL_PACKAGES`.

## Local capability profile

Device Capability Profile collects Android version, device model, telephony/microphone feature flags, Sentinel's already-granted permissions, buffer size estimates from `AudioRecord.getMinBufferSize`, and Android Keystore availability. It does not request new permissions, start recording, save audio or make network requests. The profile neither opens an input stream nor measures microphone frequency response.

## Data handling

| Data | Current handling |
|---|---|
| Microphone PCM | Processed in memory; raw recordings are not persisted by default |
| Signal level and FFT | Calculated locally and displayed in the UI |
| Cellular metadata | Read locally when requested; optional familiar-cell baseline and local Room tower cache have user-adjustable limits and retention (including unlimited) plus manual clear |
| OpenCellID / BeaconDB / Unwired Labs | In standard builds, automatic per-BS verification across enabled international providers is on by default and fully configurable in Settings → Cell verification & Blacklist (per-provider switches, batch cap, manual-only mode; completely disabled in `-Psentinel.offline=true` builds). Only tower IDs (MCC/MNC/LAC/CID) are sent — never GPS or IMSI; redirects are blocked; API keys are stored encrypted (`AES-256-GCM` / Keystore in `noBackupFilesDir`), cleared from RAM on lock, and clearable by the user |
| Cell Blacklist & Trusted towers | Stored locally encrypted (`AES-256-GCM`, `KeySlot.CELL_CACHE` in `noBackupFilesDir`, excluded from cloud backups) and destroyed on Duress Mode. Standard Android apps cannot block modem RF attachment — the Blacklist provides early-warning alerts, red map pins, and journal logs |
| Export & clipboard | Redacted reports export via SAF (`ACTION_CREATE_DOCUMENT`) or copy with `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+), excluding PINs, API keys, raw audio and cell identifiers |
| PIN | Plaintext PIN is not stored; verifier material is local |
| Event history | Local `EventLogger` journal encrypted with AES-256-GCM and a dedicated Android Keystore key by default. Optional PIN migration uses a wrapped data key. Legacy plaintext data is removed only after encrypted read-back verification. Never pass raw audio, PINs, API keys, cell identifiers or precise location to the journal |

OpenCellID is an external service. Before lookup, users should understand which cell identifiers are transmitted. Crowdsourced records may be incomplete, stale or imprecise. Use must comply with CC BY-SA 4.0 and attribution requirements.

The journal stores short diagnostic events, not raw audio samples or full cell observations. Encryption protects the file at rest when the key is unavailable; it does not protect against an already-unlocked or compromised app. Key deletion revokes access to ciphertext but does not guarantee physical flash erasure.

## What Sentinel does not do

- It does not intercept calls, SMS or cellular traffic.
- It does not collect identifiers belonging to other subscribers.
- It does not start hidden audio recording.
- It does not automatically upload audio or cell snapshots to a cloud service.
- It does not promise reliable IMSI-catcher detection or proof that surveillance is absent.

## Before release

- Test permission flows on API 26, modern Android and multiple OEM implementations.
- Verify actual OpenCellID payload, TLS behavior and error handling.
- Exclude secrets and personal data from logs and crash reports.
- Define user controls for journal retention, export and deletion; the current journal retains at most 1,000 recent events.
- Before cloud features, publish transmitted fields, purposes, retention and legal basis.
