# Sentinel

**Local-first Android privacy and device diagnostics.**

[![Android CI](https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/fghjkl567/sentinel-android/actions/workflows/android-ci.yml)
![Android 6.0+](https://img.shields.io/badge/Android-6.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)

[Русский](README.md) · [Documentation index](docs/README.en.md) · [Roadmap](docs/ROADMAP.en.md)

Sentinel helps users inspect selected privacy and device signals on Android: microphone spectrum, exposed cellular metadata, the app's own sensitive permissions, and optional PIN-gated access.

## Current capabilities

- **Device Capability Profile:** local snapshot of Android version, hardware features, permission state, Android Keystore availability, and candidate sample rates from `AudioRecord.getMinBufferSize`. Startup is checked when measurement begins.

- **Acoustic diagnostics:** user-started microphone measurements, RMS level and FFT spectrum. Audio is processed in memory and raw recordings are not persisted by default.
- **Cellular diagnostics:** user-triggered snapshots of serving/neighbor cell metadata exposed by Android, with conservative anomaly indicators.
- **Optional OpenCellID lookup:** only after an explicit user action; the API key is supplied per request and is not persisted.
- **Privacy Inspector:** checks permissions declared by Sentinel itself and links to Android privacy settings. It does not inventory every installed app.
- **App lock:** optional PIN gate, configurable auto-lock delay (immediate, 1/5/15/30/60 minutes), independent microphone-stop-on-background preference, and manual lock.

## What Sentinel does not claim

A normal third-party Android app cannot reliably prove that an IMSI-catcher or rogue base station is present. Cellular anomalies are clues, not forensic proof. Likewise, microphone spectrum analysis cannot prove covert recording, speaker-as-microphone hardware modification, or ultrasonic sensitivity without calibrated hardware evidence.

## Privacy model

Sentinel uses public Android APIs and requests runtime access when needed. The current manifest declares microphone, coarse and fine location, and Internet permissions. Cellular fields vary by Android version, OEM, modem, carrier, and granted permissions. OpenCellID requests disclose the required cell fields only after the user initiates a lookup.

Sentinel does not intercept calls, SMS, cellular traffic, or other subscribers' identifiers. See [the privacy model](docs/PRIVACY.en.md).

## Build

- Minimum Android version: API 23 (Android 6.0).
- Compile/target SDK: 35.
- Kotlin, Jetpack Compose, Gradle, JDK 17.

```bash
./gradlew --no-daemon testDebugUnitTest assembleDebug lintDebug
```

CI uses Gradle Wrapper pinned to 8.9 with JAR and distribution SHA-256 validation. It builds debug and instrumentation APKs once, runs JVM unit tests and Android Lint, verifies downloaded APK checksums, runs smoke on API 23/29 and at least 45 instrumentation tests on API 29. Release validation uses a disposable key. Emulator coverage does not replace physical-device testing. A debug artifact is not a signed production release.

## Branches and RC acceptance

`master` is the 0.1.0 release candidate; `main` remains the default branch and must not receive unverified changes (GitHub branch protection is not yet configured). `integration/0.1.0-audit` is integration PR #5; `dev/0.2-diagnostics` is separate development. Extended API 35/36 testing runs on [`qa/rc-device-matrix`](https://github.com/fghjkl567/sentinel-android/tree/qa/rc-device-matrix), with the ten-profile full matrix opt-in. Extended QA, real phones, in-place upgrade/data retention and production signing are not yet confirmed.

## Documentation

Start with the [English documentation index](docs/README.en.md) or [Russian documentation index](docs/README.md). Core documents are maintained in both languages.

Sentinel is early-stage software. The local event journal is encrypted with AES-256-GCM using an Android Keystore key. The PIN gates the UI but does not unlock the active journal key. PIN-bound storage and its migration coordinator exist as separate components; `EventLogger` has not been switched to them. Duress PIN, extended network diagnostics, broad device validation, and the first signed production release are not complete.
