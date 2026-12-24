# Changelog

## 0.1.0 — Первый публичный релиз-кандидат / First Release Candidate

Подробное описание релиза: [docs/releases/v0.1.0.md](./releases/v0.1.0.md).

### RU

- **Акустика и защита**: Pure Kotlin FFT-спектроанализатор с историей на «Обзоре» и в «Журнале», раздельные триггеры на ультразвуковые маяки (18–22 кГц, с гейтингом по аппаратной поддержке микрофона) и лай, оценка АЧХ микрофонного тракта с честными границами ФВЧ/инфразвука (`< 20 Гц`), сервис локального маскирования `AudioMaskingService` (`mediaPlayback` с кнопкой «Стоп» в шторке), безопасный дефолт фоновых триггеров `NOTIFY_ONLY` без перехвата переднего экрана.
- **Сотовая сеть и радиопериметр**: модуль оценки шифрования мобильной сети (`0.26`) с источником, доступностью, меткой времени и раскрываемым справочником `A5/0–A5/4` + 3-уровневой моделью (`GSM` / `3G–5G` / `E2EE`); offline-first гибридная проверка БС (Room + зашифрованный `AES-256-GCM` кэш + цепочка `BeaconDB` → `Unwired Labs` / `OpenCellID`); эвристики `2G`/`3G`-даунгрейда и аномального 2G-сигнала; карта БС; 4 профиля приватности радиопериметра.
- **Криптография, PIN, Duress & Guest Mode**: `AES-256-GCM` + `AndroidKeyStore` для журнала, API-ключей и кэша сот; PIN (`PBKDF2-HMAC-SHA256`, 310 000 итераций); опциональный Duress Mode с fail-closed уничтожением ключей и офлайн-восстановлением при старте; опциональный Guest Mode по allowlist; опциональный помощник экстренного контакта без `SEND_SMS`/`READ_CONTACTS`; `FLAG_SECURE` и запрет бэкапов (`allowBackup=false`).
- **UI и UX**: 6 тем (`AMOLED Cobalt` по умолчанию), настройка порядка карточек, ползунки длительностей/пауз/рандомизации, контекстная справка `?` на каждой карточке (RU/EN), отдельный журнал с фильтрами и ретеншеном.
- **CI/CD и приёмка**: `fastCheck` (345 JVM-тестов, JaCoCo >= 80%/80% по критическим классам хранилища, Android Lint), проверка `AndroidKeyStoreIntegrationTest` + `AudioDiagnosticsTest` + `AudioHardwareCapabilitiesInstrumentedTest` на реальном устройстве Android 14 (API 34) и эмуляторе API 34, единый release gate (`verify_release_ref.py`) с поддержкой default-ветки `main` и публикацией подписанных `app-release.apk`, `app-release.aab` и `SHA256SUMS.txt`.

### EN

- **Acoustic Diagnostics & Protection**: Pure Kotlin FFT spectrum analyzer with Overview/Journal history, separate hardware-gated ultrasonic beacon (18–22 kHz) and bark triggers, microphone response evaluation with honest HPF/infrasound (`< 20 Hz`) boundaries, `AudioMaskingService` (`mediaPlayback` foreground service with Stop notification), and non-intrusive `NOTIFY_ONLY` background trigger defaults that never hijack the foreground screen.
- **Cellular Security & Radio Perimeter**: `0.26` mobile-network ciphering assessment with source/availability/timestamp metadata and expandable `A5/0–A5/4` + 3-layer (`GSM` / `3G–5G` / `E2EE`) reference; offline-first hybrid cell verification (Room + encrypted `AES-256-GCM` cache + `BeaconDB` → `Unwired Labs` / `OpenCellID` chain); 2G/3G downgrade & unusually strong 2G heuristics; cell tower map; and 4 Radio Perimeter privacy profiles.
- **Cryptography, PIN, Duress & Guest Mode**: `AES-256-GCM` + `AndroidKeyStore` protection for journal, API keys, and cell cache; `PBKDF2-HMAC-SHA256` (310,000 iterations) PIN lock; optional fail-closed Duress Mode with key revocation and offline startup recovery; optional allowlisted Guest Mode; opt-in emergency contact helper without `SEND_SMS`/`READ_CONTACTS`; `FLAG_SECURE` and backups disabled (`allowBackup=false`).
- **UI & UX**: 6 themes (`AMOLED Cobalt` default), customizable card ordering, range/fixed/randomized duration sliders, per-card `?` plain-language help (RU/EN), and a filterable event journal with retention controls.
- **CI/CD & Verification**: `fastCheck` (345 JVM tests, JaCoCo >= 80%/80% on critical vault classes, Android Lint), hardware-verified `AndroidKeyStoreIntegrationTest` + `AudioDiagnosticsTest` + `AudioHardwareCapabilitiesInstrumentedTest` on a physical Android 14 (API 34) device and API 34 emulator, and default-branch (`main`) release gate publishing signed `app-release.apk`, `app-release.aab`, and `SHA256SUMS.txt`.

---

## 0.1.0-internal — Audit & Hardening History

### RU
- Базовая интеграция аудита (SKW-001–006, SKW-101–114): накопление полного PCM-кадра, ограниченная миграция legacy-журнала (до 1000 записей / 2 МиБ), сохранение ручной PIN-блокировки, ограничение ответов OpenCellID (64 КиБ) и кэша, фиксация SHA-256 Gradle Wrapper 8.9, разделение release/publish jobs и строгая проверка подписей APK/AAB (`apksigner` + `jarsigner -strict`).

### EN
- Initial audit hardening baseline (SKW-001–006, SKW-101–114): full PCM frame accumulation, bounded legacy journal migration (1,000 records / 2 MiB), persistent manual PIN lock, OpenCellID response (64 KiB) and cache bounds, SHA-256 pinned Gradle Wrapper 8.9, split release/publish jobs, and strict APK/AAB signature verification (`apksigner` + `jarsigner -strict`).
