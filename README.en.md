<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — smartphone, sound waves and privacy shield" width="100%"></p>

<h1 align="center">Your conversation is your business.</h1>

<p align="center"><strong>Sentinel — local-first modular audio, cellular and privacy diagnostics for Android.</strong><br>Inspect what your microphone picks up, review exposed mobile-network metadata and app permissions, and stay in control without root or hidden telemetry.</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/latest"><img src="https://img.shields.io/badge/Release-0.2.5-006859" alt="Release 0.2.5"></a>
  <img src="https://img.shields.io/badge/Android-6.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 6.0+">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Unlicense-blue.svg" alt="The Unlicense"></a>
</p>

<p align="center">
  <a href="README.md">Русский</a> ·
  <a href="#downloads-and-builds">Downloads</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#modules-tailored-to-your-workflow">Modules</a> ·
  <a href="docs/USER_GUIDE.en.md">User Guide</a> ·
  <a href="docs/README.en.md">Documentation</a> ·
  <a href="docs/CHANGELOG.md">Changelog</a> ·
  <a href="docs/en/THREAT_MODEL_AND_HARDENING.md">Threat Model</a>
</p>

**Android 6.0+ (API 23–35) · No root · Zero-Trust Wi-Fi by default · Local-first · `The Unlicense`**

Your phone stays beside you at home, on the road and during private conversations. Sentinel makes its acoustic environment, exposed cellular signals and privacy posture transparent — **without silent audio recording to disk, without trackers and without mandatory Internet access**.

## Highlights in Sentinel 0.2.5

<table>
<tr><td width="46%"><img src="docs/assets/readme/audio.svg" alt="Microphone and frequency spectrum" width="100%"></td><td>

### Acoustics, Ultrasonic Beacons & Masking

