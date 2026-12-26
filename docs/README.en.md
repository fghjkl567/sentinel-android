# Sentinel Documentation Map

[Русский](README.md) · [Product overview (README)](../README.en.md) · [Changelog](CHANGELOG.md) · [Code map](../ARCHITECTURE_MAP.md) · [License (The Unlicense)](../LICENSE)

> The root [README.en.md](../README.en.md) provides a quick overview of features, builds and modules; this hub indexes all user guides, architecture specs, contracts and security docs.

## For Users

| Document | Purpose |
|---|---|
| [Product overview](../README.en.md) | Sentinel `0.2.5` highlights, downloads and screenshots. |
| [User guide](USER_GUIDE.en.md) | Installation, Auto-Profile, 3-band calibration, cellular, PIN and backups. |
| [Changelog](CHANGELOG.md) | Release history from `0.1.0` to `0.2.5`. |
| [Distribution & Obtainium](DISTRIBUTION.md) | Release channels, signature verification and [obtainium.json](obtainium.json). |
| [Reporting issues](REPORTING.en.md) | How to safely report bugs or security vulnerabilities. |

## Architecture and Contracts

| Document | Purpose |
|---|---|
| [Architecture](ARCHITECTURE.en.md) | Layers, modules and data flows. |
| [Code map](../ARCHITECTURE_MAP.md) | Inventory of `:core:model` and `:app` files, quotas and tests. |
| [Decision register](ARCHITECTURE_DECISIONS.en.md) | Architectural invariants (ADR-01..09). |
| [Product roadmap](ROADMAP.en.md) | Product milestones and future directions. |
| [Audio session contract](AUDIO_SESSION_CONTRACT.en.md) | Microphone ownership, lifecycle and lock behavior. |
| [DSP contract](DSP_CONTRACT.en.md) | Spectrum, calibration, hum filtering and accuracy. |
| [Masking contract](PLAYBACK_AUTOMATION_CONTRACT.en.md) | Acoustic masking and safe trigger reactions. |
| [Vault contract](VAULT_EVENT_CONTRACT.en.md) | Journal, PIN session, migration and storage. |
| [Device & network contract](DEVICE_NETWORK_CONTRACT.en.md) | Android capabilities, cellular observations and providers. |

## Security and Privacy

| Document | Purpose |
|---|---|
| [Privacy](PRIVACY.en.md) | Data handling, permissions and Zero-PII principles. |
| [Threat model & hardening](en/THREAT_MODEL_AND_HARDENING.md) | Threats, mitigations and honest boundaries. |
| [Threat model (flows)](THREAT_MODEL.en.md) | Data flows F01–F09 and risks SEC-01–12. |
| [MASVS/MASTG checks](SECURITY_ACCEPTANCE.en.md) | Security verification criteria. |
| [PIN security](APP_LOCK_SECURITY.en.md) | PIN cryptography and lock boundaries. |
| [App Lock](ANDROID_LOCK_SCREEN.en.md) | Lock screen specification. |
| [Duress Mode](DURESS_MODE_DESIGN.en.md) | Emergency cryptographic erasure design. |
| [Cellular diagnostics](CELLULAR_SECURITY_DESIGN.en.md) | Available modem fields and interpretation limits. |
| [Acoustic protection reference](ACOUSTIC_PROTECTION_REFERENCE.en.md) | Ultrasonic beacon detection rules and physical limits. |

## Build and Release

| Document | Purpose |
|---|---|
| [Development](DEVELOPMENT.en.md) | Local build, emulators and quality gates (`fastCheck`). |
| [CI/CD](CI_CD.en.md) | Verification and release validation pipelines. |
| [Signed release](RELEASING.en.md) | Signing key custody, APK verification and publishing. |
