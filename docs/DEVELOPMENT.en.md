# Development and verification

**Current CI:** [CI/CD configuration](CI_CD.en.md) takes precedence over historical rollout descriptions in this guide. Check selected branch and exact SHA before copying build commands.

## Requirements
- JDK 17
- Android SDK Platform 35
- Gradle 8.9 (used by CI)
- Android Studio with Kotlin and Jetpack Compose support

The app minimum is Android API 23 (Android 6.0). Android 4.4 (API 19) is not in the current compatibility matrix. It would require a separate Views UI, legacy AudioRecord path and a security model that does not assume equivalent Keystore primitives. Do not lower minSdk to 19 without that client and an explicit security review.

## Local verification

From the repository root:

```bash
gradle --no-daemon --build-cache --parallel :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
```

The primary CI workflow runs JVM unit tests, builds a debug APK and runs Android Lint.

## Build output

The debug APK is created under `app/build/outputs/apk/debug/`. CI publishes it as a temporary artifact. It is not signed with the production release key and is not a production release.

## Development rules

- Group related changes into one logical commit.
- Do not disable lint or tests to make CI green; fix the underlying issue.
- Add unit tests for pure analyzer and parser logic.
- Add instrumentation/device tests for Keystore, permissions, lifecycle and audio behavior.
- Test API 26 and a current Android release; account for OEM differences.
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

## Milestone handoff
Follow [M01–M40](ACOUSTIC_ROADMAP.en.md): one logical change/PR, exact baseline SHA, tests and CI evidence, no unauthorized merge/tag. API 35 build requirements above describe the current branch; SDK 36 migration is separate. API 36 matrix run 50144904362 failed; do not claim verified compatibility.

## Current branch and test evidence

CI now has SDK-cache and branch-local warm-cache changes; see exact SHAs and results in [release acceptance](RELEASE_ACCEPTANCE.en.md). Use the Gradle invocation actually available on the selected branch; do not copy wrapper instructions from RC into a revision without wrapper. Cache hit and debug build success are not proof of release/device/security acceptance. API36 Google APIs quick smoke for RC 018e19a passed, but the complete matrix did not. See [user guide](USER_GUIDE.en.md) and [reporting](REPORTING.en.md) for closed testing.

## CI/CD rollout

See [CI/CD architecture and operations](CI_CD.en.md) for branch-specific workflows, SDK and Gradle caches, single emulator boot, exact artifact verification and current run evidence. In hardened integration use the checked Gradle 8.9 wrapper (`./gradlew` with `--no-configuration-cache`), not installed Gradle; current dev/internal still use installed Gradle. Do not copy release or cache settings across branches without reviewing differences.