- **Live FFT spectrum analyzer:** RMS in dBFS, 3-band ambient noise floor (broadband, `300–2500 Hz`, `17.5–21.5 kHz` HF floor), selectable FFT windows (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`), *Peak Hold* and a color-coded masking waterfall.
- **Background triggers (Ultrasonic, Peak, Bark):** zero-allocation modal carrier PSU/display hum filter immune to single-frame glitches and fade-in ramps, reliable slow-symbol FSK beacon detection, 1-tap room interference ignore rules (`beacon_rules`, ±150 Hz), zero-permission phone-notification filter and OS microphone-silencing alerts (`isClientSilenced` on Android 10+).
- **Auto-Profile & 3-band auto-calibration:** automatic threshold tuning for all three triggers, interactive **10-second Room Calibration Wizard**, toggleable anti-spam auto-lift (`+2..+8 dB` with quiet decay and instant threat reset), built-in **Trigger Self-Test (Dry-Run)** and a 1-tap **Quiet / Enable Shield** notification-shade action.
- **Separate acoustic masking:** white (default for ultrasonic masking), pink and speech-shaped noise plus user audio tracks via Android SAF without copying; all background triggers default to non-intrusive `NOTIFY_ONLY`.

</td></tr>
<tr><td>

### Cellular Security, Zero-Trust & Cell Map

- **Local cellular diagnostics (Dual-SIM):** serving and neighbor cells (including active SIM in slot 2 while on Wi-Fi, without `READ_PHONE_STATE`), cache-age visibility, offline 3GPP channel decoder (`ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN`), **Familiar vs New cell** tracking and ciphering assessment (`A5/0–A5/4` + 3-layer reference).
- **Zero-Trust Wi-Fi & strict Cell Blacklist:** Sentinel trusts no Wi-Fi network by default, keeps strict base-station blacklisting (1 miss) and verifies towers across **Room → BeaconDB → OpenCellID → Unwired Labs** with an encrypted cache and blacklist (`AES-256-GCM`). Offline builds strip network providers and `INTERNET` completely.
- **Map & radio audits:** offline canvas plus OSM/Google/Yandex providers with Safe/Dangerous tower toggles and GeoJSON export, passive BLE tracker & Wi-Fi security audit, and an opt-in local DNS-only VPN inspector with JSON/PCAP export.

</td><td><img src="docs/assets/readme/cellular.svg" alt="Smartphone and cellular towers" width="100%"></td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="Permissions, PIN and encrypted local journal" width="100%"></td><td>

### Privacy, Encryption & Portable Backups

- **`AES-256-GCM` + `AndroidKeyStore` vault:** encrypted local event journal, fail-safe encrypted API-key storage, window capture protection, `allowBackup=false` and `EXTRA_IS_SENSITIVE` clipboard tags (Android 13+).
- **PIN, Duress & Guest Mode:** `PBKDF2-HMAC-SHA256` (310,000 iterations), optional PIN-bound journal key migration, fail-closed **Duress Mode** (cryptographic erasure + offline startup recovery) and optional Guest PIN.
- **Encrypted SAF backups:** export/import API keys (`.skeys`) and custom profiles, Auto-Profile config, hashed Wi-Fi zones and `beacon_rules` (`.sprofile`, PBKDF2-HMAC-SHA256 310k + AES-256-GCM, zero plaintext SSID/MAC).
- **Polished & efficient UX:** 5 tabs, 8 color palettes (`AMOLED Cobalt` default), reorderable and collapsible cards, per-tab search, compact collapsible **Profiles & Auto-Protection** accordion and tab-gated `latestSampleFlow` telemetry.

</td></tr>
</table>

## Downloads and Builds

Signed release APKs are published on [GitHub Releases](https://github.com/fghjkl567/sentinel-android/releases):

| Asset | Purpose |
|---|---|
| **`sentinel-<version>.apk`** | Full build: includes optional online map tiles and BeaconDB / OpenCellID / Unwired Labs tower lookups |
| **`sentinel-offline-<version>.apk`** | Strictly offline build (`-Psentinel.offline=true`): `android.permission.INTERNET` is stripped from the manifest |
| **`SHA256SUMS.txt`** | SHA-256 checksums for integrity verification |

- **Obtainium auto-updates:** import [docs/obtainium.json](docs/obtainium.json) (automatically tracks `sentinel-<version>.apk`).
- **APK signing certificate SHA-256:** consistent across all official releases (`0.1.0`–`0.2.5`):
  `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90` — safe in-place upgrades without losing keys, PIN or settings.

## Modules Tailored to Your Workflow

All available modules are enabled by default (**12/12** in Full builds, **11/11** in Offline builds). Open **Settings → Modules** to toggle off any module in one tap — disabled modules never instantiate ViewModels and release resources immediately.

| Module | Data path | Default | When disabled |
|---|---|---|---|
| **Device profile** | Local | Enabled | Card hidden; background inspection is not started |
| **Acoustic (microphone)** | Local, in memory | Enabled | Immediately stops `AudioRecord` / Mic Hold and clears spectrum state |
| **Audio masking** | Local, speaker | Enabled | Immediately stops `AudioTrack` / SAF tracks and releases audio focus |
| **Background triggers** | Local, in memory | Enabled | Stops Ultrasonic, Peak and Bark detectors |
| **Cellular, Room & Blacklist** | Local + tower verification | Enabled | Cancels cell reads/checks and clears snapshots |
| **OpenCellID lookup** | Network (optional) | Enabled (stripped in `offline`) | Cancels lookups and clears session cache; local cells stay intact |
| **Device hygiene & audio** | Local, 0 extra perms | Enabled | Card hidden and clears audit snapshot |
| **Radio perimeter** | Local, 0 extra perms | Enabled | Card hidden and clears private-meeting checklist |
| **BLE & Wi-Fi audit** | Local, passive | Enabled | Card hidden and clears passive wireless snapshot |
| **App permission audit** | Local | Enabled | Card hidden and clears permission-combination results |
| **Map & geo layer** | Offline canvas + OSM/Google/Yandex | Enabled | Clears current fix and map layer |
| **Network & DNS diagnostics** | Local + opt-in DNS VPN | Enabled | Stops local DNS VPN and clears metadata log |
| **Privacy core, PIN & journal** | Mandatory core | Always on | Cannot be disabled (app lock, quotas, AES-256-GCM journal and capture protection) |

```mermaid
flowchart LR
    Host["MainActivity · LockSession · 5 Tabs"]
    Host --> Svc["SentinelMonitorService · latestSampleFlow"]
    Host --> Mod["ModuleConfigStore · 12/12 (11/11 offline)"]
    Mod -. lazy .-> A["Acoustic · FFT · 3-Band Calib · Triggers · Masking"]
    Mod -. lazy .-> C["Cellular · Room · Zero-Trust · Blacklist · Map"]
    Mod -. lazy .-> N["BLE/Wi-Fi · Hygiene · Radio Perimeter · DNS VPN"]
    Host --> Core["Privacy · AppLockStore · AES-256-GCM Vault · .skeys/.sprofile"]
```

## Screenshots

Android 14 (clean AOSP emulator, `1080×2280`, zero personal data) captured with a temporary demo build; official releases always keep screen-capture protection enabled.

<p align="center">
  <img src="docs/screenshots/home.png" width="260" alt="Overview screen in AMOLED Cobalt theme">
  <img src="docs/screenshots/map.png" width="260" alt="Network tab: cell-tower map and safe/suspicious tower filters">
  <img src="docs/screenshots/hacker.png" width="260" alt="Overview screen in Hacker Matrix theme">
</p>

<details open>
<summary><strong>Plain-language “?” help dialog · 8 WCAG-AA themes & appearance</strong></summary>

<p>
  <img src="docs/screenshots/help.png" width="320" alt="Built-in plain-language help dialog">
  <img src="docs/screenshots/settings.png" width="320" alt="Appearance settings and 8 color palettes">
</p>
</details>

<details>
<summary><strong>Acoustic diagnostics · Triggers with flexible sliders (Fixed / Range / ∞)</strong></summary>

<p>
  <img src="docs/screenshots/acoustic.png" width="320" alt="Audio tab: live spectrum, RMS and opt-in mic hold">
  <img src="docs/screenshots/triggers.png" width="320" alt="Ultrasonic trigger with flexible cooldown sliders and alert toggles">
</p>
</details>

<details>
<summary><strong>Local cellular security · Encrypted journal with strict type filters</strong></summary>

<p>
  <img src="docs/screenshots/cellular.png" width="320" alt="Local cellular security and cipher status">
  <img src="docs/screenshots/journal.png" width="320" alt="AES-256-GCM encrypted journal with category filters">
</p>
</details>

<details>
<summary><strong>Modules (12/12) & card ordering · Permission audit & privacy</strong></summary>

<p>
  <img src="docs/screenshots/modules.png" width="260" alt="Diagnostic modules, frequency region and per-tab card ordering">
  <img src="docs/screenshots/hygiene.png" width="260" alt="Offline permission-combination app audit">
  <img src="docs/screenshots/privacy.png" width="260" alt="Sentinel permission check and PIN protection">
</p>
</details>

## Privacy and Honest Boundaries

- **Strictly in-memory audio:** raw PCM samples are never written to disk or transmitted.
- **No telemetry or excess permissions:** avoids unnecessary permissions (`READ_PHONE_STATE`, `SEND_SMS`, `READ_CONTACTS`, `VIBRATE`); `sentinel-offline-*.apk` strips `INTERNET` completely.
- **Zero-PII Wi-Fi zones:** optional trusted Wi-Fi tags store only a local SHA-256 fingerprint — never plaintext SSID or BSSID.
- **Honest physical limits:** a high sample rate does not guarantee ultrasonic microphone sensitivity, and a single cellular anomaly is a signal to check context rather than cryptographic proof of an IMSI-catcher. See [Privacy](docs/PRIVACY.en.md) and [Threat Model](docs/en/THREAT_MODEL_AND_HARDENING.md).

## Compatibility and Build

- **Baseline:** Android 6.0+ (`minSdk 23`, `targetSdk 35`), Kotlin, Jetpack Compose, pure-Kotlin `:core:model`, JDK 17, Gradle Wrapper 8.9 (SHA-256 verified).
- **Quality gate (`0.2.5`):** `fastCheck` (`535` JVM unit tests: `:core:model:test` `172/172` + `:app:testDebugUnitTest` `363/363`, JaCoCo `98.0%` lines / `87.3%` branches on critical vault/PIN classes, Android Lint `0` errors) plus `AndroidKeyStoreIntegrationTest` on AOSP API 23 / 34 / 35.

```bash
# Fast quality gate (unit tests + JaCoCo >= 80%/80% + Android Lint)
./gradlew fastCheck

# Build Debug / Offline APK
./gradlew assembleDebug
./gradlew -Psentinel.offline=true assembleDebug
```

## Documentation

| Area | Link | What it covers |
|---|---|---|
| Getting started | [User guide](docs/USER_GUIDE.en.md) | First launch, Auto-Profile, 3-band calibration, cellular, PIN and backups |
| Releases | [Changelog](docs/CHANGELOG.md) | Release history from `0.1.0` to `0.2.5` |
| Index | [Documentation hub](docs/README.en.md) | Complete index for users and developers |
| Architecture | [Architecture](docs/ARCHITECTURE.en.md) · [Code map](ARCHITECTURE_MAP.md) | Components, modules, data flows and ADRs |
| Security | [Privacy](docs/PRIVACY.en.md) · [Threat model](docs/en/THREAT_MODEL_AND_HARDENING.md) | Permissions, encryption, Zero-Trust and honest boundaries |
| Build & release | [Development](docs/DEVELOPMENT.en.md) · [Signed release](docs/RELEASING.en.md) | Local testbench, verification and APK publishing |

## License

This project is released into the public domain under **[The Unlicense](LICENSE)** (SPDX: `Unlicense`). Third-party datasets (such as OpenCellID under CC BY-SA 4.0 and OpenStreetMap under ODbL) retain their respective licenses and attribution requirements.
