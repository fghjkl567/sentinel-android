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
# Recent build-tools report scheme-specific signers (e.g. V2 Signer);
# older versions report Signer #1. Require one signer and compare every
# reported certificate, including repeated identical scheme fingerprints.
if ! printf '%s\n' "$report" | awk -v expected="$expected" '
    /^Number of signers:/ {
        count_lines++
        if ($0 !~ /^Number of signers:[[:space:]]+1[[:space:]]*$/) bad = 1
    }
    /certificate SHA-256 digest:/ {
        if ($0 !~ /^(Signer #1|V[0-9.]+ Signer( #1)?):? certificate SHA-256 digest:/) bad = 1
        value = $0
        sub(/^.*certificate SHA-256 digest:[[:space:]]*/, "", value)
        sub(/[[:space:]]+$/, "", value)
        seen++
        if (length(value) != 64 || value !~ /^[[:xdigit:]]+$/ || tolower(value) != expected) bad = 1
    }
    END { exit !(count_lines == 1 && seen > 0 && !bad) }
'; then
    echo "APK signing certificate mismatch or unrecognized signer report" >&2
    exit 1
fi
jarsigner -verify -strict -keystore "$ANDROID_KEYSTORE_PATH" -storepass:env ANDROID_KEYSTORE_PASSWORD "${bundles[0]}" "$ANDROID_KEY_ALIAS"
echo "Verified APK and AAB against configured signing alias"
sha256sum "${apks[0]}" "${bundles[0]}"
