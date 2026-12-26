<p align="center">
  <a href="README.md">🇷🇺 Русский</a> | 🇬🇧 <strong>English</strong>
</p>

<p align="center">
  <img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — smartphone, acoustic waves, and privacy shield" width="100%">
</p>

<h1 align="center">Sentinel</h1>

<p align="center">
  <strong>Know what your phone hears, which cell tower it trusts, and when another app claims your mic.</strong>
</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/tag/v0.2.6"><img src="https://img.shields.io/badge/Release-v0.2.6-006859?style=flat-square" alt="Release v0.2.6"></a>
  <img src="https://img.shields.io/badge/Android-6.0%2B%20(API%2023--35)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 6.0+ (API 23-35)">
  <img src="https://img.shields.io/badge/Kotlin-2.4%20%C2%B7%20Compose%20M3-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4 and Jetpack Compose Material 3">
  <img src="https://img.shields.io/badge/Tests-541%20JVM%20%C2%B7%2098%25%20Vault%20JaCoCo-1E3A5F?style=flat-square" alt="541 JVM tests and 98% vault coverage">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-The%20Unlicense-4A5568?style=flat-square" alt="License: The Unlicense"></a>
</p>

<p align="center">
  Sentinel turns your Android phone into a local-first acoustic, cellular, and privacy radar. It spots hidden ultrasonic beacons, flags unexpected 2G downgrades, and alerts you when another app silences your microphone directly on your device without root access. For air-gapped use, the dedicated Offline APK strips <code>android.permission.INTERNET</code> out of the manifest at build time.
</p>

<p align="center">
  <a href="#get-started">Download APK</a> ·
  <a href="docs/USER_GUIDE.en.md">User Guide</a> ·
  <a href="docs/CHANGELOG.md">Changelog</a> ·
  <a href="docs/README.en.md">All Docs</a>
</p>

---

## Visual Showcase

| Overview & Live Posture | Smart Ultrasonic Triggers | 8 Material 3 Themes |
| :---: | :---: | :---: |
| <img src="docs/screenshots/en/home.png" width="250" alt="Sentinel Overview screen in AMOLED Cobalt"> | <img src="docs/screenshots/en/triggers.png" width="250" alt="Ultrasonic beacon trigger and cooldown controls"> | <img src="docs/screenshots/en/hacker.png" width="250" alt="Sentinel Hacker Matrix theme"> |
| Audio, cell tower, and permission health in one glance, with collapsible cards you can reorder. | Catches 17.5–21.5 kHz beacons while skipping notification chimes and steady charger hum. | Switch between 8 built-in palettes, from true-black AMOLED Cobalt to Hacker Matrix. |

<details>
<summary><strong>Peek at 6 more screens: live spectrum, cellular security, tower map, vault journal, modules, and settings</strong></summary>

<br>

| Live Spectrum & Waterfall | Cellular Diagnostics | Cell Tower Map |
| :---: | :---: | :---: |
| <img src="docs/screenshots/en/acoustic.png" width="240" alt="Live audio spectrum and RMS"> | <img src="docs/screenshots/en/cellular.png" width="240" alt="Local cellular security and ciphering"> | <img src="docs/screenshots/en/map.png" width="240" alt="Cell-tower map"> |
| Real-time RMS and FFT bands bounded strictly by your microphone's Nyquist limit. | Dual-SIM 2G/3G downgrade checks, 3GPP channel decoding, and familiar-tower baselines. | Plot observed base stations on OSM, Google, Yandex, or an offline Canvas. |

| Encrypted Event Journal | 12-Module Control Deck | Appearance & Palettes |
| :---: | :---: | :---: |
| <img src="docs/screenshots/en/journal.png" width="240" alt="Encrypted event journal"> | <img src="docs/screenshots/en/modules.png" width="240" alt="Toggleable 12-module deck"> | <img src="docs/screenshots/en/settings.png" width="240" alt="8 color palettes and appearance"> |
| Local AES-256-GCM timeline with redacted SAF exports and sensitive clipboard flags. | Flip any module off in one tap to halt background work and free its memory. | System, Light, or Dark mode paired with 8 high-contrast Material 3 themes. |

</details>

---

## Why You'll Love It

<table>
<tr><td width="36%"><img src="docs/assets/readme/audio.svg" alt="Ultrasonic beacon radar and acoustic masking" width="100%"></td><td>

### 🔊 Ultrasonic Radar That Ignores Household Noise
Generic sound meters cry wolf every time a phone charger hums or a text chimes. Sentinel runs a 10-second 3-band room calibration, tracks carrier stability across `17.5–21.5 kHz`, and filters out steady power-supply hum alongside Android's own playback. Raw microphone audio stays strictly in RAM and never touches storage. When you want active acoustic cover, one tap starts locally generated white, pink, or speech-shaped masking noise (or mixes your own tracks through Android SAF).

</td></tr>
<tr><td>

