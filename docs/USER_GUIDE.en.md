# Sentinel user guide

[Русский](USER_GUIDE.md) · [What Sentinel is](../README.en.md) · [Closed testing](INTERNAL_TEST.md)

![Sentinel](assets/readme/sentinel-hero.svg)

**For test builds, not sensitive data.** Sentinel helps observe sounds, available network parameters and app permissions. It is not a guarantee against recording. Android 6.0 (API 23) is the minimum installation version, not confirmation of compatibility with every phone. Root is not required.

This guide was based on builds ef59ab6 and 018e19a. Diagnostics 850a103 includes changes from PRs #11–13. RC features differ. Check the [tested build](QA_CHECKPOINT.md).

## 1. First launch

- Obtain the APK from the developer or an agreed successful GitHub Actions run following [testing instructions](INTERNAL_TEST.md). Check branch, SHA and checksum if provided. Install on a separate test phone. Debug signing is not public-release signing.
- Start in overview mode. Switch to detailed view for technical parameters. Do not grant permissions in advance: each feature requests what it needs.
- In detailed view, open Device capability profile and tap Refresh device profile. Model, Android version and candidate sample-rate information do not require recording.
- If an installed version has a different signature, do not uninstall it if you need its data. Contact the developer. Do not disable Android protections to install.

