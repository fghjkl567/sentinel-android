---
name: sentinel-docs-screenshots
description: >-
  Update Sentinel Android bilingual documentation (Russian primary *.md +
  English *.en.md) and capture fresh Zero-PII bilingual UI screenshots on a
  clean AOSP emulator (-s emulator-5584). Use when refreshing README/docs,
  re-capturing docs/screenshots PNGs, or auditing GitHub badges and Zero-PII
  hygiene before merging a docs branch.
---

# Sentinel Bilingual Docs & Zero-PII Screenshot Runbook

Use this workflow when updating Sentinel Android documentation or regenerating the 18 bilingual repository screenshots (`9 RU` + `9 EN`).

## 1. Branch & Bilingual Documentation Rules

1. Always work on a dedicated `docs/...` branch (never rewrite docs directly on `main` without review).
2. Keep the repository's unified naming scheme:
   - **Primary Russian**: `README.md`, `docs/*.md`
   - **English mirror**: `README.en.md`, `docs/*.en.md`
   - Never create `*.ru.md` duplicate files.
3. For `README.md` / `README.en.md` prose, apply the plain-language and zero-AI-tells rules from `copywriting` / `copy-editing` (skip sales/FOMO boilerplate and never invent metrics; keep Sentinel's honest open-source tone):
   - Benefit-first, scannable, human voice — zero corporate fluff, zero AI tells, and no awkward/crude phrasing.
   - Link `docs/screenshots/*.png` in Russian docs and `docs/screenshots/en/*.png` in English docs.
4. **GitHub Camo badge hygiene**:
   - Any `shields.io` badge URL containing Cyrillic must be RFC-3986 percent-encoded (pure ASCII URL).
   - Verify HTTP `200` on every badge URL before merging.
5. **Zero-PII & repo hygiene**:
   - Zero device models/serials, local home paths/usernames, carrier names, real Cell IDs, real GPS coordinates, API keys, or third-party pentest distro names.
   - Never commit temporary AI checkpoints, scratch scripts, or benchmark reports.

## 2. Clean Zero-PII Bilingual Emulator Screenshots (`-s emulator-5584`)

**Never** capture public documentation screenshots from a daily-driver physical phone (`FLAG_SECURE` blocks `screencap` and the phone holds real PII), and **never** disable `FLAG_SECURE` in app code to take screenshots.

### Setup

1. Load QA environment if present (`$HOME/.local/share/sentinel-qa/env.sh`) and build a fresh debug APK (`./gradlew --offline assembleDebug`).
2. Start a clean headless AOSP API 34 emulator (`1080×2280`) strictly on port `5584`:
   ```bash
   emulator -avd headless_api34 -port 5584 -no-window -no-audio -no-boot-anim -memory 2048 -cores 2
   ```
   Wait for `adb -s emulator-5584 shell getprop sys.boot_completed` == `1`, then install strictly with `-s emulator-5584`:
   ```bash
   adb -s emulator-5584 install -r app/build/outputs/apk/debug/app-debug.apk
   ```
3. Switch app locale cleanly between RU (`docs/screenshots/`) and EN (`docs/screenshots/en/`):
   ```bash
   adb -s emulator-5584 shell am force-stop dev.sentinel.android
   adb -s emulator-5584 shell cmd locale set-app-locales dev.sentinel.android --locales ru-RU # or en-US
   adb -s emulator-5584 shell am start -W -n dev.sentinel.android/.MainActivityAliasDefault
   ```
4. Capture via `adb -s emulator-5584 exec-out screencap -p`.

### Required 9-Screen Set per Locale (18 PNGs Total)

Capture both `docs/screenshots/<name>.png` (RU) and `docs/screenshots/en/<name>.png` (EN):
`home`, `triggers`, `hacker`, `acoustic`, `cellular`, `map`, `journal`, `modules`, `settings`.

### Known Compose Framing Pitfalls (`1080×2280`)

- **Bottom navigation taps**: tap icon+label center (`y=2045`), not the lower text edge (`y=2089`), which can miss on cold start.
- **Network tab (`cellular.png` vs `map.png`)**: the Network tab opens on the `Карта` / `Map` chip by default. Explicitly tap the `Сотовая` / `Cellular` chip before capturing `cellular.png`, then switch back to `Карта` / `Map` for `map.png` so the two images are never swapped or duplicated.
- **Triggers screen (`triggers.png`)**: inside `Мониторинг и триггеры` / `Monitoring & triggers`, explicitly tap the `УЗ-триггер` / `Ultrasonic` chip before capturing (otherwise the screen stays on *Фон и старт*).
- **Theme reset**: after capturing `hacker.png` (`Хакерская` / `Hacker Matrix` palette), restore `AMOLED Кобальт` / `AMOLED Cobalt` before finishing.

## 3. Mandatory Visual Audit & Cleanup

1. Inspect **every** captured PNG with `read_file` before committing:
   - Verify exact locale (no mixed RU/EN strings), crisp framing, no swapped `cellular`/`map`, no clipped UI, and zero PII.
2. Delete unused legacy PNGs so `docs/screenshots/` contains only actively linked assets.
3. Clean up emulator state and shut down `emulator-5584`:
   ```bash
   adb -s emulator-5584 shell rm -f /sdcard/sentinel_ui.xml /sdcard/ui.xml
   adb -s emulator-5584 emu kill
   ```
