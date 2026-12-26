<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — smartphone, sound waves and privacy shield" width="100%"></p>

<p align="center"><sub>Local privacy shield for Android · no root</sub></p>

<h1 align="center">Your conversation is your business.</h1>

<p align="center">See what your microphone picks up, which cell tower your phone trusts, and which permissions sit in the background.<br>Audio, cellular and privacy diagnostics run directly on your device.</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/latest"><img src="https://img.shields.io/badge/Download_Sentinel_0.2.5-APK-006859?style=for-the-badge&logo=android&logoColor=white" alt="Download Sentinel 0.2.5 APK"></a>
  <a href="https://github.com/fghjkl567/sentinel-android/releases/latest"><img src="https://img.shields.io/badge/Offline_Build-Zero_Internet-1E3A5F?style=for-the-badge" alt="Download Offline APK"></a>
  <a href="docs/obtainium.json"><img src="https://img.shields.io/badge/Obtainium-Auto_Updates-4A5568?style=for-the-badge" alt="Obtainium"></a>
</p>

<p align="center">
  <a href="README.md">Русский</a> ·
  <a href="docs/USER_GUIDE.en.md">User Guide</a> ·
  <a href="docs/CHANGELOG.md">What's new in 0.2.5</a> ·
  <a href="docs/README.en.md">All Docs</a> ·
  <a href="LICENSE">The Unlicense</a>
</p>

---

<p align="center">
  <img src="docs/screenshots/home.png" width="250" alt="Overview screen in AMOLED Cobalt theme">
  <img src="docs/screenshots/map.png" width="250" alt="Cell-tower map and suspicious tower filters">
  <img src="docs/screenshots/hacker.png" width="250" alt="Hacker Matrix theme and live protection status">
</p>

<details>
<summary><strong>More screenshots: audio spectrum, triggers, cellular security, journal, modules and 8 themes</strong></summary>

<p align="center">
  <img src="docs/screenshots/acoustic.png" width="240" alt="Live audio spectrum and RMS">
  <img src="docs/screenshots/triggers.png" width="240" alt="Flexible background trigger controls">
  <img src="docs/screenshots/cellular.png" width="240" alt="Local cellular security and ciphering">
</p>
<p align="center">
  <img src="docs/screenshots/journal.png" width="240" alt="Encrypted event journal">
  <img src="docs/screenshots/modules.png" width="240" alt="Toggleable 12-module deck">
  <img src="docs/screenshots/settings.png" width="240" alt="8 color palettes and appearance">
</p>
</details>

## What Sentinel Does for You

<table>
<tr><td width="40%"><img src="docs/assets/readme/audio.svg" alt="Acoustic protection and ultrasonic beacons" width="100%"></td><td>

<sub>Acoustics & Ultrasonic Beacons</sub>
### Hear what hides in the background

Watch a live FFT spectrum and catch ultrasonic beacons while filtering out steady power-supply hum and your phone's own notifications.

The **10-second Room Wizard** calibrates all three noise bands automatically. When a trigger fires, Sentinel alerts you in the notification shade or starts masking noise while keeping raw audio strictly in memory.

</td></tr>
<tr><td>

<sub>Cellular & Zero-Trust</sub>
### Verify cell towers instead of trusting them

**Zero-Trust Wi-Fi** is enabled by default: Sentinel keeps protection strict on every network and tracks suspicious base stations in an encrypted blacklist.

Plot familiar and flagged towers on the map, monitor Dual-SIM and 2G downgrades, and run passive BLE/Wi-Fi audits. In `sentinel-offline`, the `INTERNET` permission is removed from the manifest completely.

</td><td><img src="docs/assets/readme/cellular.svg" alt="Cell-tower map and cellular diagnostics" width="100%"></td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="PIN, Duress Mode and encrypted journal" width="100%"></td><td>

<sub>Privacy & Control</sub>
### Keep every byte under your own key

Event logs, cell blacklists and API keys stay encrypted in `AES-256-GCM` backed by Android Keystore. Add a PIN, optional **Duress Mode** cryptographic erasure, and portable encrypted backups (`.sprofile`, `.skeys`).

Turn off any of the **12 modules** in one tap to release memory and stop background work immediately.

</td></tr>
</table>

## Try It in 60 Seconds

1. **Install the APK** from [Releases](https://github.com/fghjkl567/sentinel-android/releases/latest): `sentinel-0.2.5.apk` (Full) or `sentinel-offline-0.2.5.apk` (Zero-Internet Offline).
2. **Run the 10s Wizard** under *Settings → Profiles & Auto-Protection* so Auto-Profile tunes all three triggers to your room.
3. **Tap Self-Test** right below it to verify ultrasonic beacon detection, hum filtering and OS permissions in one second.

> Official releases share one signing key for safe in-place upgrades without losing your PIN or keys (cert SHA-256: `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`).

## Honest Boundaries

Sentinel operates strictly within normal Android user-app permissions (`Android 6.0+`, API 23–35):
- ultrasonic reach depends on your phone's microphone hardware;
- a single cellular anomaly is a cue to inspect context, never proof of interception;
- background triggers default to non-intrusive `NOTIFY_ONLY` alerts and stay out of your way.

Read the full breakdown: [Threat Model](docs/en/THREAT_MODEL_AND_HARDENING.md) · [Privacy](docs/PRIVACY.en.md).

## Developers & Technical Details

<details>
<summary><strong>Build from source, test suite (535/535) and documentation index</strong></summary>

- **Stack:** Kotlin, Jetpack Compose, pure-Kotlin `:core:model`, JDK 17, Gradle Wrapper 8.9.
- **Verified on `0.2.5`:** `fastCheck` (`535` JVM tests, JaCoCo `98.0%` lines / `87.3%` branches on critical vault/PIN classes, `0` Android Lint errors) + `AndroidKeyStoreIntegrationTest` on AOSP API 23 / 34 / 35.

```bash
./gradlew fastCheck
./gradlew assembleDebug
./gradlew -Psentinel.offline=true assembleDebug
```

| Topic | Document |
|---|---|
| Step-by-step manual | [docs/USER_GUIDE.en.md](docs/USER_GUIDE.en.md) |
| Full release history | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Complete docs hub | [docs/README.en.md](docs/README.en.md) |
| Architecture & code map | [docs/ARCHITECTURE.en.md](docs/ARCHITECTURE.en.md) · [ARCHITECTURE_MAP.md](ARCHITECTURE_MAP.md) |
| Local build & signed release | [docs/DEVELOPMENT.en.md](docs/DEVELOPMENT.en.md) · [docs/RELEASING.en.md](docs/RELEASING.en.md) |

</details>

---

<p align="center">Public domain · <a href="LICENSE">The Unlicense</a></p>
