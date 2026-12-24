# Acoustic protection, beacon rules and physical limits

[Русский](ACOUSTIC_PROTECTION_REFERENCE.md) · [Architecture](ARCHITECTURE.en.md) · [Roadmap](ROADMAP.en.md) · [ADRs](ARCHITECTURE_DECISIONS.en.md)

This reference summarizes software and hardware approaches to acoustic privacy and ultrasonic beacon detection, and defines the clean-room rules Sentinel adopts in its own implementation (without copying third-party GPL code and without unsupported claims).

## 1. Ultrasonic beacon rule model (reference: FH St. Pölten / SoniControl)

The open academic project SoniControl (`at.ac.fhstp.sonicontrol`) established a practical "acoustic firewall" model against hidden high-frequency data-over-audio beacons (`17.5–20+ kHz`). Sentinel adapts these concepts as a clean-room domain rule engine in `:core:model`:

| Rule / mechanism | Behavior in Sentinel | Mandatory boundary |
|---|---|---|
| **High-band isolation (`>= 17.5 kHz`)** | Beacon detection evaluates only high-frequency FFT bins and discards the speech band. | Sensitivity depends on handset microphone hardware; raw PCM is never written to disk. |
| **`ASK` (default)** | On a persistent narrowband peak with high SNR, display frequency and duration and let the user choose an action. | A single tone may come from a power supply or display rather than a tracking beacon. |
| **`NOTIFY_LOG`** | Record concise metadata (time, frequency, duration) to the encrypted local journal. | No raw audio persistence. |
| **`IGNORE` / allowlist** | Suppress repeated alerts for a known benign local source (such as a monitor or charger). | Stored and managed locally by the user. |
| **`LOCATION_SCOPED` (opt-in)** | Scope `IGNORE` or `NOTIFY` rules to a specific place when the map layer is enabled (`0.35`). | Location is requested only after explicit consent. |
| **Opt-in background monitoring (FGS)** | Disabled by default. When explicitly enabled, runs as a `ForegroundService` with a persistent notification and an inline **Stop** action. | Never runs silent background listening without a visible OS notification. |
| **Opt-in beacon counter-noise** | Disabled by default. Audible masking (`M17–M20`) and an experimental high-frequency mode require explicit acknowledgement of a safety notice. | Phone speakers attenuate >16–18 kHz heavily; requires output-level bounds, instant Stop and hearing/child/pet warnings (`ADR-04`). |
| **Audible preview (pitch-down)** | On explicit user request, shifts the `>= 17.5 kHz` band into the audible range (`~1–3 kHz`) so digital FSK chirps can be distinguished from steady electronics whine by ear. | Operates in memory strictly on the high-frequency band without speech content. |

## 2. Software approaches and Sentinel scope

| Area | Open references | Sentinel implementation plan | Non-root Android boundary |
|---|---|---|---|
| **Spectrum analysis** | Spectroid, SpectralPro | Engineering FFT mode (1024/2048/4096), *Peak Hold*, 5-second room noise-floor calibration (`+dB`), 50/60 Hz regional mains marker. | Not a substitute for calibrated laboratory acoustics. |
| **Speech masking** | Noice, noise generators | White, pink, brown and speech-shaped noise ("café/babble" profile), mixed with user SAF tracks. | Reduces room intelligibility but cannot guarantee defeat of directional microphones or AI denoising. |
| **Microphone hold** | PilferShush Jammer | Optional auxiliary hold mode paired with `AudioManager.activeRecordingConfigurations` (API 24+). | Android 10+ allows concurrent capture and prioritizes system/telephony apps. |
| **Sensor auditing** | Vigilante, Access Dots | Audits `activeRecordingConfigurations`, `AudioDeviceInfo` (including external USB-C/3.5 mm jack / `Mic-Lock` presence) and links to Android 12+ system sensor toggles. | Without root or Accessibility hacks, Android does not disclose which third-party app is recording. |
| **Passive wireless & network** | AirGuard, local VPN | Passive BLE tracker detector, passive Wi-Fi inspector (2.4/5/6 GHz, encryption), opt-in local `VpnService` with SAF PCAP/JSON export, Device Hygiene checklist and Room/Hotel Check wizard. | Strictly passive observation; no active attacks, traffic interception of others or RF jamming. |

## 3. Hardware countermeasures (where software ends)

No Android app replaces physical controls:
- **Android 12+ system "Mic access" toggle:** OS-level microphone cutoff from Quick Settings.
- **Physical `Mic-Lock` plug (USB-C / 3.5 mm):** emulates an external headset without a microphone; Sentinel can report an active external audio input via `AudioDeviceInfo`.
- **Faraday pouches and dedicated hardware acoustic jammers:** separate physical equipment outside app scope; sensitive conversations require physical and operational safeguards.
