#!/usr/bin/env bash
# Verify one APK and one AAB against the selected keystore; never print passwords.
set -euo pipefail
shopt -s nullglob
: "${ANDROID_KEYSTORE_PATH:?missing keystore path}"
: "${ANDROID_KEYSTORE_PASSWORD:?missing keystore password}"
: "${ANDROID_KEY_ALIAS:?missing signing alias}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${sdk:?Android SDK is not configured}"
apksigner="$(find "$sdk/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
[[ -n "$apksigner" && -x "$apksigner" ]] || { echo "apksigner not found" >&2; exit 1; }
apks=(app/build/outputs/apk/release/*.apk)
bundles=(app/build/outputs/bundle/release/*.aab)
[[ ${#apks[@]} -eq 1 && ${#bundles[@]} -eq 1 ]] || { echo "Expected exactly one release APK and AAB" >&2; exit 1; }
expected="$(keytool -exportcert -keystore "$ANDROID_KEYSTORE_PATH" -storepass:env ANDROID_KEYSTORE_PASSWORD -alias "$ANDROID_KEY_ALIAS" | sha256sum | awk '{print $1}')"
report="$("$apksigner" verify --verbose --print-certs "${apks[0]}")"
printf '%s\n' "$report"
mapfile -t signers < <(printf '%s\n' "$report" | awk -F ': ' '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print tolower($2)}')
[[ ${#signers[@]} -eq 1 && "${signers[0]}" == "$expected" ]] || { echo "APK signing certificate mismatch" >&2; exit 1; }
jarsigner -verify -strict -keystore "$ANDROID_KEYSTORE_PATH" -storepass:env ANDROID_KEYSTORE_PASSWORD "${bundles[0]}" "$ANDROID_KEY_ALIAS"
echo "Verified APK and AAB against configured signing alias"
sha256sum "${apks[0]}" "${bundles[0]}"
