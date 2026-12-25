<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — smartphone, sound waves and privacy shield" width="100%"></p>

<h1 align="center">Your conversation is your business.</h1>

<p align="center"><strong>Sentinel (Skewy) — local-first modular audio, cellular and privacy diagnostics for Android.</strong><br>Inspect what your microphone picks up, review exposed mobile-network metadata and app permissions, and toggle off modules you do not need in one tap.</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml"><img src="https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml/badge.svg" alt="Android CI"></a>
  <img src="https://img.shields.io/badge/Android-6.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 6.0+">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin Compose">
  <img src="https://img.shields.io/badge/0.3.5-Modular%20Diagnostics-006859" alt="0.3.5 Modular Diagnostics">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Unlicense-blue.svg" alt="The Unlicense"></a>
</p>

<p align="center">
  <a href="README.md">Русский</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#modules-tailored-to-your-workflow">Modules</a> ·
  <a href="docs/README.en.md">Documentation</a> ·
  <a href="docs/en/THREAT_MODEL_AND_HARDENING.md">Threat Model</a> ·
  <a href="docs/ROADMAP.en.md">Roadmap</a> ·
  <a href="docs/INTERNAL_TEST.md">Closed testing</a>
</p>

**Android 6.0+ (API 23) · No root · Local by default · `FLAG_SECURE`**

Your phone stays beside you at home, on the road and during private conversations. Sentinel makes its acoustic environment and exposed cellular signals transparent **without silent recording, background tracking or mandatory Internet access**.

## Look beyond ordinary system settings

<table>
<tr><td width="46%"><img src="docs/assets/readme/audio.svg" alt="Microphone and illustrative frequency spectrum" width="100%"></td><td>

### Hear more clearly

