---
name: sentinel-release
description: >-
  Build, verify, and deploy signed Release APKs (Full and Offline flavors) for
  Sentinel Android, and publish local GitHub Releases without CI/CD when
  explicitly requested. Use when building app-release.apk, updating a
  release-signed phone in-place without losing API keys, verifying R8/ART
  Baseline Profile compilation, or cutting a GitHub Release.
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
```

Confirm:
- JaCoCo line >= 80% and branch >= 80% (tasks not skipped).
- Android Lint reports 0 errors.

## 2. Build Signed Release APK(s)

Source the local signing config (stored outside the repository) and assemble Release:

```bash
source "$HOME/.local/share/sentinel-release/signing.env"
./gradlew --offline assembleRelease
```

Optional zero-`INTERNET` flavor (when producing paired release artifacts):

```bash
./gradlew --offline assembleOfflineRelease
```

Verify the resulting artifact:
- `compileReleaseArtProfile` succeeded (in `app/src/main/baseline-prof.txt`, class rules use `L...;` without `HSP` prefix; method rules use `HSPL...;->**(**)**`).
- Check APK size and signature integrity:
  ```bash
  ls -lh app/build/outputs/apk/release/app-release.apk
  apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
  ```

## 3. Safe In-Place Deploy to User's Phone (Preserves Keys)

Always install in-place with `-r` so Keystore-encrypted API keys, profiles, and settings survive intact:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

- **Do NOT run `adb uninstall dev.sentinel.android`.**
- If `INSTALL_FAILED_UPDATE_INCOMPATIBLE` occurs, stop and check which signing key is installed on the phone rather than uninstalling blindly.
- After install, launch `dev.sentinel.android/.MainActivity` and verify clean startup (`adb logcat -d | grep -E 'FATAL EXCEPTION|ANR in dev\.sentinel\.android' || true`).

## 4. Local GitHub Release (Bypassing CI/CD Quotas)

Only when explicitly requested by the user:

1. Ensure working tree is clean and `HEAD` is pushed to `origin/main` using the repository's GitHub noreply identity.
2. Release naming convention:
   - Git tag: `v<version>` (e.g., `v0.1.0`)
   - Release title: `Sentinel <version>` (clean branding — no `Android` and no `v` prefix in the title).
3. Publish or update via `gh release`:
   ```bash
   gh release create "v<version>" app/build/outputs/apk/release/app-release.apk \
     --title "Sentinel <version>" \
     --notes-file /tmp/release-notes.md
   ```
   (Add `app/build/outputs/apk/offlineRelease/app-offline-release.apk` as a second asset when shipping paired builds.)
4. Delete any temporary release-notes file in `/tmp` after publishing.
