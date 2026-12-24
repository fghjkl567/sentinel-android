# ADR: Оценка отдельного legacy-клиента для Android 4.4 (API 19)

[English](ADR_API19_LEGACY_EVALUATION.en.md) · [Roadmap](ROADMAP.md) · [App Lock Security](APP_LOCK_SECURITY.md)

## Контекст

В разделе совместимости плана разработки поставлена задача оценить возможность выпуска отдельного клиента Sentinel для Android 4.4 KitKat (API 19) на классических `android.view.View` с блокирующим чтением `AudioRecord`, указав реальные ограничения защиты и сохранив модель безопасности основного приложения (`minSdk 23`).

## Технические и криптографические ограничения API 19

| Область | Основное приложение (`minSdk 23+`) | Android 4.4 (`API 19`) | Влияние на модель безопасности |
|---|---|---|---|
| **Android Keystore (AES-GCM / HMAC)** | Неэкспортируемые ключи `AES-256-GCM` и `HmacSHA256` через `KeyGenParameterSpec` (TEE/StrongBox) | Поддерживаются только `RSA` (обёртки); симметричные ключи AES/HMAC в Keystore появились только с API 23 | Невозможно использовать текущую схему `EncryptedVaultStore` / `VaultKeyManager` без программного fallback или RSA-обёртки; риск ослабления защиты ключей at rest |
| **Разрешения времени выполнения** | Явные runtime-разрешения (`RECORD_AUDIO`, `ACCESS_FINE_LOCATION`) с отзывом | Только install-time разрешения | Нарушается принцип минимальных разрешений по запросу и явного согласия перед активацией датчиков |
| **Защита от бэкапов** | `noBackupFilesDir` (API 21+) + `dataExtractionRules` | `noBackupFilesDir` отсутствует на API 19 | Хранилище попадает в общий `filesDir`; требуется ручная изоляция, выше риск утечки через ADB/OEM backup |
| **Сеть / TLS** | TLS 1.2/1.3 по умолчанию | TLS 1.2 на API 19 выключен по умолчанию в `SSLSocketFactory` | Небезопасное соединение к внешним API (OpenCellID/BeaconDB) без кастомного `SSLSocketFactory` / Conscrypt |
| **UI и аудиопоток** | Jetpack Compose + неблокирующий/управляемый `AudioRecord` + `AudioDeviceInfo` (API 23+) | Только Android Views + блокирующий `AudioRecord.read(...)`, нет `AudioDeviceInfo` и `activeRecordingConfigurations` | Нет контроля аудиомаршрута (`Mic-Lock`), нет определения сторонней записи, нет `UNPROCESSED` (API 24+) |

## Архитектурное решение

1. **Основное приложение остаётся на `minSdk 23`** — модель безопасности (`KeyGenParameterSpec`, `noBackupFilesDir`, runtime-разрешения, `AudioDeviceInfo`, `FLAG_SECURE`, Duress key revocation) **не ослабляется** ради обратной совместимости с API 19.
2. Если в будущем потребуется поддержка устаревших устройств Android 4.4 (API 19), она должна реализовываться **исключительно как отдельный изолированный модуль/артефакт** (`:legacy-api19`, Android Views, строго офлайн-сборка без `INTERNET`, блокирующее чтение `AudioRecord` только для базового RMS/FFT без обещаний Keystore AES-GCM, без хранения чувствительного журнала и с явным баннером ограничений платформы).
3. Чистая бизнес-логика DSP (`:core:model` — `SpectrumAnalyzer`, `PcmFrameBuffer`, `AudioLevelSummary`) уже отделена от Android SDK и пригодна для переиспользования без изменения безопасности основного APK.
