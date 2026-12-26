# Building and Publishing a Signed Release

[Русский](RELEASING.md) · [Distribution](DISTRIBUTION.md) · [CI/CD](CI_CD.en.md) · [Development](DEVELOPMENT.en.md)

All official Sentinel releases (`v0.1.0`–`v0.2.5+`) share one release signing certificate so updates install in-place without wiping your PIN, encrypted journal, or API keys.

- **Signing certificate SHA-256:** `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`
- **GitHub Release title:** `Sentinel <version>` (no `Android` or `v` prefix in the title; git tag stays `v<version>`)
- **Release assets:**
  - `sentinel-<version>.apk` — Full build (matched by [obtainium.json](obtainium.json));
  - `sentinel-offline-<version>.apk` — Zero-Internet build with `android.permission.INTERNET` stripped;
  - `SHA256SUMS.txt` — SHA-256 checksums for all published release files.

## 1. One-Time Signing Setup

Generate the release keystore on a trusted offline machine and keep an encrypted backup in a separate secure location. Never commit keystores, `signing.env`, or passwords to Git.

```bash
keytool -genkeypair -v \
  -keystore sentinel-release.jks \
  -alias sentinel \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

For CI publishing, encode the keystore as a single Base64 line (`base64 -w0 sentinel-release.jks`) and add repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 output of the keystore file |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | `sentinel` (or selected alias) |
| `ANDROID_KEY_PASSWORD` | Private-key password |

## 2. Pre-Release Checklist

1. Bump `versionCode` and `versionName` in [app/build.gradle.kts](../app/build.gradle.kts).
2. Add release notes to `fastlane/metadata/android/{ru-RU,en-US}/changelogs/<versionCode>.txt` and [CHANGELOG.md](CHANGELOG.md).
3. Run verification and builds sequentially (never in one combined Gradle command):
   ```bash
   ./gradlew fastCheck
   ./gradlew assembleRelease
   ./gradlew -Psentinel.offline=true assembleRelease
   ```
4. Verify both APKs with `apksigner verify --print-certs` (exact certificate SHA-256 match) and confirm `android.permission.INTERNET` is absent from `sentinel-offline-<version>.apk`.
5. Run `AndroidKeyStoreIntegrationTest` (`scripts/run-local-ci.sh`) and verify in-place `adb install -r` upgrades on a test device without losing PIN/keys.

## 3. Publishing

Releases are published only with explicit owner approval on a verified `main` tip.

- **Via CI (`.github/workflows/release.yml`):** Triggered by an annotated `vMAJOR.MINOR.PATCH` tag (`git tag -a v0.2.5 -m "Sentinel 0.2.5"`). Before reading secrets, `tools/verify_release_ref.py` validates the tag, `versionName`, `main` tip, and latest successful Android CI run (`build`, `vault-instrumented`, `audio-api23`, `release-validation`). A separate `publish` job uploads verified artifacts and `SHA256SUMS.txt`.
- **Via local signed release (owner workflow):** After passing `fastCheck`, `apksigner` verification, and generating `SHA256SUMS.txt` for `sentinel-<version>.apk` and `sentinel-offline-<version>.apk`, push the annotated tag `v<version>` and publish through the GitHub API/CLI.

## 4. Key Custody

The signing key defines the app's long-term update identity. Restrict access to keystores and CI secrets, maintain an encrypted offline backup, and never rotate the key casually.
