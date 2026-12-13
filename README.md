# Sentinel Android

Local-first Android privacy and device diagnostics.

## MVP scope

- Explicit, user-started microphone diagnostics with a persistent visible status while capture is active.
- Acoustic FFT spectrum with input-rate probing (48/44.1/32/16 kHz) and bands extending to 20 kHz when a 48 kHz audio path is available; actual microphone response is not calibrated.
- Permission inventory for installed apps where Android package-visibility rules allow it.
- Local event log export.
- User-triggered cellular metadata snapshots (LTE, NR/5G, WCDMA, GSM, TD-SCDMA and CDMA where exposed by Android).
- Conservative, explainable cellular indicators; no single observation is presented as proof of an IMSI-catcher.
- Optional OpenCellID lookup after explicit confirmation. Cell identifiers and the API key are sent only when the user starts a lookup; the key is not persisted. OpenCellID data requires CC BY-SA 4.0 attribution.
- Cellular and network diagnostics are limited by Android, modem firmware and carrier exposure.

## Privacy and safety

- No covert recording or background microphone capture.
- Audio is analyzed in memory; raw audio is not persisted by default.
- Logs are stored locally and must not contain raw audio, credentials, or unnecessary personal data.
- Every microphone session is started and stopped by the user and clearly indicated in the UI.

## Important hardware limitation

An Android app cannot reliably determine that the phone's loudspeaker is physically being used as a microphone. The loudspeaker is an output device; audio input is normally exposed through the microphone/audio-input route. Sentinel can analyze sound captured by an available input and report acoustic energy or anomalies, but it must not label that as proof of speaker-as-microphone or eavesdropping.

## Build

Open the project in Android Studio with a recent stable Android SDK and allow Gradle sync. The initial scaffold targets Android API 35 and uses Kotlin + Jetpack Compose.

## Release signing

See [docs/RELEASING.md](docs/RELEASING.md) for generating and protecting a signing keystore and configuring GitHub Actions secrets. Never commit the keystore or passwords.

## Status

The project currently builds through GitHub Actions, runs JVM tests and Android Lint, and uploads a short-lived debug APK artifact. The cellular snapshot and optional OpenCellID lookup are implemented as an early milestone. No detection claim should be treated as forensic proof, and this is not yet a signed production release.