Tap **Theme** to cycle through System, Light and Dark; both theme and detail mode (**Overview / Detailed**) are persisted locally. Tap **Modules: 10/10** (`9/9` in `offline` builds) or use the top quick-jump chips to toggle any diagnostic module: device profile, acoustics, audio masking, cellular security, OpenCellID lookup, device hygiene, radio perimeter, passive BLE/Wi-Fi audit, cell-tower map and local network/DNS diagnostics. All available modules are enabled by default; disabling a module immediately stops its work and clears in-memory state. Privacy inspection, PIN lock, adjustable limits and the event journal always stay active. [View screenshots](../README.en.md#screenshots).

With a PIN configured, **Emergency lock** stays above the scrolling diagnostics. Tap it once to end the session, stop microphone capture and hide readings. Unlock with the same PIN. Keys and journal entries are preserved. This action cannot recall a request already sent.

In **App protection**, tap **Change PIN**, enter your current PIN, then enter a different 6–12 digit PIN twice. Tap **Save new PIN** and unlock with the new code. If you cancel, unlock with the current code. **Disable PIN** requires the current PIN and is available only before PIN protection of the journal starts. Removing the app lock gives anyone using the unlocked device access to the journal.

## 2. What your phone hears

1. Open Acoustic diagnostics.
2. Tap **Grant microphone access** and confirm in the Android permission dialog if you want to measure.
3. Tap Start measurement. Speak normally or observe ordinary sounds around you. Do not create loud or high-frequency test signals.
4. Observe the graph and tap Stop measurement. Do not leave measurement running unnecessarily.

The charts and crossing count appear after the first reading. Until then, the screen explains how to start. The stop button sits above the charts. After you stop, **Last RMS level** shows the final reading. Starting a new measurement or changing the threshold clears the charts and counter. The card also offers:
- **Adjustable room noise-floor calibration** (`3 / 5 / 10 / 15 / 30 s`) showing `+dB` delta above baseline.
- **Engineering controls (Detailed view):** selectable FFT window (`HANN` / `HAMMING` / `BLACKMAN` / `RECTANGULAR`), *Peak Hold*, configurable ultrasonic beacon band (`17.5–20.0`, `17.8–20.0`, `18.0–20.5`, `17.5–21.5 kHz`) with quiet *pitch-down* preview and rules (**Log peak** / **Ignore ±150 Hz**), safe audible calibration tones (`440 Hz`–`12 kHz`, zero ultrasound per ADR-04), audio-input capability report and spectrogram snapshot export/copy with zero raw PCM.
- **Opt-in microphone hold** with an honest Android 10+ concurrent-capture caveat.
- A dedicated **Acoustic masking** card (white, pink, speech-shaped noise + user audio tracks linked via SAF without file duplication, Noise/Track mix slider and presets; starting masking automatically stops microphone capture) and the **Room Check** wizard.

| Reading | Plain-language explanation |
|---|---|
| Level in dBFS | Digital signal strength relative to full scale. Zero is the upper digital reference; more negative readings are weaker. Not sound pressure in dB SPL or a hearing-safety measurement. |
| Spectrum | Observed low and high frequencies. Bar height helps compare the signal on this device but does not identify its source. |
| Spectrum history | Recent frames in memory, at most 48 in the reviewed implementation. Not a saved recording or complete session archive. |
| Threshold (dev only) | Set before starting; the counter tracks level crossings with hysteresis. Not a count of suspicious devices or surveillance events. |

Available frequencies depend on the microphone and the phone's signal processing. A high sample rate does not prove ultrasonic sensitivity. Silence or absent peaks do not prove nobody is recording. Do not use important conversations to test recorder protection.

## 3. Cellular network

The **Cellular security** card reads local data on the device and makes no network requests. Tap the cell-information permission button there. Android requires precise location for these metadata. Skip this feature if you do not want to grant it. Approximate-only permission may be insufficient. A snapshot can contain previously cached system information; each observation shows its data age (cached data older than 60 s is labeled stale), and missing fields, signal readings or timestamps are labeled explicitly as unavailable (`unavailable`, `?` or `N/A`).

- A cell is an area covered by a mobile network. Your phone may switch cells even while stationary.
- Signal strength depends on distance, obstacles, antennas, load and other factors; large signal steps are compared only within the same radio technology so LTE and GSM scales are not mixed.
- Unusual changes (drop to 2G, MCC/MNC or TAC/LAC changes, stale cache, missing neighbors or multiple registered cells on dual SIM) are reasons to investigate circumstances, not proof of an illegal base station. When Android exposes a channel number (`ARFCN`, `UARFCN`, `EARFCN`, `NR-ARFCN`), Sentinel decodes it locally into a 3GPP band and MHz frequency and compares it against the offline regional catalog (Auto by MCC by default; adjustable or disableable in **Modules**). Unknown cipher means no accessible confirmation, not necessarily absent protection. The GSM A5 reference note and raw cell identifiers are shown in detailed view.

### Hybrid cell check, map layer and local network diagnostics

- **Hybrid Offline-First tower verification:** checks the local **Room** database first (supports OpenCelliD / MLS CSV dump import via SAF and manual clear), then — only on explicit tap in standard builds — international providers **BeaconDB → Unwired Labs** with automatic Room caching and 2G downgrade alerts (`Downgrade2GAlert`). Also includes **Familiar vs New cell** tracking, serving-cell change timeline, preferred-network settings shortcut (2G/LTE/5G) and passive Cell + Wi-Fi + GNSS cross-checking.
- **Map & geo layer:** embedded offline canvas plus provider selector (**OpenStreetMap / Google Maps / Yandex Maps**, zero private keys in APK), base-station plotting with separate **Safe / verified towers**, **Dangerous / suspicious towers** and **User annotations** toggles, Room cache plotter and GeoJSON SAF import/export. Single location fixes run only on explicit user tap; background tracking stays off.
- **Passive BLE/Wi-Fi audit & local DNS inspector (opt-in VPN):** detects known BLE tracker signatures, audits Wi-Fi security (Open/WEP/WPA1–3/OWE), inspects Private DNS state and offers an opt-in DNS-only local VPN with redacted **JSON** and **PCAP** export via SAF.

### External OpenCellID lookup

Shown in a separate outlined **OpenCellID · external lookup** card and not required for ordinary local diagnostics. Until a local snapshot provides a serving cell with complete identifiers, the card states that no cell is ready for lookup; once ready, the card previews the exact fields to be sent (MCC, MNC, TAC/LAC, Cell ID, RAT). If desired, obtain your own OpenCellID API key, enter it and tap the lookup button. The key and selected cell identifiers are sent, not GPS coordinates; HTTP redirects are disabled to protect the API key, and the session cache expires after 15 minutes and clears on lock. The external service sees the network request and IP. Results describe a cell in a third-party database, not the phone's exact position; missing response fields (range, sample count, radio technology) are labeled as unavailable. Do not publish the key, identifiers or result coordinates. The key field clears after submission; complete memory erasure is not guaranteed.

## 4. Permissions and PIN

The **Privacy, lock and journal** section groups **Privacy inspector**, **App protection** and **Event journal** together.

**Privacy inspector** separates Sentinel's declared permissions (microphone, Internet, approximate location and precise location) from permissions Sentinel does not request (camera, contacts, call log, SMS, phone state). To review other apps, open Android's system privacy panel. System screen labels vary by manufacturer.

A separate toggleable **Device hygiene & audio route** card (zero extra permissions) locally checks system screen lock, USB debugging (`ADB`), developer options, security patch date, active recording session count (`AudioManager.activeRecordingConfigurations`, Android 7.0+) and connected external audio inputs (wired headsets, USB-C audio adapters, passive `Mic-Lock`-style plugs, Bluetooth microphones). Non-root Android does not expose which third-party app owns a recording session — use Android's Privacy Dashboard to inspect app access.

A toggleable **Private meeting & radio perimeter** card (zero extra permissions) passively displays Android's reported state for airplane mode, Wi-Fi (2.4/5/6 GHz), Bluetooth/BLE, NFC and location services, with direct shortcuts to the relevant Android system settings panels without silently mutating protected settings.

**App protection** shows two distinct layers: **App access (PIN)** and **Journal encryption**. The PIN gates only the Sentinel interface, while the journal is encrypted by default with AES-256-GCM using an Android Keystore key. Optionally configure a 6–12 digit PIN. Set auto-lock and the independent stop-measurement-on-background preference; keeping background microphone stop enabled is recommended for testing. Use Lock now to lock manually. Verify manual-lock persistence after restart on the selected build: the reviewed earlier dev has a persistence gap, and RC has a fix requiring acceptance.

In Diagnostics the PIN initially gates app access. **Protect journal with PIN** under **Journal key protection** optionally migrates the AES-256-GCM journal to a random key protected by both the PIN and Android Keystore. After migration a cold start requires the PIN, even with auto-lock off.

Under **App protection**, select **Protect journal with PIN**, read the warning, enter your current PIN and tap **Migrate and open**. **Cancel** returns to ordinary unlock. After verifying the copy, Sentinel removes the previous key. This cannot be undone. Losing the PIN or Keystore key can permanently block access to the records. Guest and Duress remain disabled.

## 5. Journal and data removal

The journal contains brief diagnostic events, not audio recordings (up to 1,000 events / 2 MiB in the AES-256-GCM vault). It provides a view period filter (`All / 24 h / 7 d / 30 d`), redacted Markdown export via Android SAF and sensitive clipboard copy tagged with `EXTRA_IS_SENSITIVE` (Android 13+). In Detailed view, the privacy section also exposes **optional user-adjustable storage and retention limits** (familiar-cell cap, cell retention days, Room CSV import row cap, spectrum waterfall frames and OpenCellID cache TTL — including Unlimited / No-expiry modes and one-tap reset to defaults). Do not enter secrets in test data.

Full user export/retention/delete and verified PIN-bound vault are not accepted yet. Clearing app data through Android settings or uninstalling may destroy local settings, PIN and journal; irreversible for the user, not guaranteed physical memory overwrite. Do not do this to fix an update error. Use a separate device with disposable test data.

## 6. If something goes wrong

| Symptom | Safe action |
|---|---|
| Microphone does not start | Check Sentinel permission and system microphone access; stop your measurement and retry an ordinary start. Report the error if it persists. |
| Graph is empty or unresponsive | Check ordinary sound and measurement state. Do not increase sound to uncomfortable levels. Hardware limitations and system muting are possible. |
| No cell information | Check granted precise permission; Android/modem may withhold fields even with permission. Do not enable GPS or OpenCellID as a mandatory workaround. |
| OpenCellID unavailable | Continue local diagnostics. Check network and key status without sending the key in a bug report. |
| PIN/journal unavailable | Do not guess PINs, clear data or reinstall if you need the records. Contact the developer. |
| App fails to open or freezes | Record build, Android, model and steps; do not bypass system error dialogs or disable protections. |

[Report a bug or vulnerability](REPORTING.en.md) · [Privacy](PRIVACY.en.md) · [Release acceptance](RELEASE_ACCEPTANCE.en.md)

For confidential conversations, do not rely solely on an app. Consider the physical presence of devices and agreed room-security measures; Sentinel does not replace verified physical safeguards.

## Illustrations

Illustrative diagrams only. See the device limits above.

- [Audio spectrum](assets/readme/audio.svg)
- [Cellular network](assets/readme/cellular.svg)
- [Permissions](assets/readme/privacy.svg)
- [Acoustic measurement](assets/readme/acoustic-journey.svg)