Curious about an unfamiliar hum or what your microphone captures? Watch live RMS level in dBFS, Nyquist-bounded FFT bands, adjustable room noise-floor calibration (3–30 s), selectable FFT windows (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`), *Peak Hold*, ultrasonic beacon inspection (≥ 17.5 kHz with quiet *pitch-down* audible preview), and the guided **Room Check** wizard. A peak on the chart is an observation, not proof of eavesdropping.

**Today:** explicit user-started capture, separate mutually exclusive acoustic masking (white/pink/speech-shaped noise with zero ultrasound), opt-in microphone hold with honest Android 10+ concurrent-capture status, and strictly in-memory processing with no audio files written to disk.

</td></tr>
<tr><td>

### Understand your mobile network

As you move, your phone switches cells. Inspect a local serving/neighbor cell snapshot, Android cache age, RAT-aware change indicators, **Familiar vs New cell** classification with multi-observation confidence, and air-interface cipher status. An unusual indicator is a prompt to check context, not forensic proof of an IMSI-catcher.

**Today:** local cellular diagnostics, an offline 3GPP channel decoder (`ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN`), a ~240 MCC global catalog, `0.26` mobile-network ciphering assessment (`A5/0–A5/4` + 3-layer reference), automatic per-base-station verification across **Room → BeaconDB → OpenCellID → Unwired Labs** with per-provider switches, and a **configurable Cell Blacklist** + Trusted allowlist (network providers are completely stripped in `-Psentinel.offline=true` builds).

</td><td><img src="docs/assets/readme/cellular.svg" alt="Phone and illustrative cell towers" width="100%"></td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="App permissions, PIN protection and encrypted local journal" width="100%"></td><td>

### Stay in control of your privacy

Review Sentinel's own declared permissions, Device Hygiene & audio-route audit, Private Meeting radio-perimeter checklist, and passive BLE tracker & Wi-Fi security audit. Concise diagnostic events stay in an encrypted local AES-256-GCM journal.

**Today:** configurable auto-lock, Emergency Lock, optional PIN + Android Keystore journal migration, optional **Duress Mode** (cryptographic erasure + offline startup recovery) and **Guest Mode**, encrypted on-device storage for API keys and the Cell Blacklist (`AES-256-GCM`), SAF redacted report export, Android 13+ `EXTRA_IS_SENSITIVE` clipboard copy, and user-adjustable optional storage & retention limits.

</td></tr>
</table>

*Illustrations explain feature concepts. See [Screenshots](#screenshots) for the actual Android interface.*

## Modules tailored to your workflow

All available diagnostic modules are enabled by default (**12/12** in standard builds, **11/11** in strictly offline `-Psentinel.offline=true` builds). Open **Settings → Modules** (with **Enable all / Disable all**) to turn off what you do not need in one tap — disabled modules never instantiate ViewModels and release resources immediately. Every tile and card includes a plain-language **`?`** help badge, and card order is customizable per tab.

| Module | Data path | Default | When disabled |
|---|---|---|---|
| **Device profile** | Local | Enabled | Card hidden; background inspection is not started |
| **Acoustic (microphone)** | Local, in memory | Enabled | Immediately stops `AudioRecord` / Mic Hold and clears spectrum state |
| **Audio masking** | Local, speaker | Enabled | Immediately stops `AudioTrack` / SAF tracks and releases audio focus |
| **Cellular, Room & Blacklist** | Local + per-BS verification | Enabled | Cancels cell reads/checks, clears observations and disables OpenCellID |
| **OpenCellID lookup** | Network (auto / manual) | Enabled (hidden in `offline`) | Cancels lookup, clears session cache; local cells stay intact |
| **Device hygiene & audio** | Local, 0 extra perms | Enabled | Card hidden and clears audit snapshot |
| **Radio perimeter** | Local, 0 extra perms | Enabled | Card hidden and clears private-meeting checklist |
| **BLE & Wi-Fi audit** | Local, passive | Enabled | Card hidden and clears passive wireless snapshot |
| **Map & geo layer** | Offline canvas + OSM/Google/Yandex | Enabled | Clears current fix & session key; supports Safe/Dangerous tower toggles |
| **Network & DNS diagnostics** | Local + opt-in DNS VPN | Enabled | Stops local DNS VPN and clears metadata log (JSON/PCAP SAF export) |
| **Privacy, PIN & journal** | Mandatory core | Always on | Cannot be disabled (`FLAG_SECURE`, lock, adjustable limits and audit remain active) |

```mermaid
flowchart LR
    Host["MainActivity · FLAG_SECURE · LockSession"]
    Host --> Mod["ModuleConfigStore · 12/12 (11/11 offline)"]
    Mod -. lazy .-> P["Profile"]
    Mod -. lazy .-> A["Acoustic · FFT · Mic Hold · Room Check"]
    Mod -. lazy .-> M["Audio Masking · Noise + SAF tracks"]
    Mod -. lazy .-> C["Cellular · Room · Baseline · Timeline"]
    C -. opt-in .-> O["OpenCellID / BeaconDB / Unwired Labs"]
    Mod -. lazy .-> G["Map Layer · Safe/Alert Towers · OSM/Google/Yandex"]
    Mod -. lazy .-> N["Network & DNS · Opt-in VPN · JSON/PCAP"]
    Mod -. lazy .-> H["Hygiene · Radio Perimeter · BLE/Wi-Fi"]
    Host --> Core["Privacy · AppLockStore · Adjustable Limits · AES-256-GCM Journal"]
```

For the full component map and future Gradle module split (`:core:model`, `:core:vault`, `:core:ui`, `:feature:*`), see [architecture](docs/ARCHITECTURE.en.md), [architecture map](ARCHITECTURE_MAP.md) and [ADR-09](docs/ARCHITECTURE_DECISIONS.en.md).

## Screenshots

Android 14 (clean AOSP emulator, `1080×2280`, zero personal data) captured with a temporary demo build; regular builds always enforce `FLAG_SECURE`.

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
<summary><strong>Modules (12/12) & card ordering · Spyware permission audit & privacy</strong></summary>

<p>
  <img src="docs/screenshots/modules.png" width="260" alt="Diagnostic modules, frequency region and per-tab card ordering">
  <img src="docs/screenshots/hygiene.png" width="260" alt="Offline spyware permission-combination app audit">
  <img src="docs/screenshots/privacy.png" width="260" alt="Sentinel permission check, Android Privacy Dashboard and PIN protection">
</p>
</details>

## Try it in three steps

1. **Build your own module deck.** Stay in **Overview** for a clean summary or switch to **Detailed** for engineering controls (FFT windows, ultrasonic band, adjustable cache limits). Toggle off unneeded cards in one tap via **Modules: 10/10** (`9/9` in `offline`).
2. **Inspect audio and radio signals on demand.** Microphone diagnostics, local cell snapshots, passive BLE/Wi-Fi audits, the cell-tower map (with Safe/Dangerous filters) and the opt-in DNS inspector run only when you tap — zero silent background tracking.
3. **Lock down local artifacts.** Configure a PIN, auto-lock, PIN + Android Keystore journal encryption and export redacted reports, spectrogram snapshots, GeoJSON or PCAP through Android SAF or an `EXTRA_IS_SENSITIVE` clipboard.

## What comes next

**From passive observation to full device-privacy control.**

<p align="center"><img src="docs/assets/readme/acoustic-journey.svg" alt="From live acoustic observation to separate masking and modular privacy" width="100%"></p>

- **Shipped & consolidated in `stabilization/diagnostics` (`0.3.5`):** 10 toggleable modules with lazy ViewModels, pure-Kotlin `:core:model`, offline-first hybrid cell verification (Room → BeaconDB → Unwired Labs + SAF CSV), cell-tower map with Safe/Dangerous toggles, opt-in local DNS VPN (JSON/PCAP), audio masking + SAF tracks, engineering FFT/ultrasonic tools, optional user-adjustable storage limits and `The Unlicense`.
- **Next (`0.4` & release):** physical-device acceptance (real modems, microphones, BLE/Wi-Fi hardware, TEE/StrongBox), full Duress Mode hardware review (remains disabled until hardware-verified) and the first signed production release.

## Privacy and honest boundaries

- Microphone capture is strictly user-initiated; raw PCM frames remain in memory and are not persisted.
- External OpenCellID lookups require explicit action, block HTTP redirects, never store the API key and can be hidden completely in **Modules**.
- Sentinel never intercepts calls, SMS or other subscribers' traffic, and does not inventory installed third-party packages.
- **Honest limits:** a high sample rate does not prove ultrasonic microphone sensitivity, and a single cellular anomaly does not prove an IMSI-catcher. See [the privacy model](docs/PRIVACY.en.md).

## Compatibility and build

- **Baseline:** Android 6.0+ (API 23), `compileSdk`/`targetSdk` 35, Kotlin, Jetpack Compose, JDK 17.
- **Build:** Gradle Wrapper 8.9 with distribution SHA-256 validation.
- **Fast quality gate** (JVM unit tests + JaCoCo >= 80% on critical vault/PIN modules + Android Lint):

```bash
./gradlew fastCheck assembleDebug
# Strictly offline build with INTERNET permission stripped from the manifest:
./gradlew -Psentinel.offline=true assembleDebug
```

CI debug APKs are test artifacts, not signed production releases. The active codebase lives on `main`.

## Documentation

| Area | Link | What it covers |
|---|---|---|
| Getting started | [User guide](docs/USER_GUIDE.en.md) | First launch, modules, measurements, PIN and journal |
| Index | [Documentation hub](docs/README.en.md) | Audience-oriented map for users, QA and developers |
| Architecture | [Architecture](docs/ARCHITECTURE.en.md) · [Code map](ARCHITECTURE_MAP.md) | Components, data flows and target modularity |
| Decisions | [ADR register](docs/ARCHITECTURE_DECISIONS.en.md) | Baseline invariants and ADR-09 on modularity |
| Plan | [Roadmap](docs/ROADMAP.en.md) | Progress across `0.1`–`0.45` and milestone `0.3.1` |
| Security | [Privacy](docs/PRIVACY.en.md) · [PIN security](docs/APP_LOCK_SECURITY.en.md) | Permissions, threat model and crypto boundaries |
| Verification | [QA checkpoint](docs/QA_CHECKPOINT.md) · [Closed testing](docs/INTERNAL_TEST.md) | Current emulator verification and QA instructions |

## License

This project is released into the public domain under **[The Unlicense](LICENSE)** (SPDX: `Unlicense`). Third-party datasets (such as OpenCellID under CC BY-SA 4.0 and OpenStreetMap under ODbL) retain their respective licenses and attribution requirements.
