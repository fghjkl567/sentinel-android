<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — smartphone, acoustic waves and a privacy symbol" width="100%"></p>

<h1 align="center">Your conversation is your business.</h1>

<p align="center"><strong>Sentinel — Android acoustic and privacy diagnostics.</strong><br>Understand what your microphone picks up, what your phone knows about its mobile network and which permissions the app has.</p>

<p align="center"><a href="README.md">Русский</a> · <a href="#how-to-try-it">How to try it</a> · <a href="docs/README.en.md">Documentation</a></p>

**Android 6.0+ · No root · Closed testing**

Your phone is always nearby: at home, at work and during private conversations. Sentinel aims to make its acoustic environment and available privacy signals easier to understand, without hidden recording or mandatory internet access.

## Look beyond ordinary settings

<table>
<tr><td width="38%"><img src="docs/assets/readme/audio.svg" alt="Microphone and illustrative frequency spectrum" width="100%"></td><td>

### Hear more

An unfamiliar high-pitched sound? Unusual noise? See signal level, frequency spectrum and changes over time on your phone. The graphs help explore the acoustic environment; they do not identify who or what is recording a conversation.

**Now:** live signal analysis without saving raw audio recordings.

</td></tr>
<tr><td><img src="docs/assets/readme/cellular.svg" alt="Phone and illustrative cellular towers" width="100%"></td><td>

### Understand your network

See what cellular information your phone makes available and how it changes. Unusual observations are reasons to investigate circumstances, not evidence of surveillance.

**Now:** local cell snapshots, change indicators and optional external OpenCellID lookup.

</td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="Phone, permissions and a journal lock" width="100%"></td><td>

### Manage your privacy

Review Sentinel's permissions, open Android settings and optionally configure a PIN. Brief diagnostic events are stored in an encrypted local journal.

**Now:** the PIN gates interface access but is not yet bound to the journal encryption key.

</td></tr>
</table>

*Illustrations explain feature concepts; they are not screenshots or actual measurements.*

## Try three simple steps

1. **Open Acoustic diagnostics.** Grant microphone permission, then tap Start measurement. Graphs show the signal your phone receives.
2. **Stop measurement.** In Cellular security, optionally grant precise location and retrieve available cell parameters. A local snapshot does not request GPS coordinates.
3. **Open Privacy inspector.** Review Sentinel's permissions. To review other apps' permissions, open Android's system privacy panel.

## What comes next

The project aims to expand acoustic diagnostics into privacy controls: verifiable sound masking, high-frequency signal observation, stronger local data protection and extended network checks.

These are **development goals, not finished features**. Sentinel does not currently block other microphones or guarantee prevention of recording or detection of surveillance. Phone capabilities depend on hardware and Android.

Inspired by [Skewy](https://skewyapp.github.io/), Sentinel is a separate project with its own architecture and visual identity.

## How to try it

Closed testing only; no stable public release yet. Android 6.0 is the minimum installation version, not confirmed compatibility with every phone.

- With repository access, select an agreed successful [Android CI](https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml) run and download the `sentinel-debug-…` archive from Artifacts while available.
- Extract and install the APK on a separate test phone. Allow installation only from a trusted source, then revoke that permission.
- If signatures differ, do not uninstall an existing app containing data you need. Do not use a debug build for sensitive information.

[Tester instructions](docs/INTERNAL_TEST.md) · [Releases](https://github.com/fghjkl567/sentinel-android/releases)

## FAQ

**Does Sentinel record conversations?** Raw sound is processed in memory; the current implementation has no feature to save or upload raw audio recordings.

**Why location permission?** Android requires it for cell information. OpenCellID is a separate optional lookup: on explicit request, that service receives the selected cell parameters and your API key.

**Can the app tell me whether I am being monitored?** No. Sound peaks and unusual network parameters have many possible explanations. Sentinel is not a hardware jammer or a guarantee of confidentiality.

[Privacy and data](docs/PRIVACY.en.md) · [PIN limitations](docs/APP_LOCK_SECURITY.en.md)

<details>
<summary><strong>For developers and testers</strong></summary>

Kotlin · Jetpack Compose · JDK 17 · SDK 35 · minSdk 23. Dev uses Gradle 8.9; RC has separate Wrapper and signing-verification changes. Follow the selected branch's instructions. Emulator checks do not replace physical-device and signed-release testing.

[Build](docs/DEVELOPMENT.en.md) · [Architecture](docs/ARCHITECTURE.en.md) · [Roadmap](docs/ROADMAP.en.md) · [M01–M40](docs/ACOUSTIC_ROADMAP.en.md) · [Threat model](docs/THREAT_MODEL.en.md) · [Acceptance](docs/RELEASE_ACCEPTANCE.en.md) · [Cellular diagnostics](docs/CELLULAR_SECURITY_DESIGN.en.md) · [Security](docs/SECURITY_ACCEPTANCE.en.md) · [Release signing](docs/RELEASING.en.md)

Branches: `main` primary; `master` / `integration/0.1.0-audit` RC/integration; `dev/0.2-diagnostics` development; [QA matrix](https://github.com/fghjkl567/sentinel-android/tree/qa/rc-device-matrix) extended testing. Check CI for the exact SHA.

</details>
