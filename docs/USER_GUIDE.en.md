# Sentinel user guide

[Русский](USER_GUIDE.md) · [What Sentinel is](../README.en.md) · [Closed testing](INTERNAL_TEST.md)

**For test builds, not sensitive data.** Sentinel helps observe sounds, available network parameters and app permissions. It is not a guarantee against recording. Android 6.0 (API 23) is the minimum installation version, not confirmation of compatibility with every phone. Root is not required.

Checked against dev/0.2-diagnostics ef59ab6 and RC 018e19a; later CI changes do not imply feature changes. RC and experimental dev builds differ; do not expect dev threshold features in RC. Open PRs #11–13 are not available features yet.

## 1. First launch

- Obtain the APK from the developer or an agreed successful GitHub Actions run following [testing instructions](INTERNAL_TEST.md). Check branch, SHA and checksum if provided. Install on a separate test phone. Debug signing is not public-release signing.
- Start in overview mode. Switch to detailed view for technical parameters. Do not grant permissions in advance: each feature requests what it needs.
- In detailed view, open Device capability profile and tap Refresh device profile. Model, Android version and candidate sample-rate information do not require recording.
- If an installed version has a different signature, do not uninstall it if you need its data. Contact the developer. Do not disable Android protections to install.

## 2. What your phone hears

1. Open Acoustic diagnostics.
2. Tap Allow microphone and grant access in the system dialog if you want to measure.
3. Tap Start measurement. Speak normally or observe ordinary sounds around you. Do not create loud or high-frequency test signals.
4. Observe the graph and tap Stop measurement. Do not leave measurement running unnecessarily.

| Reading | Plain-language explanation |
|---|---|
| Level in dBFS | Digital signal strength relative to full scale. Zero is the upper digital reference; more negative readings are weaker. Not sound pressure in dB SPL or a hearing-safety measurement. |
| Spectrum | Observed low and high frequencies. Bar height helps compare the signal on this device but does not identify its source. |
| Spectrum history | Recent frames in memory, at most 48 in the reviewed implementation. Not a saved recording or complete session archive. |
| Threshold (dev only) | Set before starting; the counter tracks level crossings with hysteresis. Not a count of suspicious devices or surveillance events. |

Available frequencies depend on the microphone and the phone's signal processing. A high sample rate does not prove ultrasonic sensitivity. Silence or absent peaks do not prove nobody is recording. Do not use important conversations to test recorder protection.

## 3. Cellular network

In Cellular security, tap the cell-information permission button. Android requires precise location for these metadata. Skip this feature if you do not want to grant it. Approximate-only permission may be insufficient. A snapshot can contain previously cached system information; missing or stale fields are possible.

- A cell is an area covered by a mobile network. Your phone may switch cells even while stationary.
- Signal strength depends on distance, obstacles, antennas, load and other factors.
- Unusual changes are reasons to investigate circumstances, not proof of an illegal base station. Unknown cipher means no accessible confirmation, not necessarily absent protection.

### External OpenCellID lookup

Not required for ordinary local diagnostics. If desired, obtain your own OpenCellID API key, enter it and tap the lookup button. The key and selected cell identifiers are sent, not GPS coordinates; the external service sees the network request and IP. Results describe a cell in a third-party database, not the phone's exact position. Do not publish the key, identifiers or result coordinates. The key field clears after submission; complete memory erasure is not guaranteed.

## 4. Permissions and PIN

Privacy inspector shows Sentinel's own permissions. To review other apps, open Android's system privacy panel. System screen labels vary by manufacturer.

Optionally configure a 6–12 digit PIN. Set auto-lock and the independent stop-measurement-on-background preference; keeping background microphone stop enabled is recommended for testing. Use Lock now to lock manually. Verify manual-lock persistence after restart on the selected build: the reviewed earlier dev has a persistence gap, and RC has a fix requiring acceptance.

The PIN protects UI access but is not the active journal encryption key. It is not a substitute for Android device lock. Guest/Duress, PIN-bound journal and new foreground services are not accepted available features yet.

## 5. Journal and data removal

The journal contains brief diagnostic events, not audio recordings. Reviewed dev retains at most 1,000 events and 2 MiB of serialized data; encryption uses Android Keystore. UI displays a limited number of recent entries. Do not enter secrets in test data.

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
