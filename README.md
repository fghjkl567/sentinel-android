# Sentinel Android

Local-first Android privacy and device diagnostics.

## MVP scope

- Explicit, user-started microphone diagnostics with a persistent visible status while capture is active.
- Acoustic spectrum analysis (later milestone: FFT/spectrogram and ultrasonic-band measurements, subject to device microphone limits).
- Permission inventory for installed apps where Android package-visibility rules allow it.
- Local event log export.
- Cellular and network diagnostics in later milestones, with platform limitations clearly reported.

## Privacy and safety

- No covert recording or background microphone capture.
- Audio is analyzed in memory; raw audio is not persisted by default.
- Logs are stored locally and must not contain raw audio, credentials, or unnecessary personal data.
- Every microphone session is started and stopped by the user and clearly indicated in the UI.

## Important hardware limitation

An Android app cannot reliably determine that the phone's loudspeaker is physically being used as a microphone. The loudspeaker is an output device; audio input is normally exposed through the microphone/audio-input route. Sentinel can analyze sound captured by an available input and report acoustic energy or anomalies, but it must not label that as proof of speaker-as-microphone or eavesdropping.

## Build

Open the project in Android Studio with a recent stable Android SDK and allow Gradle sync. The initial scaffold targets Android API 35 and uses Kotlin + Jetpack Compose.

## Status

Early scaffold. Features are added incrementally; no detection claim should be treated as forensic proof.
