# Building and publishing a signed release

Before reading signing credentials, the workflow checks the tag, version and latest push CI for the exact default-branch (`main`) tip. The required jobs are `build`, `vault-instrumented`, `audio-api23` and `release-validation`. Local checks cannot satisfy this gate.

## One-time signing setup

Generate the release keystore on a trusted offline machine. Keep at least one encrypted backup in a separate secure location.

```bash
keytool -genkeypair -v \
  -keystore sentinel-release.jks \
  -alias sentinel \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

Do not commit `sentinel-release.jks` or its passwords to Git.

Encode the keystore as one Base64 line:

- Linux: `base64 -w0 sentinel-release.jks`
- macOS: `base64 < sentinel-release.jks | tr -d '\n'`

In GitHub, open **Settings → Secrets and variables → Actions** and create these repository secrets:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 output of the keystore file |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | `sentinel` (or the alias selected above) |
| `ANDROID_KEY_PASSWORD` | Private-key password |

The workflow decodes the keystore into the ephemeral runner's temporary directory. The file is not committed or uploaded as an artifact.

## Publish

Only after RC acceptance, physical-device and same-signature upgrade checks, verified production signing and explicit owner approval, create a version tag on the approved commit. The workflow is triggered by matching `v*` tags, but the release ref gate requires a stable `vMAJOR.MINOR.PATCH` tag matching versionName, the exact current default-branch (`main`) tip and a successful latest Android CI push run with all four required jobs. It checks these before signing secrets are read. This does not replace protected branches/tags or an approval-protected signing environment. Do not push a test tag to exercise CI. Example for an authorized future release:

```bash
git tag -a v0.1.0 -m "Sentinel Android v0.1.0"
git push origin v0.1.0
```

The read-only `release` job calls `tools/build_signed_release.sh` via Gradle Wrapper 8.9, with build cache and parallel execution, no `clean` or configuration cache. It runs `testReleaseUnitTest`, `lintRelease`, `assembleRelease` and `bundleRelease`, verifies the APK/AAB, creates `SHA256SUMS.txt`, and stages curated release notes from `docs/releases/<tag>.md`. The key is removed before artifact upload. Only the separate tag-only `publish` job has `contents: write`; it downloads the verified files, rechecks the manifest, and publishes the release with `app-release.apk`, `app-release.aab` and `SHA256SUMS.txt`.

## Key custody

The signing key is part of the app's long-term update identity. Restrict access to the GitHub Actions secrets, keep an encrypted offline backup, and never rotate or replace the keystore casually. Anyone with repository write access and access to the signing secrets can publish an update under the same signing identity.

A release is not considered successful until the tag workflow completes successfully and the APK/AAB signatures and installation/update path have been verified on physical devices.

## Signature validation

CI exercises release APK/AAB using an ephemeral key, without production secrets or publishing. The tag workflow runs `tools/verify_release.sh`: APK verification with `apksigner`, certificate comparison with the configured alias, AAB verification with `jarsigner -strict`, and SHA-256 output before publishing. The temporary keystore is removed even on failure. Ephemeral-key validation does not establish production-key availability or identity.
