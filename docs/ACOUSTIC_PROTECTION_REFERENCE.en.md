# Acoustic Protection, Beacon Rules and Physical Limits

[Русский](ACOUSTIC_PROTECTION_REFERENCE.md) · [Architecture](ARCHITECTURE.en.md) · [Roadmap](ROADMAP.en.md) · [ADRs](ARCHITECTURE_DECISIONS.en.md)

This reference summarizes software and hardware approaches to acoustic privacy and ultrasonic beacon detection, and documents Sentinel's clean-room implementation (`0.2.5`, without copying third-party GPL code and without unsupported claims).

## 1. Ultrasonic Beacon Rules and False-Positive Filtering

The "acoustic firewall" model against high-frequency data-over-audio beacons (`17.5–21.5 kHz`) is implemented in Sentinel's pure-Kotlin `:core:model` engine (`UltrasonicBeaconDetector`, `AcousticTriggerEngine`, `TriggerBandCalibrator`, `DeviceAudioSelfFilter`):

| Rule / mechanism | Implemented Behavior (`0.2.5`) | Mandatory Boundary |
|---|---|---|
| **High-band isolation (`17.5–21.5 kHz`)** | Beacon detection evaluates only high-frequency FFT bins and discards the speech band. | Sensitivity depends on handset microphone hardware; raw PCM is never written to disk. |
| **Modal PSU-hum & OS audio filters** | Rejects steady power-supply/display carrier hum and Android's own notification/media playback (`AndroidDevicePlaybackMonitor` + `DeviceAudioSelfFilter`). | All filters and thresholds remain user-configurable and toggleable. |
| **3-band room calibration ("10s Wizard")** | Measures room baseline across `1–4`, `4–10`, and `17.5–21.5 kHz` in 10 seconds and tunes trigger thresholds automatically. | Operates on relative dBFS in RAM; not a calibrated SPL meter. |
| **`beacon_rules` (`ASK` / `NOTIFY_LOG` / `IGNORE` / `locationTag`)** | Cached in memory inside `SentinelMonitorService` with zero disk I/O in the audio loop. | A single narrowband tone may come from nearby electronics rather than a beacon. |
| **Opt-in background monitoring (FGS)** | Disabled by default. When explicitly enabled, runs via `SentinelMonitorService` (`microphone`) with a persistent notification, inline **Stop** action, and zero-permission mic-hijack detection (`isClientSilenced`, API 29+). | Never performs silent background listening without a visible OS notification. |
| **Non-invasive default reaction** | All three background triggers (`Ultrasonic`, `Acoustic Peak`, `Bark`) default to quiet `NOTIFY_ONLY` alerts and never steal foreground focus; cooldown restarts **after** any audio reaction finishes (`restartCooldown = true`). | Output gain is capped safely with instant Stop and hearing/pet safety notices (`ADR-04`). |
| **1-second Self-Test & pitch-down preview** | `TriggerSelfTestEvaluator` verifies FSK detection, hum rejection, and OS permissions in one second; `PitchDownPreviewGenerator` shifts HF peaks into audible `~1–3 kHz` on tap. | Operates strictly in RAM without recording speech. |

## 2. Implemented Capabilities vs. Non-Root Android Limits

| Area | Implemented in Sentinel (`0.2.5`) | Non-Root Android Boundary |
|---|---|---|
| **Spectrum analysis** | Engineering FFT (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`), *Peak Hold*, adjustable room baseline (`3–30 s`, `+dB`), regional 50/60 Hz mains marker, selectable mic source (`UNPROCESSED` / `MIC_BOOSTED` / `VOICE_RECOGNITION`). | Not a substitute for calibrated laboratory acoustics. |
| **Speech masking** | `AudioMaskingEngine` / `AudioMaskingService`: white, pink, and speech-shaped noise, mixed with user tracks via SAF URI references without copying files. | Reduces room intelligibility but cannot guarantee defeat of directional microphones or AI denoising. |
| **Mic hold & hijack watch** | Optional hold mode with `AudioManager.activeRecordingConfigurations` (API 24+) and zero-permission `isClientSilenced` hijack alerts (API 29+). | Android 10+ allows concurrent capture and does not disclose which third-party app is recording without root. |
| **Passive wireless & network** | Passive BLE tracker detector, passive Wi-Fi inspector, opt-in `LocalDnsVpnService` (SAF PCAP/JSON export), Device Hygiene checklist, and Room Check wizard. | Strictly passive observation; no active attacks, traffic interception of others, or RF jamming. |

## 3. Hardware Countermeasures (Where Software Ends)

No Android app replaces physical controls:
- **Android 12+ system "Mic access" toggle:** OS-level microphone cutoff from Quick Settings.
- **Physical `Mic-Lock` plug (USB-C / 3.5 mm):** emulates an external headset without a microphone; Sentinel reports an attached external audio input via `AudioDeviceInfo`.
- **Faraday pouches and dedicated hardware acoustic jammers:** separate physical equipment outside app scope; rely on physical and operational safeguards for sensitive meetings.
