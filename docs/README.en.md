# Sentinel documentation

**Compatibility:** the primary app targets Android 6.0 (API 23) and later. Android 4.4 (API 19) is a separate legacy-client evaluation; the current Compose UI and Keystore capabilities do not provide equivalent support on API 19.

Read in this order:
1. [Project overview](../README.en.md)
2. [Architecture](ARCHITECTURE.en.md)
3. [Privacy](PRIVACY.en.md)
4. [App lock security](APP_LOCK_SECURITY.en.md)
5. [Cellular security](CELLULAR_SECURITY_DESIGN.en.md)
6. [Roadmap](ROADMAP.en.md)
7. [Development](DEVELOPMENT.en.md)
8. [Release guide](RELEASING.en.md)
9. [Duress mode design](DURESS_MODE_DESIGN.en.md)
10. [Android lock screen integration](ANDROID_LOCK_SCREEN.en.md)

| Goal | Document |
|---|---|
| Understand the project | [README](../README.en.md) |
| Build and test | [Development](DEVELOPMENT.en.md) |
| Understand app components | [Architecture](ARCHITECTURE.en.md) |
| Review permissions and data flows | [Privacy](PRIVACY.en.md) |
| Understand cellular-detection limits | [Cellular security](CELLULAR_SECURITY_DESIGN.en.md) |
| Check feature readiness | [Roadmap](ROADMAP.en.md) |
| Review PIN and vault behavior | [App lock security](APP_LOCK_SECURITY.en.md) |
| Prepare a signed release | [Release guide](RELEASING.en.md) |
| Review emergency access revocation | [Duress mode design](DURESS_MODE_DESIGN.en.md) |
| Review Android lock-screen integration | [Android lock screen](ANDROID_LOCK_SCREEN.en.md) |

Every maintained document should have Russian and English versions with matching scope. If implementation and documentation disagree, verified code takes precedence; fix the discrepancy before release.

## Ordered development milestones
[Acoustic security design and M01–M40](ACOUSTIC_ROADMAP.en.md) — competitor references, Android API constraints, current integration baseline, test gates and chat handoff. Original roadmap remains intact.

## Complete implementation contract index (design only)

- [M04–M09: AUDIO_SESSION_CONTRACT](AUDIO_SESSION_CONTRACT.en.md)
- [M11–M16: DSP_CONTRACT](DSP_CONTRACT.en.md)
- [M17–M22: PLAYBACK_AUTOMATION_CONTRACT](PLAYBACK_AUTOMATION_CONTRACT.en.md)
- [M23–M28: VAULT_EVENT_CONTRACT](VAULT_EVENT_CONTRACT.en.md)
- [M29–M36: DEVICE_NETWORK_CONTRACT](DEVICE_NETWORK_CONTRACT.en.md)
- [M37–M40: RELEASE_ACCEPTANCE](RELEASE_ACCEPTANCE.en.md)

M01–M03 and M10 remain defined in the acoustic roadmap; M37–M40 are recurring gates. Documentation covers all 40 milestones, not implementation status. Start M01/M03 and continue existing M26/M28 separately; see RELEASE_ACCEPTANCE for handoff.

## Security review and evidence

- [Threat model and data inventory (M02)](THREAT_MODEL.en.md) — current flows, trust boundaries, SEC-01–SEC-12 and implementation handoff.
- [MASVS/MASTG acceptance mapping (M38)](SECURITY_ACCEPTANCE.en.md) — test evidence, scope and remaining gaps.
- [Architecture decision register](ARCHITECTURE_DECISIONS.en.md) — proposed vs observed decisions, dependencies and change control.

## User and tester documentation

- [User guide](USER_GUIDE.en.md) — first launch, practical diagnostics, interpretation and limitations.
- [Reporting bugs and vulnerabilities](REPORTING.en.md) — safe evidence and closed-testing handoff.
- [CI/CD architecture and operations](CI_CD.en.md) — rollout, Gradle/SDK caching, emulator jobs, exact release gates.
