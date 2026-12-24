# Sentinel documentation map

[Русский](README.md) · [Project showcase (README)](../README.en.md) · [Code map](../ARCHITECTURE_MAP.md) · [Current checkpoint](QA_CHECKPOINT.md) · [License (The Unlicense)](../LICENSE)

> **How docs are organized:** the root [README.en.md](../README.en.md) is the quick visual overview of product features, modules and builds; this hub is the single index for user guides, architecture, security contracts and QA evidence without duplication.

Android 6.0 / API 23 minimum; no root. User guides, design contracts and verified testbench evidence are kept cleanly separated below.

## Users and testers

| Document | Purpose |
|---|---|
| [Product overview](../README.en.md) | Purpose and visual introduction. |
| [User guide](USER_GUIDE.en.md) | First launch, measurements, permissions and limits. |
| [Closed testing](INTERNAL_TEST.md) | Test APK installation and verification scenarios (RU/EN). |
| [Reporting](REPORTING.en.md) | Safe evidence reporting. |

## Architecture and development

| Document | Purpose |
|---|---|
| [Product roadmap](ROADMAP.en.md) | Versions and original feature backlog; not a second M01–M40 plan. |
| [M01–M40 sequence](ACOUSTIC_ROADMAP.en.md) | Dependencies, priorities and implementation handoff. |
| [Architecture](ARCHITECTURE.en.md) | Components and current/planned boundaries. |
| [Code map](../ARCHITECTURE_MAP.md) | Exact inventory of `:core:model` and `:app` files, quotas and tests. |
| [Decision register](ARCHITECTURE_DECISIONS.en.md) | Observed baseline and proposed decisions (ADR-01..09). |
| [Changelog](CHANGELOG.md) | Chronology of releases and milestones. |

## Implementation contracts

| Document | Purpose |
|---|---|
| [M04–M09 · Audio session](AUDIO_SESSION_CONTRACT.en.md) | Resource ownership, lifecycle, Stop/Lock. |
| [M11–M16 · DSP](DSP_CONTRACT.en.md) | Spectrum, measurement quality and fixtures. |
| [M17–M22 · Playback](PLAYBACK_AUTOMATION_CONTRACT.en.md) | Sound masking and safe control. |
| [M23–M28 · Vault](VAULT_EVENT_CONTRACT.en.md) | Journal, PIN session, migration and retention. |
| [M29–M36 · Device and network](DEVICE_NETWORK_CONTRACT.en.md) | Android capabilities, observations and providers. |

## Security and privacy

| Document | Purpose |
|---|---|
| [Privacy](PRIVACY.en.md) | Data processing and external transfers. |
| [Threat model](THREAT_MODEL.en.md) | F01–F09 flows and SEC-01–12 risks. |
| [M38 · MASVS/MASTG](SECURITY_ACCEPTANCE.en.md) | Security checks and dependencies. |
| [PIN security](APP_LOCK_SECURITY.en.md) | Current behavior and PIN boundaries. |
| [App Lock](ANDROID_LOCK_SCREEN.en.md) | Lock design specification. |
| [Duress Mode](DURESS_MODE_DESIGN.en.md) | Proposed emergency revocation flow. |
| [Cellular diagnostics](CELLULAR_SECURITY_DESIGN.en.md) | Exposed fields and interpretation limits. |
| [Acoustic protection & reference](ACOUSTIC_PROTECTION_REFERENCE.en.md) | Ultrasonic beacon rules (SoniControl model), software references and physical limits. |

## Build, QA and release

| Document | Purpose |
|---|---|
| [Development](DEVELOPMENT.en.md) | Local build and verification rules. |
| [M39 · CI/CD](CI_CD.en.md) | Current configuration and historical rollout. |
| [M37–M40 · Acceptance](RELEASE_ACCEPTANCE.en.md) | Historical evidence and release gates. |
| [Signed release](RELEASING.en.md) | Key custody and publication conditions. |

## Maintenance rules

- ROADMAP owns product scope; ACOUSTIC_ROADMAP owns milestone order; contracts own acceptance requirements. QA_CHECKPOINT tracks current evidence, RELEASE_ACCEPTANCE records historical results; CI_CD owns workflow variants. Dated historical checkpoints are evidence for their own revision only.
- Use BASELINE / PROPOSED / DRAFT / MERGED / PASS / FAIL / SKIPPED / NOT RUN explicitly. A merged feature is not necessarily accepted; green CI is not physical or production validation.
- Keep RU/EN aligned by identifiers, requirements and limitations, not merely heading count. Keep stable file paths; older unsuffixed English copies of the lock-screen, duress, cellular and release designs are compatibility references; use the linked `.en.md` and `.ru.md` variants for maintained bilingual content.
- If code differs from the documentation, record the exact revision, correct current claims and hand off defects rather than silently weakening a contract. Do not duplicate open implementation PRs.