### 📡 Zero-Trust Cellular Watch & Offline Tower Map
Your phone should never relax its guard just because Wi-Fi connected. Sentinel enforces **Zero-Trust Wi-Fi** by default, flags sudden 5G/4G-to-2G downgrades on single and Dual-SIM handsets, and decodes `ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN` channels across ~240 countries offline. Every serving tower is checked against your local Room SQLite cache and encrypted blacklist, with optional opt-in verification via BeaconDB, Unwired Labs, or OpenCellID.

</td><td width="36%"><img src="docs/assets/readme/cellular.svg" alt="Cell-tower map and local cellular security" width="100%"></td></tr>
<tr><td width="36%"><img src="docs/assets/readme/privacy.svg" alt="AES-256-GCM vault, PIN lock, and Duress Mode" width="100%"></td><td>

### 🔐 Crash-Safe Encrypted Vault, PIN & Duress Mode
Your logs and provider API keys stay sealed with `AES-256-GCM` and a random 256-bit key wrapped by `PBKDF2-HMAC-SHA-256` (310,000 iterations) plus an Android Keystore HMAC pepper. Hit **Emergency Lock** to clear in-memory snapshots immediately, configure a restricted **Guest PIN**, or arm an irreversible cryptographic-erasure **Duress PIN** for high-risk travel. You can even disguise the launcher icon as *Equalizer*, *Notes*, or *Calculator*, and move your setup between phones with encrypted `.sprofile` / `.skeys` backups.

</td></tr>
</table>

- **🎙️ Live Mic-Hijack & Radio-Perimeter Watch:** Get an instant alert on Android 10+ when another app silences your microphone (`isClientSilenced`), audit external audio inputs, spot unknown BLE trackers nearby, inspect Wi-Fi encryption and duplicate SSIDs, and verify FSK beacon detection in one second with the built-in **Self-Test**.
- **🧩 12 Toggleable Modules & a True Offline Build:** Only the tools you enable ever run. Turning off any module stops its background work and clears its memory right away. Want provable network isolation? Install `sentinel-offline-0.2.6.apk`, compiled without `android.permission.INTERNET`.
- **🔕 Quiet by Default, Honest About Limits:** Background triggers default to calm `NOTIFY_ONLY` alerts and never steal focus from your screen. Sentinel also states its boundaries clearly: ultrasonic sensitivity depends on your handset's microphone, and a single cellular anomaly is a cue to inspect your surroundings rather than proof of interception.

---

## Get Started

**Requires Android 6.0+ (API 23–35).** Runs locally without root access and ships with zero trackers or Google Play Services dependencies.

<p align="left">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.6/sentinel-0.2.6.apk"><img src="https://img.shields.io/badge/Download_Full_APK-sentinel--0.2.6.apk-006859?style=for-the-badge&logo=android&logoColor=white" alt="Download sentinel-0.2.6.apk"></a>
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.6/sentinel-offline-0.2.6.apk"><img src="https://img.shields.io/badge/Download_Offline_APK-Zero_Internet-1E3A5F?style=for-the-badge&logo=android&logoColor=white" alt="Download sentinel-offline-0.2.6.apk"></a>
  <a href="docs/obtainium.json"><img src="https://img.shields.io/badge/Obtainium-Auto_Updates-4A5568?style=for-the-badge" alt="Obtainium config"></a>
</p>

