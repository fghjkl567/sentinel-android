#!/usr/bin/env bash
# Only use a disposable emulator: the Keystore tests delete the app's test keys.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
api=${SENTINEL_API:-34}
case "$api" in
  23|34|35) ;;
  *) echo "SENTINEL_API must be 23, 34 or 35" >&2; exit 2 ;;
esac
avd="headless_api$api"
image="system-images;android-$api;default;x86_64"
port=5584
export ANDROID_SERIAL="emulator-$port"
gradle=(./gradlew)
if [[ ${1:-} == --offline ]]; then
  gradle+=(--offline)
  shift
fi
if (( $# )); then
  echo "Usage: $0 [--offline]" >&2
  exit 2
fi

start=$SECONDS
"${gradle[@]}" fastCheck
echo "fastCheck: $((SECONDS-start)) s"
emulator -accel-check
if ! emulator -list-avds | grep -Fx "$avd" >/dev/null; then
  if [[ ! -f "$ANDROID_HOME/system-images/android-$api/default/x86_64/system.img" ]]; then
    echo "Install the AOSP image first: sdkmanager '$image'" >&2
    exit 1
  fi
  avdmanager create avd -n "$avd" -k "$image" -d pixel_2 <<< no
fi

devices() { adb devices | awk 'NR > 1 && NF >= 2 {print $1}'; }
connected=$(devices)
if [[ -n "$connected" ]]; then
  echo "Disconnect other ADB devices before running these destructive test fixtures." >&2
  exit 1
fi

mkdir -p build
log=$(mktemp "build/$avd.XXXXXX")
echo "Emulator log: $log"
pid=
cleanup() {
  local status=$?
  trap - EXIT INT TERM
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    if [[ $(timeout 5 adb -s "$ANDROID_SERIAL" emu avd name 2>/dev/null | tr -d '\r' | sed -n '1p') == "$avd" ]]; then
      timeout 10 adb -s "$ANDROID_SERIAL" emu kill || true
      for _ in {1..20}; do
        kill -0 "$pid" 2>/dev/null || break
        sleep 1
      done
    fi
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
  fi
  if (( status )); then tail -n 20 "$log" >&2; fi
  echo "Local CI: $((SECONDS-start)) s, exit $status"
  exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
emulator -avd "$avd" -port "$port" -accel on -cores 2 -memory 2048 \
  -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect \
  >"$log" 2>&1 &
pid=$!

deadline=$((SECONDS + 600))
until timeout 10 adb -s "$ANDROID_SERIAL" wait-for-device &&
      [[ $(timeout 8 adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r') == 1 ]] &&
      timeout 8 adb -s "$ANDROID_SERIAL" shell pm path android | grep '^package:' >/dev/null; do
  if ! kill -0 "$pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo "Emulator failed to boot" >&2
    exit 1
  fi
  sleep 2
done
if [[ $(devices) != "$ANDROID_SERIAL" ||
      $(adb -s "$ANDROID_SERIAL" emu avd name | tr -d '\r' | sed -n '1p') != "$avd" ||
      $(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tr -d '\r') != "$api" ||
      $(adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abi | tr -d '\r') != x86_64 ]]; then
  echo "Unexpected ADB target, AVD name, API or ABI" >&2
  exit 1
fi

# The separate real-microphone smoke test stays available to device CI.
"${gradle[@]}" connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.sentinel.android.AndroidKeyStoreIntegrationTest
