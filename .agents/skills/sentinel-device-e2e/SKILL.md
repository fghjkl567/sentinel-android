---
name: sentinel-device-e2e
description: >-
  Run instrumentation tests (AndroidKeyStoreIntegrationTest, AudioDiagnosticsTest,
  AudioHardwareCapabilitiesInstrumentedTest) and focus-guarded UI E2E checks on a
  physical Android device attached via ADB for Sentinel Android. Use when the user
  asks to test the app on a connected phone, debug UI automation drifting into
  system settings/notifications, or verify FLAG_SECURE and hardware capabilities
  on real Android hardware.
---

# Sentinel Physical Device E2E & Instrumentation Runbook

Use this workflow whenever verifying Sentinel Android on a real USB-connected Android device.

## Prerequisites

1. Load the local QA environment before Gradle/ADB commands if present:
   ```bash
   [[ -f "$HOME/.local/share/sentinel-qa/env.sh" ]] && source "$HOME/.local/share/sentinel-qa/env.sh"
   ```
2. Verify target device state (`device`, not `unauthorized` or `offline`) and awake status:
   ```bash
   adb devices
   adb shell dumpsys power | grep -E 'mWakefulness='
   ```
   - When both a physical phone and an emulator (such as `emulator-5584`) are attached simultaneously, pass `-s <phone-serial>` to **every** phone-targeted `adb` command below and `-s emulator-5584` to every emulator/Keystore command (never record the real device serial in replies, reports, docs, or commits).
   - If `mWakefulness=Asleep`, ask the user to unlock the screen instead of tapping blindly.

## 1. Clean Install & Permissions (OEM-Safe)

Many OEM Android 14+ builds block `adb shell pm clear` and `adb shell pm grant` with `SecurityException` unless "Disable permission monitoring" is enabled.

- **Do not rely on `pm clear` or `pm grant`.**
- **Preserve user API keys & settings on a daily-driver phone**:
  1. First inspect whether the installed app is a release build (not debuggable):
     ```bash
     adb shell dumpsys package dev.sentinel.android | grep -E 'versionName|flags=\['
     ```
     If `DEBUGGABLE` is **absent**, the phone runs a **signed Release APK**.
  2. **NEVER run `adb uninstall dev.sentinel.android`** unless the user explicitly authorized a wipe (and exported a `.skeys` backup first).
  3. For Release-installed devices, build and update **in-place** using the signed Release APK (see `sentinel-release` skill):
     ```bash
     adb install -r app/build/outputs/apk/release/app-release.apk
     adb shell dumpsys package dev.sentinel.android | grep -E 'versionCode|versionName'
     ```
  4. Only on a dedicated debug/test device (or after explicit user consent), uninstall and reinstall the debug APK:
     ```bash
     ./gradlew --offline assembleDebug assembleDebugAndroidTest
     adb uninstall dev.sentinel.android || true
     adb install -r app/build/outputs/apk/debug/app-debug.apk
     ```
- Grant runtime permissions (microphone, notifications, phone/location) via the in-app permission dialogs or ask the user to confirm on screen.

## 2. Full Instrumentation Suite (Hardware TEE + Mic)

**Warning:** Running `AndroidKeyStoreIntegrationTest` requires a debug-signed app and **deletes Keystore keys and app preferences**. Never run this on a user's release-installed phone without explicit confirmation and an exported `.skeys` backup. To run `AndroidKeyStoreIntegrationTest` while the user's phone stays attached, launch headless AVDs on port `5584` and target strictly `adb -s emulator-5584` (see `sentinel-release` skill).

Run all instrumentation + `deviceTest` tests directly on the device:

```bash
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w dev.sentinel.android.test/androidx.test.runner.AndroidJUnitRunner
```

Expected: `OK (6 tests)` covering `AndroidKeyStoreIntegrationTest` (4), `AudioDiagnosticsTest` (1), and `AudioHardwareCapabilitiesInstrumentedTest` (1).

## 3. Focus-Guarded Live UI E2E Walkthrough

Live Compose Canvas screens (audio spectrum), animations, and background alerts can cause `uiautomator` dumps to fail (exit `137` or `255`), transiently return an empty `mCurrentFocus=`, or hijack focus into system dialogs/settings.

1. Clear `logcat` before starting and launch the main activity:
   ```bash
   adb logcat -c
   adb shell monkey -p dev.sentinel.android -c android.intent.category.LAUNCHER 1
   ```
2. **Mandatory focus guard before EVERY tap or swipe**:
   ```bash
   adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'
   ```
   - If `mCurrentFocus=` is transiently empty or `null` during a Compose/window animation or dropdown dismissal, retry 2–3 times (0.4–0.5 s apart) before deciding it drifted.
   - Compose `DropdownMenu` popups temporarily report `mCurrentFocus=... Всплывающее окно` or `PopupWindow`; treat that as valid **only** when `mFocusedApp` still contains `dev.sentinel.android` (including Discreet Mode aliases like `MainActivityAlias...`).
   - Abort or recover via `KEYCODE_BACK` / relaunch if focus leaves `dev.sentinel.android` (e.g., user switched apps, screen locked into `NotificationShade`, or system settings opened).
   - If the app itself triggered a focus jump (e.g., into Airplane/Wireless settings while in foreground), treat it as an **app bug**, fix the app logic, and retest.
