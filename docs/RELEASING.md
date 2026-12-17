# Building and publishing a signed release

> **Do not publish using this guide before rollout approval.** Current branches contain different release.yml variants. Hardened integration requires a stable tag on current master tip and latest successful master push CI with all four mandatory jobs. See [CI/CD](CI_CD.en.md) and [acceptance](RELEASE_ACCEPTANCE.en.md). Legacy workflow does not enforce these gates.

The repository has a tag-triggered workflow at `.github/workflows/release.yml`. Pushing a tag such as `v0.1.0` runs unit tests, Android Lint, and produces a signed APK and AAB before creating a GitHub Release.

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

After the signing secrets are configured and verified, push a version tag:

After approved hardened workflow integration, full acceptance of the exact SHA, protected-ref verification and explicit owner approval, the tag must match versionName and point to the verified current master tip. Do not create a tag prematurely; publication commands are intentionally not presented as an automatic next step.

The workflow runs `testReleaseUnitTest`, `lintRelease`, `assembleRelease` and `bundleRelease`. It then attaches the signed APK and AAB to the GitHub Release.

## Key custody

The signing key is part of the app's long-term update identity. Restrict access to the GitHub Actions secrets, keep an encrypted offline backup, and never rotate or replace the keystore casually. Anyone with repository write access and access to the signing secrets can publish an update under the same signing identity.

A release is not considered successful until the tag workflow completes successfully and the APK/AAB signatures and installation/update path have been verified on physical devices.
