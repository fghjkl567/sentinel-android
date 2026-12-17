# Reporting a bug or vulnerability

[Русский](REPORTING.md) · [User guide](USER_GUIDE.en.md) · [Threat model](THREAT_MODEL.en.md)

Proposed process for closed testing; a dedicated public security contact, SLA and bounty program have not been approved.

## Ordinary bug

Contact the project owner through an agreed channel; if you have repository access, you may open an issue after sanitizing data. One problem per report. Check open PRs first to avoid duplicating work.

```text
Version / branch / commit SHA:
APK source / CI run / SHA-256 (if available):
Android / model / physical device or emulator:
Reproduction steps (synthetic data):
Expected:
Actual:
Reproducibility:
Permissions and application state:
Screenshot or sanitized log excerpt (if safe):
```

Do not attach actual PINs, API keys, coordinates, cell/subscriber identifiers, conversation recordings, full bugreports or unredacted logcat. Screenshots only of synthetic data using normal means; do not weaken FLAG_SECURE. Do not publish actual journal data.

## Possible vulnerability

If a problem allows lock bypass, data exposure, vault damage or unauthorized capture/transfer, first contact the project owner privately through an existing agreed channel. Do not create a public issue with sensitive details. Do not test others' devices or data or create hazardous acoustic signals. Reproduce only on your own test device with minimal synthetic data.

Include affected SHA/variant, trust boundary, impact, prerequisites, safe minimal reproduction and sanitized evidence. Distinguish a hypothesis, static observation and reproduced issue. Demonstrating extraction of an actual secret is unnecessary.

## Triage and closure

The implementation owner checks duplicates and scope, determines actual severity and links the issue to SEC/M/acceptance IDs. A P0 release gate is not automatically a critical exploitable vulnerability. SDK/emulator failure before installation is not an app bug without separate confirmation.

Closure requires exact fixed revision, applicable regression, result and residual risk. The documentation workstream records evidence and recommendations; the implementation owner handles code, merge and release. A public contact and coordinated disclosure procedure need explicit approval before external distribution.
