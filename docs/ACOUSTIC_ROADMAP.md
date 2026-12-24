# Порядок разработки и акустическая безопасность Sentinel

**Актуальные доказательства:** [контрольная точка релиза](RELEASE_ACCEPTANCE.md#актуальная-контрольная-точка-2026-12-18) и [CI/CD](CI_CD.md). База ниже историческая; последующие результаты относятся только к соответствующему артефакту.

Обновлено: 2026-12-17. **Проектное предложение, не отметка о реализации.** Основной [Roadmap](ROADMAP.md) сохраняет исходные задачи и статусы. Этот документ уточняет зависимости и критерии приёмки. [English](ACOUSTIC_ROADMAP.en.md).

## Историческая контрольная точка и постоянные приоритеты

- main: d87f8c4; dev/0.2-diagnostics: e5bbb19, [CI 50138415768](https://github.com/fghjkl567/sentinel-android/actions/runs/50138415768) success.
- integration/0.1.0-audit: a48f12b, [PR #5](https://github.com/fghjkl567/sentinel-android/pull/5) draft, [CI 50142934076](https://github.com/fghjkl567/sentinel-android/actions/runs/50142934076) success. PR #6 (OpenCellID bounds) отдельно; не считать слитыми.
- qa/device-matrix: 93bd944, [CI 50144904362](https://github.com/fghjkl567/sentinel-android/actions/runs/50144904362) failure: build и api35-modern success, api36-wide failure на шаге установки точного APK и проверки виртуального устройства. По [логу api36-wide](https://github.com/fghjkl567/sentinel-android/actions/runs/50144904362/job/154628393222) подготовка Google APIs Intel x86_64 System Image завершилась `Error on ZipFile unknown archive`, затем ADB: `could not connect to TCP port 5554: Connection refused`. Классификация: инфраструктурная ошибка подготовки/запуска эмулятора до проверки APK, не подтверждённая ошибка приложения. Требуется повтор на исправном образе с проверкой завершения загрузки и установкой того же APK; API 36 остаётся NOT VERIFIED. Физические устройства и production APK не подтверждены.
- Документационный PR #7: [CI 50149913324](https://github.com/fghjkl567/sentinel-android/actions/runs/50149913324) success для предыдущего head 370eb13; build и vault-instrumented прошли, audio-api23 и internal-smoke были skipped. Debug-артефакт опубликован для тестового merge SHA, не является физической проверкой или production-релизом. Не переносить этот результат на новые SHA без проверки.
- API 23/29: ранее прошли installed-APK smoke tests на d2ab427, не проверка физического микрофона. minSdk 23, compileSdk/targetSdk 35; API 19 — отдельное исследование legacy, не ослаблять защиту.
- Сначала завершить интеграцию аудита и закрытое тестирование 0.1.0 (M01/M03). Продолжать уже начатую отдельную работу M26/M28: проверка authenticated migration manifest, recovery и PIN-session store до переключения EventLogger. Не удалять старый журнал/ключ до подтверждённой транзакции; Duress выключен. Не блокировать исправления безопасности новыми фичами.
- Акустический контур: M02/M04–M10, затем M11–M16. M23 (контракт журнала) согласовать до M15; интеграцию событий разрешать только без конфликта с M26. M13 обязателен перед заявлениями об эффективности. M19 до фонового M17/M20; M18 только после физической проверки безопасности. M21/M22 после M07/M09. M29–M36 независимы, не удалять существующие диагностики. M37–M40 — gates для каждого релиза, а не только 1.0.
- Не менять существующие номера версий и ветки только ради M-ID. Никаких merge main, тегов и публикаций без утверждения владельца. Закрытая debug-сборка не production.

## [ADDED] Модель угроз и контракты

Непривилегированное Android-приложение на Kotlin/Compose, без root, Shizuku, Sui, Dhizuku, Device Owner, Accessibility/Usage Stats для наблюдения за другими приложениями и без скрытых API. Не защищает гарантированно от system/privileged apps, root, скомпрометированной ОС, внешних микрофонов или модифицированного оборудования. Проба аудиопотока не выявляет достоверно использование динамика как микрофона. Системный Mic access — более сильный штатный контроль собственного микрофона; Sentinel не переключает его программно.

Развить текущий AudioDiagnostics/SpectrumAnalyzer, не создавать второй capture engine. Один владелец AudioRecord, один сериализованный контроллер переходов; отдельно playback. Compose наблюдает StateFlow; состояния Idle/Starting/Active/Degraded/Silenced/Suspended/Stopping/Error; Active означает только собственную подтверждённую сессию. Режимы Observe, Mic Reservation, Ultrasound Watch используют один capture; Masking отдельно. До специальной проверки не запускать наблюдение и маскирование одновременно. Capability Profile показывает negotiated rate, маршрут, source, доступную/калиброванную полосу. Не реорганизовывать пакеты массово.

## [ADDED] Android 12–16

- API 23: runtime RECORD_AUDIO, fallback без tile; API 24+: TileService, AudioManager recording callback и UNPROCESSED при поддержке; API 26+: notification channel, foreground startup; API 28+: FOREGROUND_SERVICE.
- API 29+: политика совместного захвата; callback собственной записи, isClientSilenced(), route и ошибки чтения. Приоритеты могут отдавать звук другому клиенту, наш поток получать тишину; отсутствие конфликта не доказательство эксклюзивности.
- API 30+: setPrivacySensitive(true) рассмотреть отдельно для резервирования, не как абсолютную защиту; UNPROCESSED/документированный fallback для измерения. Audio Focus — только playback coordination, не детектор микрофонных попыток.
- API 31+: ограничения запуска FGS из фона, системный зелёный индикатор и Mic access. Не скрывать. API 33+: POST_NOTIFICATIONS, системная остановка приложения; отказ уведомлений не равен запрету FGS, но объяснить потерю видимости.
- API 34+: объявить тип microphone и FOREGROUND_SERVICE_MICROPHONE вместе с реализацией; RECORD_AUDIO while-in-use проверять до старта из видимой Activity. Отдельный mediaPlayback FGS с соответствующим разрешением. Обрабатывать SecurityException, ForegroundServiceStartNotAllowedException и своевременно вызвать startForeground; сервисы non-exported. API 35+: Audio Focus для top app или FGS при target 35+; не стартовать microphone FGS из BOOT_COMPLETED. API 36: отдельная регрессия, включая фоновые задачи и UI. Для новых публикаций/обновлений обычного приложения в Google Play с 2026-08-31 нужен target 36; это не блокер для закрытого sideload APK.
- Screen off, системный keyguard и PIN Sentinel различны. Продолжение ранее явно запущенной сессии — opt-in, с учётом независимой настройки остановки микрофона и обязательной остановки/очистки при PIN-lock по действующему контракту. Не запускать новую microphone FGS из ACTION_SCREEN_OFF, таймера, WorkManager или reboot. START_NOT_STICKY по умолчанию; после смерти процесса фактический Idle. Никаких бесконечных повторов.
- TileService с API 24; остановка активной сессии напрямую, старт через видимую Activity; API 34+ startActivityAndCollapse(PendingIntent), unlockAndRun для защищённых действий. Состояние из контроллера, не из сохранённого флага.

## [MODIFIED] Акустика, DSP и тесты

Вдохновение: PilferShush — раздельные пассивный захват и NUHF playback (описание F-Droid, не подтверждение эффективности); UltraSound Detector — частотный порог и фоновые уведомления (внутренний FFT не проверен); Micro Guard — журнал и UX (дополнительные привилегии, не переносить обещание полного контроля); Privacy Flip — lock/unlock, плитки и профили (root/Sui/Shizuku/Dhizuku, последние два могут работать без root, но требуют особых полномочий). Не копировать код без проверки лицензий; FFT — самостоятельный дизайн.

- Mono PCM 16, 48 kHz предпочтительно, 44.1/32/16 fallback по фактической конфигурации. FFT 2048/4096, Hann, 50% overlap как начальный эксперимент; 4096/48k = 11.72 Hz bin spacing, окно 85.3 ms. Анализировать только ниже Nyquist с запасом и подтверждённым трактом; 24 kHz при 48 kHz на самой границе. Не восстанавливать отсутствующие частоты программным oversampling.
- Переиспользуемые массивы, bounded ring buffer, backpressure, DSP вне UI, UI 10–20 FPS как измеряемая цель, без Waterfall rendering screen-off. Eco duty cycle может пропустить короткие маяки; Balanced непрерывный; Precision/Lab при явном выборе. Goertzel только после профилирования для отдельных частот.
- Noise floor, относительная энергия полосы, длительность/устойчивость, hysteresis, debounce. Отбрасывать silenced/invalid frames. Синтетические тоны, шум, алиасинг, короткие импульсы, false-positive/negative fixtures; реальные измерения с внешним эталоном и известным трактом. Сигнал не доказательство слежки; dBFS не dB SPL.
- AudioTrack отдельно от capture, обработка write errors/underrun, маршрутов, focus loss. Обычное маскирование — явный playback: встроенный динамик, внешняя Bluetooth/USB/проводная акустика, наушники или комбинированный вывод только при фактически поддерживаемой маршрутизации Android/OEM. Белый/розовый/коричневый шум, MP3/WAV через SAF, микширование, профили и расписания; расписание не даёт права запускать новую microphone FGS из фона, а фоновый playback подчиняется собственной политике FGS. Не форсировать неподдерживаемые маршруты; наушники не защищают от внешнего микрофона. Эксперимент 18–24 kHz не гарантированно неслышен; слышимые артефакты, риск для слуха, животных и отсутствие доказанной эффективности. Только контролируемая лаборатория, без наушников, ограниченная длительность и уровень после измерения SPL, stop при route change. Не поставлять активный NUHF по умолчанию.
- EventLogger: только доступные факты MIC_CAPTURE_SILENCED/RESTORED, AUDIO_ROUTE_CHANGED, PERMISSION_REVOKED, FOREGROUND_START_DENIED, ULTRASONIC_SIGNAL_DETECTED; без PCM, координат, PIN, API keys, чужих идентификаторов. attribution=UNKNOWN при отсутствии доверенного источника; нельзя гарантировать журнал всех попыток других apps. При закрытом PIN vault не обходить блокировку и не писать plaintext; отдельно согласовать bounded in-memory/drop policy.
- Проверки: повторные start/stop, partial read, race при отмене/PIN-lock, звонок/VoIP, другой recorder, assistant, системный Mic access, отзыв permission, запрет notifications/FGS, route Bluetooth/USB, экран, process death/force stop/reboot, длительный тест CPU/RAM/battery, offline, storage-full и tampered vault. Эмулятор не подтверждает акустический тракт или реальную политику OEM.

## Milestones: одна задача = один чат = один reviewable PR

[ADDED] — новое; [MODIFIED] — уточнение существующего. P0 — обязательный gate, P1 — основной контур, P2 — расширение. Все строки ниже — scope/acceptance, не отметки о завершении. Порядок зависимостей указан выше.

| ID | Приоритет | Изменение | Задача | Критерий/граница |
|---|---|---|---|---|
| M01 | P0 | [MODIFIED] | Сверка интеграции и закрытого APK | PR #5/#6, сравнение с dev; проверить артефакты и регрессию без merge main. |
| M02 | P0 | [ADDED] | Модель угроз и контракты | Границы no-root, ADR, состояния и источники доказательств; [модель угроз](THREAT_MODEL.md) |
| M03 | P0 | [MODIFIED] | Матрица Android и target SDK | Есть положительные проверки API35/36 на эмуляторах; текущая RC-интеграция не прошла CI. [Актуальные доказательства](RELEASE_ACCEPTANCE.md#актуальная-контрольная-точка-2026-12-18); SDK36 отдельно. |
| M04 | P0 | [ADDED] | ProtectionController | Один владелец сессии, сериализация переходов; тесты гонок. |
| M05 | P0 | [MODIFIED] | Разрешения и видимость | Отказ/отзыв, уведомления, Mic access, системный индикатор; без обхода. |
| M06 | P0 | [MODIFIED] | AudioCaptureEngine | Развить AudioDiagnostics/PcmFrameBuffer; частичные чтения, отмена и release. |
| M07 | P0 | [ADDED] | Microphone FGS | Видимый запуск, Stop, screen-off, запрет фонового старта; instrumentation. |
| M08 | P1 | [ADDED] | Mic Reservation | Опциональная сессия без сохранения PCM; проверка приоритетов на устройствах. |
| M09 | P0 | [ADDED] | Audio Conflict Monitor | Callbacks, silenced, route, ошибки; неизвестная атрибуция; не перехватывать ресурс повторно. |
| M10 | P1 | [MODIFIED] | Privacy Dashboard | Фактические состояния, системные настройки, ограничения package visibility. |
| M11 | P1 | [MODIFIED] | FFT DSP | Окна, буферы, нормализация, синтетические векторы и частичные кадры. |
| M12 | P1 | [MODIFIED] | Ultrasound Watch | 18–22 кГц только в доступной полосе; noise floor и hysteresis. |
| M13 | P1 | [MODIFIED] | Калибровка | Внешний эталон, измерение входа/выхода; unsupported/unknown вместо нуля. |
| M14 | P1 | [MODIFIED] | Waterfall UI | Сохранить спектрограмму, RMS и пороги dev; независимое обновление UI. |
| M15 | P1 | [ADDED] | Акустические события | Метаданные, объединение повторов, оценка ложных тревог; не доказательство слежки. |
| M16 | P0 | [ADDED] | Энергопотребление | Профиль CPU/памяти/нагрева, длительный тест, ограниченные очереди. |
| M17 | P1 | [MODIFIED] | AudioMaskingEngine | Отдельный AudioTrack, явное управление, безопасный вывод; не обещать подавление. |
| M18 | P2 | [ADDED] | NUHF Lab | Только лабораторная оценка безопасности и эффективности; выключено по умолчанию. |
| M19 | P0 | [MODIFIED] | Playback FGS и Audio Focus | Фокус, смена выхода, остановка; фокус не является признаком записи. |
| M20 | P2 | [MODIFIED] | SAF и аудиопрофили | Пользовательские дорожки без копирования, шум/микширование, профили и расписания с ограничениями ОС, квоты и отзыв доступа. |
| M21 | P1 | [ADDED] | Quick Settings Tile | API 24+, проверка состояния; запуск через видимую Activity, Stop. |
| M22 | P1 | [ADDED] | Screen Lock Automation | Только opt-in уже активная сессия; не стартовать новый mic FGS из screen-off. |
| M23 | P1 | [MODIFIED] | EventLogger | Типизированные наблюдаемые события без PCM; не менять схему Vault без отдельной задачи. |
| M24 | P1 | [MODIFIED] | История и экспорт | Лимиты, очистка, явный экспорт; исключить PIN, координаты и ключи. |
| M25 | P1 | [MODIFIED] | PIN Lifecycle | Смена/отключение PIN, независимая автоостановка микрофона, Emergency Lock. |
| M26 | P0 | [MODIFIED] | PIN-bound Vault | Отдельные проверки manifest MAC, DEK, crash recovery до переключения EventLogger. |
| M27 | P2 | [MODIFIED] | Guest/Duress | Только после M26 и security review; без второго vault и обещаний wipe устройства. |
| M28 | P0 | [MODIFIED] | Storage/Backup | Квоты, backup exclusions, аварийное исчерпание; без plaintext fallback. |
| M29 | P1 | [MODIFIED] | Capability Profile | Реальные API/route, проба потока не равна калибровке. |
| M30 | P2 | [MODIFIED] | Cellular Watch | RAT-aware baseline, confidence, ограниченный OpenCellID; без доказательства IMSI-catcher. |
| M31 | P2 | [MODIFIED] | Mobile Cipher | A5/0–A5/4 справочно, negotiated cipher только из доверенного источника. |
| M32 | P2 | [MODIFIED] | Wireless Privacy | Read-only статусы и системные панели, сохранить работу feature/wireless-status. |
| M33 | P2 | [MODIFIED] | Network Watch | Отдельный opt-in VPN, DNS/метаданные, без MITM. |
| M34 | P2 | [MODIFIED] | Location Fusion | GNSS/Wi-Fi/cell с возрастом и неопределённостью, без фонового сбора по умолчанию. |
| M35 | P2 | [MODIFIED] | Maps | Google/Yandex/OSM, provider-neutral, лицензии и лимиты кеша. |
| M36 | P2 | [MODIFIED] | Incident Reports | Пользовательские отчёты, источники и ограничения, безопасный экспорт. |
| M37 | P0 | [MODIFIED] | Device Lab | Физические устройства, звонки, маршруты, экран, батарея и API 23–36. |
| M38 | P0 | [ADDED] | Security Regression | IPC, permissions, backup, dependency audit, негативные тесты; сопоставить применимые контроли OWASP MASVS с тестами MASTG; [приёмка безопасности](SECURITY_ACCEPTANCE.md) |
| M39 | P0 | [MODIFIED] | Release Hardening | [CI/CD rollout и signing gates](CI_CD.md); exact master CI, идентичность подписи, SHA-256, SBOM, R8 с регрессией, secrets. |
| M40 | P0 | [MODIFIED] | Release Candidate | Подтверждённая матрица, changelog, privacy; ручное утверждение. |

## [ADDED] Передача между чатами

**Документационный поток:** [актуальные статусы и границы ответственности](RELEASE_ACCEPTANCE.md#ответственность-документационного-потока-и-актуальная-контрольная-точка-2026-12-18). Код, тесты, CI и слияния — отдельный поток реализации. Исторические контрольные точки не считать текущим статусом.


В начале читать текущие HEAD/SHA, Roadmap, Architecture, Privacy, тесты, открытые PR; проверять пересечения. В конце — один логический commit, список файлов, точный SHA, CI run и результаты (не запускалось = not run), аппаратные ограничения, acceptance и следующий dependency. Не менять scope чужого PR. Сохранять отдельные настройки авто-PIN и остановки микрофона; существующий UI, историю и локальные данные. Вся диагностика локальна по умолчанию, сетевые запросы только по явному действию. Сохранять все исходные задачи Roadmap, включая emergency contacts opt-in, карты/offline, storage budgets и кроссплатформенные схемы. Обновлять RU/EN вместе; документы не заменяют проверенный код. Перед переносом PR #7 в main сверить семь общих файлов документации с PR #1 и #5 (ARCHITECTURE, DEVELOPMENT, ROADMAP в RU/EN и docs/README.md); это пересечение путей, а не доказанный конфликт строк. PR #6 не пересекается с документацией #7. Сохранить изменения capture lifecycle, partial PCM reads, PIN и EventLogger из основной разработки и аудита; не заменять целые файлы. Согласовать PIN-bound migration отдельно; никаких активаций Duress до security review.

## References / Источники

- [Android: sharing audio input](https://developer.android.com/media/platform/sharing-audio-input)
- [Android: background FGS restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [Android: foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Android: audio focus](https://developer.android.com/media/optimize/audio-focus)
- [Android: Quick Settings tiles](https://developer.android.com/develop/ui/views/quicksettings-tiles)
- [OWASP MASVS](https://mas.owasp.org/MASVS/) / [MASTG](https://mas.owasp.org/MASTG/)
- [Google Play target API policy](https://support.google.com/googleplay/android-developer/answer/11926878)
- [PilferShush Jammer (F-Droid)](https://f-droid.org/packages/cityfreqs.com.pilfershushjammer/)
- [UltraSound Detector (Google Play)](https://play.google.com/store/apps/details?id=com.microcadsystems.serge.ultrasounddetector)
- [Micro Guard (vendor)](https://www.protectstar.com/en/products/micro-guard)
- [Privacy Flip (F-Droid)](https://f-droid.org/packages/io.github.dorumrr.privacyflip/)

## [ADDED] Контракт реализации M04–M09

[Контракт акустической сессии](AUDIO_SESSION_CONTRACT.md) — анализ существующего кода e5bbb19, ARCH-01–06, переходы, приоритеты PIN и Stop, критерии A01–A10. CI [50152075582](https://github.com/fghjkl567/sentinel-android/actions/runs/50152075582) для fff45a5: build/vault-instrumented PASS; audio-api23/internal-smoke SKIPPED. PR #7 mergeable/clean на проверенной базе. P2 d4b0107 — отдельная работа по Gradle Wrapper, CI и подписи; пересечение DEVELOPMENT RU/EN согласовать, не дублировать.

## [ADDED] Контракт DSP M11–M16

[Контракт DSP и ультразвукового наблюдения](DSP_CONTRACT.md) — исходники e5bbb19, DSP-01–05, нормализация, покрытие/калибровка, ограниченные ресурсы и D01–D12. CI [50154120757](https://github.com/fghjkl567/sentinel-android/actions/runs/50154120757) для предыдущего head 3c6805a: build/vault-instrumented PASS; audio-api23/internal-smoke SKIPPED. Реализация и аппаратная проверка не выполнены. P2 и ci/optimize-android-pipeline остаются отдельными работами.

## [ADDED] Контракт активной приватности M17–M22

[Playback, профили, TileService и автоматизация](PLAYBACK_AUTOMATION_CONTRACT.md) — маршруты API 23–36, focus/FGS, безопасный Stop, SAF, ограниченное расписание и P01–P13. CI [50158953927](https://github.com/fghjkl567/sentinel-android/actions/runs/50158953927) для c210636: build/vault-instrumented PASS, audio-api23/internal-smoke SKIPPED. PR #5 включает P2 на 6898262; ci/optimize-android-pipeline и integration/ci-p2-optimized отдельно, не менять. NUHF lab необязателен до доказанной безопасности.

## Полный индекс контрактов реализации (проектная документация)

- [M04–M09: AUDIO_SESSION_CONTRACT](AUDIO_SESSION_CONTRACT.md)
- [M11–M16: DSP_CONTRACT](DSP_CONTRACT.md)
- [M17–M22: PLAYBACK_AUTOMATION_CONTRACT](PLAYBACK_AUTOMATION_CONTRACT.md)
- [M23–M28: VAULT_EVENT_CONTRACT](VAULT_EVENT_CONTRACT.md)
- [M29–M36: DEVICE_NETWORK_CONTRACT](DEVICE_NETWORK_CONTRACT.md)
- [M37–M40: RELEASE_ACCEPTANCE](RELEASE_ACCEPTANCE.md)

M01–M03 и M10 описаны в акустическом Roadmap; M37–M40 — повторяемые gates. Документация охватывает все 40 этапов, не статус реализации. Начать M01/M03, продолжать текущие M26/M28 независимо; передача задач в RELEASE_ACCEPTANCE.
