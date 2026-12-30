---
name: sentinel-release
description: >-
  Build, verify, and deploy signed Release APKs (Full and Offline flavors) for
  Sentinel Android, and publish local GitHub Releases without CI/CD when
  explicitly requested. Use when building app-release.apk, updating a
  release-signed phone in-place without losing API keys, verifying ART Baseline
  Profile compilation and release Lint, or cutting a GitHub Release.
---

# Sentinel Signed Release Build, Deploy & Publish Runbook

Use this workflow when building or deploying signed Release APKs or cutting a GitHub Release (only upon explicit user request).

## Security & Privacy Preconditions

- Never print, log, or commit the contents of `signing.env`, keystore passwords, or keystore files.
- Never include device models/serials, local home paths/usernames, real Cell IDs, or benchmark reports in release notes or committed files.
- Never bump `versionName`/`versionCode` or publish a tag/release unless the user explicitly asked for it.

## 1. Pre-Release Verification Gate

Load the local QA environment (if present) and verify tests, coverage, Lint, and tooling:

```bash
[[ -f "$HOME/.local/share/sentinel-qa/env.sh" ]] && source "$HOME/.local/share/sentinel-qa/env.sh"
./gradlew --offline fastCheck
python3 -m unittest discover -s tools
shellcheck scripts/run-local-ci.sh
```

Confirm:
- JaCoCo line >= 80% and branch >= 80% (tasks not skipped).
- Android Lint reports 0 errors and Kotlin compilation reports 0 warnings.
- Run `fastCheck` and `assembleRelease` as **separate sequential** `./gradlew` commands (never combined in one invocation) to stay within the 3 GB Gradle / 2-worker cap.
- Before cutting a release, verify `app/src/main/baseline-prof.txt` has no stale class names and update `fastlane/metadata/android/{ru-RU,en-US}/changelogs/<versionCode>.txt`, `docs/CHANGELOG.md`, `README.md`, `README.en.md`, `docs/README.md`, `docs/README.en.md`, and `ARCHITECTURE_MAP.md` as needed.

### Optional Pre-Release API 23 / 34 / 35 Emulator Matrix (Phone-Safe)

`scripts/run-local-ci.sh` expects no other ADB devices. When the user's phone is still attached via USB, run the Keystore instrumentation matrix strictly against `emulator-5584`:

1. Build once: `./gradlew --offline assembleDebug assembleDebugAndroidTest`
2. For each API (`23`, `34`, `35`), start `emulator -avd headless_api<API> -port 5584 -no-window -no-audio -no-boot-anim -memory 2048 -cores 2`, and wait for `adb -s emulator-5584 shell getprop sys.boot_completed` == `1`.
3. Target **only** `-s emulator-5584`:
   ```bash
   adb -s emulator-5584 install -r app/build/outputs/apk/debug/app-debug.apk
   adb -s emulator-5584 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
   adb -s emulator-5584 shell am instrument -w \
     -e class dev.sentinel.android.AndroidKeyStoreIntegrationTest \
     dev.sentinel.android.test/androidx.test.runner.AndroidJUnitRunner
   ```
4. Expect `OK (4 tests)`, then run `adb -s emulator-5584 emu kill` before starting the next API. Never run this against the physical phone serial.

## 2. Build Signed Release APK(s)

Source the local signing config (stored outside the repository). Note that Offline mode is controlled by `-Psentinel.offline=true` and **overwrites** `app/build/outputs/apk/release/app-release.apk`, so always build **Offline first**, stage it, then build **Full**:

```bash
source "$HOME/.local/share/sentinel-release/signing.env"
mkdir -p /tmp/sentinel-release-stage

# 1) Offline flavor (zero INTERNET permission)
./gradlew --offline -Psentinel.offline=true assembleRelease
cp app/build/outputs/apk/release/app-release.apk "/tmp/sentinel-release-stage/sentinel-offline-${VERSION}.apk"

# 2) Full flavor (must match ^sentinel-[0-9]+\.[0-9]+\.[0-9]+\.apk$ for docs/obtainium.json)
./gradlew --offline assembleRelease
cp app/build/outputs/apk/release/app-release.apk "/tmp/sentinel-release-stage/sentinel-${VERSION}.apk"
```

