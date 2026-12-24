# ADR: Evaluation of a Separate Android 4.4 (API 19) Legacy Client

[Русский](ADR_API19_LEGACY_EVALUATION.md) · [Roadmap](ROADMAP.en.md) · [App Lock Security](APP_LOCK_SECURITY.en.md)

## Context

The compatibility roadmap asks to evaluate a separate Android 4.4 KitKat (API 19) client built with classic Android Views and blocking `AudioRecord` reads, explicitly documenting its security limitations without weakening the primary app's security model (`minSdk 23`).

## Security & Platform Limitations on API 19

| Area | Primary app (`minSdk 23+`) | Android 4.4 (`API 19`) | Security impact |
|---|---|---|---|
| **Android Keystore (AES-GCM / HMAC)** | Non-exportable `AES-256-GCM` & `HmacSHA256` keys via `KeyGenParameterSpec` (TEE/StrongBox) | Only RSA key pairs in Keystore; symmetric AES/HMAC Keystore keys were introduced in API 23 | Cannot run `EncryptedVaultStore` / `VaultKeyManager` natively without software fallbacks or RSA wrapping, weakening at-rest key isolation |
| **Runtime permissions** | Explicit runtime grants & revocation (`RECORD_AUDIO`, `ACCESS_FINE_LOCATION`) | Install-time permissions only | Breaks on-demand consent and least-privilege sensor activation |
| **Backup isolation** | `noBackupFilesDir` (API 21+) + `dataExtractionRules` | `noBackupFilesDir` does not exist on API 19 | Higher exposure to ADB/OEM backups |
| **TLS transport** | TLS 1.2/1.3 enabled by default | TLS 1.2 disabled by default in platform `SSLSocketFactory` | Unsafe external API lookups unless bundling a custom TLS stack |
| **UI & Audio APIs** | Jetpack Compose + `AudioDeviceInfo` (API 23+) + `activeRecordingConfigurations` | Classic Views + blocking `AudioRecord.read(...)`, no `AudioDeviceInfo` or `UNPROCESSED` | No audio-route / `Mic-Lock` inspection, no concurrent recording detection |

## Decision

1. **Keep the primary application at `minSdk 23`** so its security guarantees (`KeyGenParameterSpec`, `noBackupFilesDir`, runtime permissions, `AudioDeviceInfo`, `FLAG_SECURE`, Duress key revocation) are **never weakened** for API 19 compatibility.
2. Any future API 19 support must live in a **separate, isolated offline-only artifact** (`:legacy-api19`, Android Views, no `INTERNET` permission, blocking `AudioRecord` for basic live RMS/FFT only, no claim of hardware-backed AES-GCM vaulting, and a clear banner disclosing API 19 limitations).
3. Pure Kotlin DSP logic (`:core:model`) is already decoupled from Android APIs and reusable without affecting the primary app's security boundary.