3. **Reliable UI hierarchy dump on animated Canvas screens**:
   - Always pass `--compressed` and retry up to 5–6 times with short pauses (handles both exit `137` and exit `255`):
     ```bash
     adb shell uiautomator dump --compressed /sdcard/ui.xml
     ```
   - **Compose `RowSwitch` toggles**: tapping the horizontal center of a `RowSwitch` row can miss the `Switch` thumb. Locate the `checkable` node by Y-offset next to its label, tap near its right edge (`right - 70`), and verify the resulting `checked` state / status pill text (`Активен` / `ВКЛ` / `Выкл`) in a follow-up dump.
   - **Collapsed `ReorderableCardSlot` cards**: on a daily-driver phone, cards such as `Безопасность сотовой сети` or `Гигиена устройства` may be collapsed by the user (`▾`). Before assuming content is absent or scrolling past, check for a `▾` chevron on the same Y-band (`abs(cy - card_cy) < 90`), tap it to expand, verify spoilers/controls, and restore a tidy state.
   - **Screen lock & keep-awake safety**: if `uiautomator` returns zero `dev.sentinel.android` nodes (device timed out/locked), abort immediately and ask the user to unlock—never send blind taps. When keeping the screen awake during a long run, tap only an inert non-clickable margin after verifying focus is inside `dev.sentinel.android`.
   - **Never capture public docs screenshots on a daily-driver phone**: production phones have `FLAG_SECURE` active (black `screencap`) and real carrier/GPS/Cell ID/key PII. Use the `sentinel-docs-screenshots` skill on clean AOSP `-s emulator-5584` instead.
   - **Layout & viewport checks under `FLAG_SECURE`**: on release-signed phones, `adb exec-out screencap -p` produces a black image by design. Never disable `FLAG_SECURE` for QA; inspect layout geometry, clipping, overlaps, and Canvas viewport height directly from `uiautomator dump --compressed` XML bounds on the phone, and use `-s emulator-5584` (`sentinel-docs-screenshots`) when visual PNG inspection is required.
4. **Verify security & stability invariants**:
   - `FLAG_SECURE` active on app window:
     ```bash
     adb shell dumpsys window windows | grep -A 6 'dev.sentinel.android'
     ```
     Confirm `SECURE` is present in window flags.
   - **Microphone contention & live ultrasonic trigger verification (Android 10+)**:
     - Two apps cannot share active unmuted microphone capture on Android 10+. Check active sessions before blaming DSP:
       ```bash
       adb shell dumpsys audio | grep -A 15 "RecordActivityMonitor dump time"
       ```
       Confirm `dev.sentinel.android` shows `silenced:false` and note the active source (`UNPROCESSED` vs `MIC`, `48000Hz`).
     - To test live ultrasonic FSK detection + white-noise masking from host speakers, generate a short 48 kHz FSK WAV (`18.1 ↔ 18.75 kHz`) in scratch, check host volume with `pactl get-sink-volume @DEFAULT_SINK@` (never raise host speaker volume without user consent), play via `pw-play`, and verify `AudioPlaybackConfiguration ... state:started` for Sentinel's UID in `adb shell dumpsys audio`, followed by clean stop after the burst.
   - Dual-SIM cellular visibility on Wi-Fi (when SIM is inserted and Location is ON): verify the Network tab reports serving/neighbor cells rather than an empty list.
   - **Android 10+ OS Location gate check**: before diagnosing an empty cellular list, check `adb shell settings get secure location_mode`. When `0`, Android OS returns empty `getAllCellInfo()` for all non-root apps even without GPS; verify Sentinel shows the actionable Location banner and refreshes on `ON_RESUME`.
   - **Rotation, Landscape, Subtabs & IME regression pass**:
     - Lock rotation explicitly (`adb shell settings put system accelerometer_rotation 0`, then `adb shell wm user-rotation lock 1` for Landscape and `lock 0` for Portrait) and verify:
       1. Active tab, Settings subcategory, and search queries survive rotation without re-triggering startup permission dialogs.
       2. Landscape Map Canvas keeps usable height (no collapsed viewport under stacked headers).
       3. Subtab chips (e.g., `Сеть → Карта`) stay on the target tab instead of jumping to `Обзор`.
       4. Opening the soft keyboard hides `bottomBar`, and whitespace-only input in `TabSearchBar` is ignored.
   - **PID-scoped logcat & `StrictMode` leak triage**:
     - Always resolve Sentinel's PID (`adb shell pidof dev.sentinel.android`) before attributing `A resource failed to call release.` / `CloseGuard` lines (OEM `com.android.systemui` frequently logs these on its own PID).
     - For authoritative closable-resource leak verification without OEM noise, verify against clean AOSP `-s emulator-5584`.
   - Zero crashes or ANRs in `logcat`:
     ```bash
     adb logcat -d | grep -E 'FATAL EXCEPTION|ANR in dev\.sentinel\.android' || true
     ```

## 4. Mandatory Cleanup

After verification finishes, leave the user's phone clean:

```bash
adb uninstall dev.sentinel.android.test || true
adb shell rm -f /sdcard/ui.xml
adb shell wm user-rotation free
adb shell settings put system accelerometer_rotation 1 # restore prior user setting if changed
```

Never record the device's model name, serial number, phone numbers, real GPS coordinates (e.g., from Journal UI dumps), or real Cell IDs in replies, reports, docs, or commits.