### Distribution Channels
- **GitHub Releases (Primary):** Direct signed APKs and `SHA256SUMS.txt` on the [Releases page](https://github.com/fghjkl567/sentinel-android/releases/tag/v0.2.6).
- **Obtainium:** Import [docs/obtainium.json](docs/obtainium.json) for automatic signed updates straight from GitHub.
- **F-Droid / IzzyOnDroid:** Fastlane metadata and reproducible offline build commands are ready in [docs/DISTRIBUTION.md](docs/DISTRIBUTION.md); repository inclusion is on the roadmap. *(Sentinel is intentionally not published on Google Play.)*

### Test It in 60 Seconds
1. **Install the APK** (`sentinel-0.2.6.apk` or `sentinel-offline-0.2.6.apk`) and optionally verify its hash against `SHA256SUMS.txt`.
2. **Tap "10s Wizard"** inside *Settings → Profiles & Auto-Protection* to tune trigger thresholds to your current room.
3. **Tap "Self-Test"** right underneath to watch FSK ultrasonic detection, PSU hum rejection, and OS permission checks pass in one second.

> **Consistent release signing:** Every official APK is signed with the same certificate so updates install in-place without wiping your PIN, vault, or API keys.
> Signing certificate SHA-256: `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`

---

## Under the Hood

Sentinel is structured as a lean, two-module Kotlin project built for auditability and fast verification:

| Layer | Implementation |
|---|---|
| **Pure Domain & DSP (`:core:model`)** | Zero `android.*` dependencies. Allocation-free PCM/FFT spectrum analysis (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`), ultrasonic beacon engine, 3GPP channel decoder, ~240-country ITU-T E.212 MCC catalog, and cellular/BLE/Wi-Fi/hygiene evaluators. |
| **Android App (`:app`)** | Kotlin `2.4.21`, Jetpack Compose (`compose-bom:2024.12.01`, Material 3), `minSdk 23` / `targetSdk 35`, manual DI with lazy ViewModel creation (`LazyModelHandle`), `kotlinx-coroutines-android:1.9.0`. |
| **Storage & Opt-In Network** | Room `2.8.5` indexed SQLite cell-tower cache, Retrofit `3.0.0` (strictly opt-in BeaconDB → Unwired Labs fallback, HTTP redirects disabled), `allowBackup="false"`, and `data_extraction_rules.xml` excluding cloud/device transfers. |
| **Vault Cryptography** | `AndroidKeyStore` (`AES-256-GCM` + non-exportable HMAC pepper), `PBKDF2-HMAC-SHA-256` (310k iterations), crash-safe `AtomicFile` migration manifests (`v2`/`v3`), and fail-closed `VaultDestructionMarker`. |
| **Automated Quality Gates** | `541` JVM unit tests (`JUnit 4`, `MockK 1.14.13`, `Robolectric 4.14.1` API 34), JaCoCo `98.0%` line / `87.2%` branch coverage on the 8 critical vault/PIN classes (enforced `>= 80%`), `0` Android Lint errors, and `AndroidKeyStoreIntegrationTest` verified on AOSP API 23, 34, and 35. |

### Build Locally

Requires **JDK 17** and Android SDK Platform 35 (Build Tools 34.0.0). The repo includes Gradle Wrapper `8.9`.

```bash
git clone https://github.com/fghjkl567/sentinel-android.git
cd sentinel-android

# Run all 541 JVM tests, JaCoCo coverage gate, and Android Lint
./gradlew fastCheck

# Build the Full debug APK
./gradlew assembleDebug

# Build the Zero-Internet Offline debug APK (strips INTERNET permission)
./gradlew -Psentinel.offline=true assembleDebug
```

<details>
<summary><strong>Deep-Dive Documentation Index</strong></summary>

| Topic | Document |
|---|---|
| Full user guide | [docs/USER_GUIDE.en.md](docs/USER_GUIDE.en.md) |
| Release history (`0.1.0`–`0.2.6`) | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Architecture & file map | [docs/ARCHITECTURE.en.md](docs/ARCHITECTURE.en.md) · [ARCHITECTURE_MAP.md](ARCHITECTURE_MAP.md) |
| Threat model & privacy policy | [docs/en/THREAT_MODEL_AND_HARDENING.md](docs/en/THREAT_MODEL_AND_HARDENING.md) · [docs/PRIVACY.en.md](docs/PRIVACY.en.md) |
| Local CI, emulators & signed releases | [docs/DEVELOPMENT.en.md](docs/DEVELOPMENT.en.md) · [docs/RELEASING.en.md](docs/RELEASING.en.md) |
| Complete documentation hub | [docs/README.en.md](docs/README.en.md) |

</details>

---

## Roadmap

- [x] Real-time FFT waterfall, `17.5–21.5 kHz` ultrasonic beacon detector, 10s 3-band room calibration, PSU hum and Android playback filters, and acoustic masking
- [x] Zero-Trust Wi-Fi default, Dual-SIM 2G/3G downgrade heuristics, offline 3GPP channel decoder (~240 MCCs), Room tower cache, encrypted blacklist, and multi-provider map
- [x] Android 10+ mic-hijack detection (`isClientSilenced`), external audio-input audit, passive BLE tracker and Wi-Fi inspector, and 1-second Self-Test
- [x] Crash-safe `AES-256-GCM` PIN-wrapped vault, Emergency Lock, Guest PIN, irreversible Duress Mode, encrypted `.sprofile`/`.skeys` backups, and `AndroidKeyStore` verification on AOSP API 23 / 34 / 35
- [x] 12 toggleable modules, 8 Material 3 palettes, Obtainium auto-updates, and Zero-Internet Offline APK build
- [ ] Physical Android 6.0 device validation (real microphone capture and hardware Keystore behavior)
- [ ] Spoken TalkBack accessibility walkthrough on physical hardware
- [ ] Extended acceptance test matrix on Google APIs emulator images
- [ ] F-Droid / IzzyOnDroid repository submission (Fastlane metadata and reproducible builds ready)
- [x] Fresh bilingual `0.2.5` UI screenshot set

---

## Contributing & Support

Found an odd modem quirk on your phone, spotted a UI edge case, or have an idea for a new check? Issues, pull requests, and real-world feedback are always welcome.

- **Bug reports & security disclosures:** Check [docs/REPORTING.en.md](docs/REPORTING.en.md) before posting so sensitive details (real PINs, API keys, Cell IDs, or coordinates) stay out of public logs.
- **Want to hack on the code?** Run `./gradlew fastCheck` before opening a PR to keep all 541 unit tests, Lint checks, and the 80%+ vault JaCoCo gate green.
- **Like what Sentinel stands for?** Leave a ⭐️ on GitHub so more people looking for transparent, local-first Android privacy tools can find it.

---

<p align="center">
  Released into the public domain under <a href="LICENSE">The Unlicense</a>.
</p>