Verify both resulting artifacts:
- `compileReleaseArtProfile` and `lintVitalRelease` succeeded (in `app/src/main/baseline-prof.txt`, class rules use `L...;` without `HSP` prefix; method rules use `HSPL...;->**(**)**`).
- Offline APK has **zero** `INTERNET` permission:
  ```bash
  "$ANDROID_HOME/build-tools/34.0.0/aapt2" dump permissions "/tmp/sentinel-release-stage/sentinel-offline-${VERSION}.apk" | grep -i INTERNET
  ```
  (Must return empty.)
- Check APK sizes, signature integrity, and generate `SHA256SUMS.txt`:
  ```bash
  ls -lh "/tmp/sentinel-release-stage/sentinel-${VERSION}.apk" "/tmp/sentinel-release-stage/sentinel-offline-${VERSION}.apk"
  apksigner verify --print-certs "/tmp/sentinel-release-stage/sentinel-${VERSION}.apk"
  apksigner verify --print-certs "/tmp/sentinel-release-stage/sentinel-offline-${VERSION}.apk"
  (cd /tmp/sentinel-release-stage && sha256sum "sentinel-${VERSION}.apk" "sentinel-offline-${VERSION}.apk" > SHA256SUMS.txt)
  ```

## 3. Safe In-Place Deploy to User's Phone (Preserves Keys)

Always install in-place with `-r` (use `-s <phone-serial>` if an emulator is also running) so Keystore-encrypted API keys, profiles, and settings survive intact:

```bash
adb install -r "/tmp/sentinel-release-stage/sentinel-${VERSION}.apk"
```

- **Do NOT run `adb uninstall dev.sentinel.android`.**
- If `INSTALL_FAILED_UPDATE_INCOMPATIBLE` occurs, stop and check which signing key is installed on the phone rather than uninstalling blindly.
- After install, verify the updated `versionCode`/`versionName` (`adb shell dumpsys package dev.sentinel.android | grep -E 'versionCode|versionName'`), launch Sentinel via its active launcher alias (`adb shell monkey -p dev.sentinel.android -c android.intent.category.LAUNCHER 1`), and verify clean startup (`adb logcat -d | grep -E 'FATAL EXCEPTION|ANR in dev\.sentinel\.android' || true`).

## 4. Local GitHub Release (Bypassing CI/CD Quotas)

Only when explicitly requested by the user:

1. Ensure working tree is clean, tag `v<version>` is created on `HEAD`, and both `main` and `v<version>` are pushed to `origin` using the repository's GitHub noreply identity.
2. Release naming & formatting convention:
   - Git tag: `v<version>` (e.g., `v0.2.2`)
   - Release title: `Sentinel <version>` (clean branding — no `Android` and no `v` prefix in the title).
   - Release body: proper Markdown (real newlines, never literal `\n`), zero PII, listing `sentinel-<version>.apk`, `sentinel-offline-<version>.apk`, and `SHA256SUMS.txt`.
3. Publish via GitHub REST API (when `gh` CLI is unavailable):
   - Obtain the GitHub token in-memory via `git credential fill` (host `github.com`, protocol `https`) — **never print or log the token**.
   - Check `GET /repos/<owner>/<repo>/releases/tags/v<version>` first for idempotency; create via `POST /repos/<owner>/<repo>/releases` only if absent.
   - Upload `sentinel-<version>.apk` (matches `docs/obtainium.json` regex `^sentinel-[0-9]+\.[0-9]+\.[0-9]+\.apk$`), `sentinel-offline-<version>.apk`, and `SHA256SUMS.txt` via `uploads.github.com`, with 3–4 retry attempts and backoff to handle transient `SSLEOFError` / network drops.
   - Read back the published release via `GET` to confirm all 3 assets and clean Markdown formatting.
4. Delete `/tmp/sentinel-release-stage` and any temporary release-notes files after publishing.
