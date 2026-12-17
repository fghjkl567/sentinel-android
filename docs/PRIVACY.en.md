# Privacy and data handling

## Principle

Sentinel is a local-first diagnostic tool. Collection must be explicit, limited to a feature, and explained before a permission request or data transfer.

## Android permissions

| Permission | Purpose | When needed |
|---|---|---|
| `RECORD_AUDIO` | Acoustic signal measurement | When the user starts a microphone measurement |
| `ACCESS_COARSE_LOCATION` + `ACCESS_FINE_LOCATION` | Requested together for Android compatibility; precise permission is required for cell metadata exposed by Android | Before reading cell information; approximate-only access does not start a cell snapshot |
| `INTERNET` | Optional OpenCellID lookup | Only after explicit user action |

Cell-field availability also depends on Android version, OEM, modem, carrier and registration state.

Privacy Inspector checks **Sentinel's own permissions**. It does not scan every installed app and does not request `QUERY_ALL_PACKAGES`.

## Local capability profile

Device Capability Profile collects Android version, device model, telephony/microphone feature flags, Sentinel's already-granted permissions, candidate input rates derived from AudioRecord.getMinBufferSize, and Android Keystore availability. It does not request new permissions, start recording, save audio or make network requests. The candidate check does not create or start an AudioRecord stream and does not measure microphone frequency response. Actual client sample rate and hardware response require separate verification.

## Data handling

| Data | Current handling |
|---|---|
| Microphone PCM | Processed in memory; raw recordings are not persisted by default |
| Signal level and FFT | Calculated locally and displayed in the UI |
| Cellular metadata | Read locally when the user requests a snapshot |
| OpenCellID | Lookup only after explicit user action; API key is supplied for that request and not persisted |
| PIN | Plaintext PIN is not stored; verifier material is local |
| Event history | Local `EventLogger` journal encrypted with AES-256-GCM and an Android Keystore key. Legacy plaintext data is removed only after encrypted read-back verification. Never pass raw audio, PINs, API keys, cell identifiers or precise location to the journal |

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

## Planned acoustic protection boundaries
[Acoustic design](ACOUSTIC_ROADMAP.en.md): explicit user-started sessions, visible Android privacy indicator and notification, no raw audio persistence, no privileged global access logs, no inferred third-party attribution, no background start on screen-off/reboot, no bypass of PIN vault. These are future requirements, not implemented FGS or blocking features.

## Current data handling clarification (2026-12-18)

Baseline: dev/0.2-diagnostics ef59ab6. See [data inventory F01–F09 and threat model](THREAT_MODEL.en.md) for retention, boundaries and gaps. No new capability is claimed from unmerged PRs.

- Microphone PCM is transient; this baseline has no raw-audio save or upload feature. Derived spectrum history is bounded in RAM. The system microphone indicator, permission and UI are not proof that other devices cannot record sound.
- The PIN gate protects entry to the UI; the active journal uses a separate Keystore AES key and is not PIN-bound. UI locking reduces incidental disclosure but does not guarantee deletion of all in-memory data. Legacy plaintext migration and PIN-vault migration are different operations.
- OpenCellID receives the API key, MCC/MNC, TAC/LAC, cell ID and RAT in an HTTPS request after explicit action; the server also sees the network request/IP. Sentinel does not intentionally send GPS coordinates or audio. Input clearing is not guaranteed String/OS memory erasure. The process cache currently has no verified TTL or hard bound in dev; see unmerged #6. Provider retention is outside Sentinel's control. Do not equate no automatic transfer with no external transfer.
- The journal retains up to 1,000 events and 2 MiB serialized data; no user-configurable retention/export/delete workflow is confirmed at this baseline. Current event call sites use diagnostic summaries; generic string inputs are not a type-level guarantee against future sensitive fields.
- Source manifest has allowBackup=false and vault uses noBackupFilesDir. Some OEM device-to-device transfers may not honor the same exclusions as cloud backup. Verify merged manifest, backup/restore and D2D; no universal backup/erase guarantee.
- Audio masking, new FGS modes, VPN, maps, guest/duress and external emergency contact flows are planned, not current data processing. Update permissions, data inventory and notices before shipping any of them.

This is technical product documentation, not legal certification or a completed store Data Safety declaration. [Security acceptance](SECURITY_ACCEPTANCE.en.md) describes the remaining checks.
