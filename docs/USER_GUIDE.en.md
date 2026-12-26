# Sentinel User Guide

[Русский](USER_GUIDE.md) · [Product overview](../README.en.md) · [Changelog](CHANGELOG.md) · [Documentation hub](README.en.md)

![Sentinel](assets/readme/sentinel-hero.svg)

Sentinel helps you observe your device's acoustic environment, exposed cellular metadata and privacy posture locally without root. It is **not a guarantee against eavesdropping** and operates strictly within normal Android app permissions (`Android 6.0+ / API 23–35`).

---

## 1. Installation and First Launch

- Download a signed release from [GitHub Releases](https://github.com/fghjkl567/sentinel-android/releases):
  - **`sentinel-<version>.apk`** — Full build (supports optional online map tiles and external tower lookups; tracks automatically via [Obtainium](obtainium.json));
  - **`sentinel-offline-<version>.apk`** — Strictly offline build with `android.permission.INTERNET` stripped from the manifest.
- Verify the download against `SHA256SUMS.txt`. All official releases share the same signing certificate so updates install in-place without losing your PIN, API keys or settings.
- Do not pre-grant permissions: each module requests access only when you explicitly use it.

### Navigation and Appearance

The interface has **5 tabs**: **Overview**, **Audio**, **Network**, **Journal** and **Settings**.
- Every tab includes **per-tab card search** (auto-cleared on app lock), **collapsible cards (`▴/▾`)**, **custom card ordering** and plain-language **`?`** help dialogs.
- Choose from **8 color palettes** (`AMOLED Cobalt` default) and 3 theme modes (**System / Light / Dark**).
- Under **Settings → Modules**, toggle any of the **12 modules** (`11` in Offline builds) in one tap: disabled modules stop immediately and release memory. The privacy core, PIN lock and encrypted journal stay active at all times.

---

## 2. Auto-Profile, 3-Band Calibration and Triggers

**Settings → Profiles & Auto-Protection** uses a compact header plus 5 collapsible accordion sections:

1. **Auto-Profile:** automatically tunes thresholds for **all three background triggers** (Ultrasonic beacon, Peak, Bark) in the background with minimal battery impact.
2. **3-Band Auto-Calibration & 10s Room Wizard:**
   - **Calibrate** updates thresholds from three independent noise bands: broadband ambient floor (Peak), `300–2500 Hz` band (Bark) and `17.5–21.5 kHz` HF floor + IQR spread (Ultrasonic peak/SNR);
   - **10s Wizard** samples your room for 10 seconds to build a clean 3-band baseline and apply balanced thresholds;
   - **Anti-Spam Auto-Lift** (toggleable) smoothly raises thresholds by `+2..+8 dB` on bursts of false triggers, decays back during quiet periods and resets immediately on confirmed threats.
3. **Zero-Trust Wi-Fi (enabled by default):** Sentinel implicitly trusts no Wi-Fi network, refuses to downgrade protection in "Home" mode and keeps strict base-station blacklisting (1 miss). You can disable Zero-Trust manually and tag trusted networks (stored strictly as a local SHA-256 fingerprint — zero plaintext SSID/MAC).
4. **Trigger Self-Test (Dry-Run):** runs in-memory DSP verification for an FSK beacon (`18.5↔19 kHz`), steady PSU hum rejection (`18.75 kHz`) and bark bursts, plus OS checks for permissions, monitoring, `isClientSilenced` and Doze battery optimization.
5. **Notification-Shade Action (Quiet / Enable Shield):** switch background monitoring into quiet `NOTIFY_ONLY` mode (with a 1-hour Auto pause) or re-enable active shielding in one tap without unlocking.

All three background triggers (**Ultrasonic**, **Peak**, **Bark**) live under **Settings → Monitoring & Triggers**. By default they use non-intrusive **`NOTIFY_ONLY`** alerts and never hijack the foreground screen. Cooldowns start **after** audio masking finishes.

---

## 3. Audio Tab: Diagnostics and Masking

1. Open **Audio**, grant microphone access and tap **Start measurement**.
2. Observe live RMS in `dBFS`, FFT spectrum bars (selectable `HANN` / `HAMMING` / `BLACKMAN` / `RECTANGULAR` window and *Peak Hold*), the ultrasonic beacon band (`17.5–21.5 kHz`) and the color-coded masking waterfall showing when active masking covers ambient noise.
3. Handling steady high-frequency hum from power supplies or displays:
   - the built-in modal carrier filter automatically suppresses steady tones (immune to 1-frame glitches and fade-in ramps) while passing modulated FSK beacons;
   - tap **Remember room interference (ignore ±150 Hz)** to add a `beacon_rules` entry applied in background detection with zero disk I/O; individual rules can be removed anytime.
4. **Phone notification filter (zero-permission):** excludes OS/app notifications, calls, media playback and Sentinel's own audio from acoustic checks and calibration with a configurable echo guard pause.
5. **Acoustic masking:** dedicated card (white, pink, speech-shaped noise + custom audio files linked via SAF without copying). Starting masking automatically releases the microphone.

| Metric | Explanation |
|---|---|
| `dBFS` | Digital signal level relative to ADC full scale (`0` is ceiling; more negative values are quieter). Not sound pressure in `dB SPL`. |
| HF floor (`17.5–21.5 kHz`) | Ambient ultrasonic noise floor and IQR spread for this device's microphone. A high sample rate alone does not prove ultrasonic sensitivity above 18 kHz. |
| `isClientSilenced` (Android 10+) | Android flag indicating another app or call has silenced Sentinel's audio capture. |

---

## 4. Network Tab: Cellular, Map, BLE/Wi-Fi and DNS

- **Cellular security:** runs locally (including Dual-SIM and active SIM in slot 2 while on Wi-Fi, without `READ_PHONE_STATE`). Android requires precise location to read cell metadata. Displays cache age, decoded 3GPP channels (`ARFCN`/`UARFCN`/`EARFCN`/`NR-ARFCN`), ciphering assessment (`A5/0–A5/4`), handover timeline and **Familiar vs New cell** status.
- **Hybrid tower verification & Blacklist:** queries local **Room** first (supports OpenCelliD/MLS CSV import via SAF), then — in Full builds — **BeaconDB → OpenCellID → Unwired Labs** with an encrypted cache and Cell Blacklist (`AES-256-GCM`).
- **Cell map:** embedded offline canvas plus switchable map providers (OSM / Google / Yandex), separate **Safe / Dangerous / Notes** filters, configurable map launch focus in Settings and GeoJSON import/export.
- **Passive BLE/Wi-Fi audit & DNS inspector:** known BLE tracker signatures, Wi-Fi encryption audit (Open/WEP/WPA1–3/OWE), Private DNS check and an opt-in local DNS-only VPN with redacted JSON/PCAP export.

> A single cellular anomaly (2G downgrade, unfamiliar cell, TAC/LAC change) is a prompt to check your surroundings, not cryptographic proof of an IMSI-catcher.

---

## 5. Privacy, PIN, Journal and Backups

- **PIN & journal key protection:** set a 6–12 digit PIN, configure auto-lock and keep **Emergency lock** one tap away. Optionally migrate the `AES-256-GCM` journal key to **PIN + Android Keystore** (irreversible: losing the PIN permanently locks out existing records).
- **Duress Mode & Guest Mode (optional):** a fail-closed duress PIN cryptographically destroys keys and data with offline startup recovery; a Guest PIN opens a restricted session.
- **Device hygiene & radio perimeter (0 extra permissions):** checks screen lock, ADB, security patch level, active recording sessions, external audio inputs and radio toggles with direct system settings shortcuts.
- **Encrypted journal:** records concise diagnostic events (never raw audio), persists category/period filters across restarts, exports redacted reports via SAF and tags clipboard copies with `EXTRA_IS_SENSITIVE`.
- **Encrypted backups (`.skeys` & `.sprofile`):** transfer API keys (`.skeys`) and custom profiles + Auto-Profile settings + `beacon_rules` + Wi-Fi hashes (`.sprofile`, `PBKDF2-HMAC-SHA256` 310k + `AES-256-GCM`) via Android SAF.

---

## 6. Troubleshooting

| Symptom | Recommended check |
|---|---|
| Microphone fails to start or is silenced | Verify Sentinel's microphone permission and Android's global mic toggle; check `isClientSilenced` (a call or another app may hold the mic). |
| Ultrasonic false alerts indoors | Run the **10s Wizard** in Auto-Profile, ensure the steady PSU hum filter is enabled, or tap **Remember room interference** on Audio. |
| No cellular readings shown | Confirm precise location permission and Android Location services are enabled; some modems still withhold fields. |
| Upgrade fails with signature mismatch | Do not uninstall if you want to keep keys and journal — verify you are installing the same signing track (debug builds cannot upgrade release builds). |

[Report a bug or vulnerability](REPORTING.en.md) · [Privacy](PRIVACY.en.md) · [Threat model](en/THREAT_MODEL_AND_HARDENING.md)
