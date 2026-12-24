#!/usr/bin/env bash
# Common release build for disposable CI keys and tag-triggered production signing.
set -euo pipefail
export LC_ALL=C
: "${ANDROID_KEYSTORE_PATH:?missing keystore path}"
: "${ANDROID_KEYSTORE_PASSWORD:?missing keystore password}"
: "${ANDROID_KEY_ALIAS:?missing signing alias}"
: "${ANDROID_KEY_PASSWORD:?missing key password}"
test -s "$ANDROID_KEYSTORE_PATH"
keytool -list -keystore "$ANDROID_KEYSTORE_PATH" \
  -storepass:env ANDROID_KEYSTORE_PASSWORD -alias "$ANDROID_KEY_ALIAS" >/dev/null

# Only dependency/task cache is reused. Never persist signing configuration.
./gradlew --no-daemon --build-cache --parallel --no-configuration-cache \
  :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
bash tools/verify_release.sh

# The verifier requires exactly one APK/AAB and matches the configured signing key.
mkdir -p release-assets
cp app/build/outputs/apk/release/app-release.apk release-assets/
cp app/build/outputs/bundle/release/app-release.aab release-assets/
(
  cd release-assets
  sha256sum app-release.apk app-release.aab > SHA256SUMS.txt
  sha256sum --check --strict SHA256SUMS.txt
)
