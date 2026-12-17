# Sentinel

**Understand more about the sounds around you, your mobile network and your Android phone's privacy.**

Sentinel helps you examine your phone and surroundings. It shows the sounds your microphone picks up, the cellular network information Android makes available, and the permissions granted to Sentinel itself.

[Русский](README.md) · [How to try it](#how-to-try-it) · [Documentation](docs/README.en.md)

> **Status: early development, closed testing.** Android 6.0 and newer, no root required. This is the minimum installation version, not a guarantee of compatibility with every phone. There is no stable public release yet.

## What Sentinel can help you with

| Situation | What the app shows |
|---|---|
| You want to investigate an unusual sound or high-pitched noise | Sound level and frequencies in real time. |
| You want to see how sound changes over time | A graph of recent measurements. The experimental dev version also lets you set a level threshold and count crossings. |
| You want to understand your mobile network connection | Available serving and neighboring cell information, changes between snapshots and possible anomalies. |
| You want to review access to the microphone or other data | Sentinel's own permissions and links to Android settings. |
| You want to restrict access to the app | Optional PIN, auto-lock settings and an encrypted local journal of brief events. |

Sentinel helps you observe and understand available signals. **It cannot prove that someone is listening to you or guarantee that nobody is recording you.**

## How to use it

After installing, open Sentinel. Use the overview for everyday checks; the detailed view displays additional technical information.

### 1. See which sounds your phone picks up

Open Acoustic diagnostics, grant microphone access and tap Start measurement. Speak normally or observe the sounds in the room. When finished, tap Stop measurement.

- **Sound level** shows the strength of the signal received by the microphone. This is a digital measurement, not a professional sound-level meter reading.
- **Spectrum** shows which low and high frequencies are present in the signal.
- **Spectrum history** helps you see when changes in the sound appeared or disappeared.

A peak on the graph does not mean there is a hidden recorder or surveillance device nearby. Your phone may also be unable to pick up some high frequencies.

### 2. Check your mobile network

In Cellular security, tap the cell-information permission button and grant precise location if you want to use this feature. Refresh the information if needed.

A cell is an area covered by a mobile network. Your phone only reports information available to ordinary Android apps. Unusual changes may be caused by movement, switching between towers, the carrier or the phone itself.

Android requires location permission to access these parameters. Sentinel does not request GPS coordinates for an ordinary local cell snapshot.

External OpenCellID lookup is optional. It requires your own API key and a separate button press. The selected cell identifiers and key are sent to that service when requested; basic diagnostics work locally without it.

### 3. Review permissions and set up a PIN

Privacy inspector shows Sentinel's own permissions. To review permissions of other apps, use Android's system privacy settings.

Optionally configure a PIN and automatic locking. The PIN restricts access to the interface but is not yet the journal encryption key. Do not rely on it instead of your phone's device lock. Manual-lock persistence across restart must be verified for the selected build.

## What happens to your data

- Sound is analyzed on your phone. The current implementation does not have a feature to save or upload raw audio recordings.
- Cell information is processed locally, except for a separate OpenCellID lookup you choose to make.
- A brief diagnostic event journal is encrypted and stored on the device. It is not designed to store audio recordings or full cell snapshots.
- The app does not intercept calls, SMS or other people's network traffic. It does not obtain a complete record of other apps' microphone access.

Details: [privacy and data](docs/PRIVACY.en.md), [PIN security](docs/APP_LOCK_SECURITY.en.md), [threat model](docs/THREAT_MODEL.en.md).

## How to try it

Sentinel is currently for closed testing. Do not use a test build for sensitive data or as your only protection for a confidential conversation.

1. If you have repository access, open [Android CI](https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml) and select a successful run of the branch agreed with the developer.
2. Under **Artifacts**, download the `sentinel-debug-…` archive if still available and extract the APK.
3. Install it on a separate test phone using Android's package installer. If necessary, allow installation only from a trusted source and revoke that permission after installation.

This is a debug-signed APK, not a production release. If Android rejects an update because the installed version has a different signature, do not uninstall an app containing data you need; use a separate test device.

[Closed testing instructions](docs/INTERNAL_TEST.md) · [GitHub Releases](https://github.com/fghjkl567/sentinel-android/releases) (no public release yet).

## What comes next

Sentinel is being developed gradually: more detailed sound analysis, sound masking with measured effectiveness, extended network diagnostics, stronger protection for local data, and observation history.

These are not part of a verified release yet. In particular, Sentinel does not currently block other microphones, guarantee ultrasonic detection, act as a VPN, antivirus or hardware jammer. Guest mode and Duress PIN (emergency data-access revocation) are planned, but are not available in the live journal.

[Development roadmap](docs/ROADMAP.en.md) · [Architecture roadmap M01–M40](docs/ACOUSTIC_ROADMAP.en.md)

## For developers and testers

<details>
<summary>Build, branches and technical documentation</summary>

- Kotlin, Jetpack Compose, JDK 17; Android SDK 35, minSdk 23.
- The current dev baseline uses Gradle 8.9; the integration RC branch contains separate Gradle Wrapper and signing-verification changes. Follow the build instructions for the chosen branch: [development guide](docs/DEVELOPMENT.en.md).
- `main` is the primary branch; `master` and `integration/0.1.0-audit` are current RC/integration work; `dev/0.2-diagnostics` is separate development. Extended tests: [QA matrix](https://github.com/fghjkl567/sentinel-android/tree/qa/rc-device-matrix).
- [Android CI](https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml) checks builds; the result for a specific SHA matters more than a general badge. Emulators do not replace physical phones. A signed production release and broad device compatibility are not confirmed yet.

| Document | Purpose |
|---|---|
| [Documentation index](docs/README.en.md) | Complete RU/EN index |
| [Architecture](docs/ARCHITECTURE.en.md) | Components and data flows |
| [Development](docs/DEVELOPMENT.en.md) | Build and test |
| [PIN security](docs/APP_LOCK_SECURITY.en.md) | Lock model and journal |
| [Cellular diagnostics](docs/CELLULAR_SECURITY_DESIGN.en.md) | Android limitations and interpretation |
| [Threat model](docs/THREAT_MODEL.en.md) | Risks and trust boundaries |
| [Security acceptance](docs/SECURITY_ACCEPTANCE.en.md) | OWASP MASVS/MASTG |
| [Release guide](docs/RELEASING.en.md) | APK/AAB signing and release |
| [Release acceptance](docs/RELEASE_ACCEPTANCE.en.md) | Readiness evidence and QA |

</details>
