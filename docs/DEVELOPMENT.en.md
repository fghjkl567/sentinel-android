# Development and verification

## Requirements
- JDK 17
- Android SDK Platform 35
- Gradle 8.9 via the checked-in Gradle Wrapper (no global Gradle installation required)
- Android Studio with Kotlin and Jetpack Compose support

The app minimum is Android API 23 (Android 6.0). Android 4.4 (API 19) is not in the current compatibility matrix. It would require a separate Views UI, legacy AudioRecord path and a security model that does not assume equivalent Keystore primitives. Do not lower minSdk to 19 without that client and an explicit security review.

## Local verification

From the repository root:

```bash
./gradlew --no-daemon testDebugUnitTest assembleDebug lintDebug
```

On Windows use `gradlew.bat` instead of `./gradlew`.

The build job runs JVM unit tests, builds a debug APK and runs Android Lint. For instrumentation tests, attach a device or start an emulator (`adb devices` should report `device`), then run:

```bash
./gradlew --no-daemon connectedDebugAndroidTest
```

CI builds debug and instrumentation APKs once in `build` with `--build-cache --parallel`, verifies downloaded APK SHA-256, runs smoke and the full suite (at least 45 tests) in `vault-instrumented` on API 29, and smoke in `audio-api23` for this RC. `release-validation` uses a disposable key to verify APK/AAB. Emulator boot timeouts or system ANRs are not app test assertion failures; inspect logs without weakening gates.

## Change promotion

- `dev/*`, `feature/*`, `fix/*`: separate development; `integration/0.1.0-audit`: integration PR #5.
- `master`: verified RC commits only, no automatic release publication. `main`: default branch, promote only after acceptance. Process rules are not configured GitHub branch protection.
- [`qa/rc-device-matrix`](https://github.com/fghjkl567/sentinel-android/tree/qa/rc-device-matrix): separate API 35/36 quick matrix and opt-in ten-profile full matrix; see DEVICE_LAB.md in that branch. Keep 0.2 feature changes separate. Physical-phone testing requires dedicated test data.

## Build output

The debug APK is created under `app/build/outputs/apk/debug/`. CI publishes it as a temporary artifact. It is not signed with the production release key and is not a production release.

## Development rules

- Group related changes into one logical commit.
- Do not disable lint or tests to make CI green; fix the underlying issue.
- Add unit tests for pure analyzer and parser logic.
- Add instrumentation/device tests for Keystore, permissions, lifecycle and audio behavior.
- Test minimum API 23, API 26 and a current Android release; account for OEM differences.
- Do not add permissions, analytics SDKs or network dependencies without a documented need.
- Do not make unsupported security claims in the UI or README.
- Keep Russian and English documentation aligned.
- Keep code comments minimal; prefer clear names and structure. User-visible text and errors must be localized in Russian and English.

## Pre-release checks

- Install and upgrade on physical devices.
- Test permission denial, re-request and revocation in Settings.
- Test microphone start, stop, backgrounding, resume and screen lock.
- Test PIN cold start, grace period, manual lock and rate limiting.
- Test cellular diagnostics with missing fields, no SIM/network, stale cache and different radio technologies.
- Test OpenCellID with invalid key, unknown cell, timeout and network failure.
- Verify APK/AAB signing and in-place upgrade.

See [RELEASING.md](RELEASING.md) for signing details.
