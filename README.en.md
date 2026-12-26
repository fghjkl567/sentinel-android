<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — smartphone, sound waves and privacy shield" width="100%"></p>

<p align="center"><sub>Open-source privacy shield for Android · 0.2.5</sub></p>

<h1 align="center">Your conversation is your business.</h1>

<p align="center">Your microphone, cell tower, and background permissions on one screen.<br>Sentinel catches ultrasonic beacons, flags 2G downgrades, and alerts you when another app silences your mic.</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-0.2.5.apk"><img src="https://img.shields.io/badge/Sentinel_0.2.5-APK-006859?style=for-the-badge&logo=android&logoColor=white" alt="Download sentinel-0.2.5.apk"></a>
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-offline-0.2.5.apk"><img src="https://img.shields.io/badge/Offline_0.2.5-Zero_Internet-1E3A5F?style=for-the-badge" alt="Download sentinel-offline-0.2.5.apk"></a>
  <a href="docs/obtainium.json"><img src="https://img.shields.io/badge/Obtainium-Config-4A5568?style=for-the-badge" alt="Obtainium config"></a>
</p>

<p align="center"><sub>Android 6.0+ · No root · Zero trackers · Public domain (<a href="LICENSE">The Unlicense</a>) · Quiet notify-only alerts by default · <a href="https://github.com/fghjkl567/sentinel-android/releases/tag/v0.2.5">SHA256SUMS</a></sub></p>

<p align="center">
  <a href="README.md">Русский</a> ·
  <a href="docs/USER_GUIDE.en.md">User Guide</a> ·
  <a href="docs/CHANGELOG.md">Changelog</a> ·
  <a href="docs/README.en.md">All Docs</a>
</p>

---

<p align="center">
  <img src="docs/screenshots/home.png" width="250" alt="Overview screen in AMOLED Cobalt theme">
  <img src="docs/screenshots/triggers.png" width="250" alt="Ultrasonic beacon trigger and cooldown controls">
  <img src="docs/screenshots/hacker.png" width="250" alt="Hacker Matrix theme and live protection status">
</p>

<details>
<summary><strong>6 more screens: audio spectrum, cellular security, tower map, journal, modules and 8 themes</strong></summary>

<p align="center">
  <img src="docs/screenshots/acoustic.png" width="240" alt="Live audio spectrum and RMS">
  <img src="docs/screenshots/cellular.png" width="240" alt="Local cellular security and ciphering">
  <img src="docs/screenshots/map.png" width="240" alt="Cell-tower map">
</p>
<p align="center">
  <img src="docs/screenshots/journal.png" width="240" alt="Encrypted event journal">
  <img src="docs/screenshots/modules.png" width="240" alt="Toggleable 12-module deck">
  <img src="docs/screenshots/settings.png" width="240" alt="8 color palettes and appearance">
</p>
</details>

## When Sentinel Helps

| Situation | What Sentinel does |
|---|---|
| **Meeting room, office, or hotel** | Calibrates room noise in 10 seconds, watches for ultrasonic beacons (`17.5–21.5 kHz`), ignores steady PSU hum, and starts masking noise in one tap |
| **Travel and public Wi-Fi** | Keeps **Zero-Trust Wi-Fi** on by default, flags 2G downgrades (including Dual-SIM), plots cell towers on the map, and maintains an encrypted blacklist |
| **Suspected background recording** | Alerts you when another app silences your microphone (`Android 10+`), audits external audio inputs, and flags risky permission pairs |
| **Device seizure risk** | Encrypts logs and keys with `AES-256-GCM`, locks access with a PIN, adds one-tap Emergency Lock, and supports cryptographic erasure (**Duress Mode**) |

## How It Works

<table>
<tr><td width="38%"><img src="docs/assets/readme/audio.svg" alt="Acoustic protection and ultrasonic beacons" width="100%"></td><td>

<sub>Acoustics & Triggers</sub>
### Catches ultrasonic beacons, skips household hum

Generic detectors fire endlessly on phone chargers, displays, and notification chimes. Sentinel tracks carrier stability, filters out Android's own audio playback, and auto-calibrates thresholds across three noise bands.

Raw audio stays strictly in RAM and is never written to disk.

</td></tr>
<tr><td>

<sub>Cellular & Zero-Trust</sub>
### Verifies towers locally or completely offline

Sentinel trusts zero Wi-Fi networks by default: protection stays strict on every connection, and every base station is checked against the local Room cache and an encrypted blacklist.

Want air-gapped certainty? In `sentinel-offline-0.2.5.apk`, the `android.permission.INTERNET` permission is stripped from the manifest at build time.

</td><td><img src="docs/assets/readme/cellular.svg" alt="Cell-tower map and cellular diagnostics" width="100%"></td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="PIN, Duress Mode and encrypted journal" width="100%"></td><td>

<sub>Privacy & Modules</sub>
### Only what you enable runs

All **12 modules** toggle off in one tap, releasing memory and halting background work immediately.

Logs, keys, and settings stay sealed with Android Keystore, and you can move your full setup to a new phone via encrypted backups (`.sprofile`, `.skeys`).

</td></tr>
</table>

## Test It in 60 Seconds

1. **Download the APK:** [sentinel-0.2.5.apk](https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-0.2.5.apk) (Full) or [sentinel-offline-0.2.5.apk](https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-offline-0.2.5.apk) (Zero-Internet Offline).
2. **Run the 10s Wizard** under *Settings → Profiles & Auto-Protection* to match trigger thresholds to your room.
3. **Tap Self-Test** right below it to watch FSK beacon detection, hum rejection, and OS permission checks run in one second.

> Official releases share one signing certificate for safe in-place upgrades without losing your PIN or keys (cert SHA-256: `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`).

## Honest Boundaries

- **Hardware reality:** ultrasonic reach depends on your phone's physical microphone.
- **Context first:** a single cellular anomaly signals that your surroundings deserve a closer look, never standalone proof of interception.
- **Zero surprises:** background triggers default to quiet `NOTIFY_ONLY` alerts and never hijack your screen.

Read more: [Threat Model](docs/en/THREAT_MODEL_AND_HARDENING.md) · [Privacy](docs/PRIVACY.en.md).

## Developers

<details>
<summary><strong>Build from source, 535 unit tests (98% JaCoCo) and documentation index</strong></summary>

- **Stack:** Kotlin, Jetpack Compose, pure-Kotlin `:core:model`, `minSdk 23`, `targetSdk 35`, JDK 17, Gradle Wrapper 8.9.
- **Verified on `0.2.5`:** `fastCheck` (`535` JVM tests, JaCoCo `98.0%` lines / `87.3%` branches on critical vault/PIN classes, `0` Android Lint errors) + `AndroidKeyStoreIntegrationTest` on AOSP API 23 / 34 / 35.

```bash
./gradlew fastCheck
./gradlew assembleDebug
./gradlew -Psentinel.offline=true assembleDebug
```

| Topic | Document |
|---|---|
| User guide | [docs/USER_GUIDE.en.md](docs/USER_GUIDE.en.md) |
| Full release history | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Documentation hub | [docs/README.en.md](docs/README.en.md) |
| Architecture & code map | [docs/ARCHITECTURE.en.md](docs/ARCHITECTURE.en.md) · [ARCHITECTURE_MAP.md](ARCHITECTURE_MAP.md) |
| Local build & signed release | [docs/DEVELOPMENT.en.md](docs/DEVELOPMENT.en.md) · [docs/RELEASING.en.md](docs/RELEASING.en.md) |

</details>

---

<p align="center">Public domain · <a href="LICENSE">The Unlicense</a></p>
