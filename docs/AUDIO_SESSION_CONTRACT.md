# Контракт акустической сессии — M04–M09

[English](AUDIO_SESSION_CONTRACT.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md)

[ADDED] Проектный контракт от 2026-12-17; реализация не входит в документационный PR #7. Проверенная база исходников: dev/0.2-diagnostics, e5bbb19. Перед реализацией повторно сверить SHA и интеграцию аудита #5. Сохранить существующий функционал и тесты.

## Исходное состояние и риски

- ARCH-01 (P0): MainActivity проверяет ненулевой PIN grace period на ProcessLifecycle ON_START; переход к FGS требует фактического истечения срока и прекращения чувствительной сессии также в фоне. Не объявлять текущую foreground-only версию уязвимой без воспроизведения.
- ARCH-02 (P0): captureJob хранится в Compose; удержание ссылки до окончания release уже реализовано. Перенести владение без потери этого инварианта.
- ARCH-03 (P0): после Stop/Lock и смены сессии нельзя применять устаревшие callback, включая completion и обновления Waterfall. Добавить тест гонки.
- ARCH-04 (P1): AudioDiagnostics.capture передаёт каждый Sample через withContext(Main.immediate); при медленном UI захват может ждать. Отделить сбор/анализ от latest-only UI.
- ARCH-05 (P1): DeviceCapabilityProfile.inspect использует getMinBufferSize; это кандидаты, не подтверждение успешного запуска или акустической чувствительности. AudioDiagnostics отдельно проверяет initialized/start/recordingState.
- ARCH-06 (P1): SpectrumAnalyzer уже использует Hann; выделяет real/imag и список на кадр. Оптимизировать существующий алгоритм после тестов, не заменять без измерений.

## M04 [ADDED] Единый владелец и конечный автомат

Реализовать чистый Kotlin reducer/контроллер и fake capture backend до добавления FGS. Предложенные имена не требуют массового переименования пакетов. Сериализовать команды через один владелец (например, actor/channel или mutex с явно описанными правилами отмены). Не удерживать mutex при ожидании callback, которому нужен тот же mutex.

| Состояние | Событие | Результат |
|---|---|---|
| Idle | Start, пользователь разблокирован и разрешение доступно | Starting; новая generation |
| Idle | Start без допустимого контекста | Idle/Error с объяснением; не создавать recorder |
| Starting | Подтверждённый захват для текущей generation | Active; не считать эксклюзивным |
| Starting/Active/Degraded/Silenced | Stop, Lock, revoke или fatal error | Stopping; инвалидировать доставку данных, cancel |
| Active | isClientSilenced=true для своего клиента | Silenced; не анализировать тишину как отсутствие сигналов |
| Silenced | isClientSilenced=false для того же живого клиента | Active/Degraded после проверки конфигурации |
| Active | Смена маршрута/конфигурации | Degraded до переоценки; сбросить частичное окно |
| Stopping | Start | Отклонить как busy; не запускать второй recorder |
| Stopping | Подтверждённое завершение release | Idle либо Error с причиной |
| Любое | Событие старой generation | Игнорировать |
| Любое | Новый процесс | Idle; без автоматического восстановления |

Инварианты: максимум один AudioRecord в собственности приложения; start только после завершения предыдущего release; Stop/Lock идемпотентны; lifecycle, notification, tile и UI отправляют команды одному контроллеру. StateFlow хранит фактическое состояние, не сохранённое пожелание. Ошибки типизированы (permission, background denied, unavailable, silenced, route, read failure); не приписывать их другому приложению. UI скрывает чувствительные данные сразу при Lock, даже если асинхронный release ещё продолжается.

## M05 [MODIFIED] Приоритет политик

PIN/Manual/Emergency Lock, отзыв разрешения и системная остановка имеют приоритет над профилем, tile, расписанием и настройкой продолжения фоновой сессии. Независимую настройку stopMicOnBackground сохранить. При ненулевом grace period рассчитать монотонный deadline (elapsedRealtime) и контролировать его в живой сессии; не полагаться только на возврат Activity или точный alarm. При приостановке CPU/задержке проверять deadline до следующей обработки/публикации данных и прекращать сессию; не обещать жёсткий real-time таймер. Если такая гарантия непроверена, безопасный fallback — остановка захвата при уходе в фон. При смерти процесса новый capture не восстанавливать. Не включать Duress и не менять формат Vault.

## M06 [MODIFIED] Контракт capture backend

Сохранить PCM16 mono, rate candidates 48/44.1/32/16 kHz, PcmFrameBuffer, cancellation, finally stop/release и очистку PCM. Подтверждать фактическую частоту recorder.sampleRate, формат, source и маршрут при доступности API; не выдавать кандидата за измерение. Неблокирующие частичные чтения накапливать до полного окна, нулевое чтение не равно событию, отрицательные коды различать; ERROR_DEAD_OBJECT завершает сессию с безопасным восстановлением только по явной команде. Не делать повторный захват после системного mute/revoke. Не блокировать чтение на отрисовке; ограниченный буфер, пропуски/overrun учитывать, детектор не смешивать с latest-only UI. После invalid frame или смены маршрута сбросить FFT-окно. Не сохранять PCM, не публиковать его в StateFlow; очистка памяти best effort.

## M07 [ADDED] FGS

После M04–M06: отдельный microphone service, non-exported, permissions/type по API, явная видимая Activity для старта. Notification channel, видимый ongoing notification со Stop, своевременный startForeground, START_NOT_STICKY. Отдельно проверять while-in-use и допустимость старта; при исключении освобождать все ресурсы и сообщать Error. При Stop/Lock invalidate → cancel → дождаться cleanup → остановить foreground/service; не оставлять защищённый режим активным в UI. Service destruction инициирует cleanup, process death не восстанавливает сессию. Не добавлять mediaPlayback service до M19, не менять текущий манифест в документационном PR. Системные ограничения не обходить.

## M08–M09 [ADDED] Mic Reservation и конфликты

Один capture backend, отдельный режим reservation без DSP/персистентного PCM. setPrivacySensitive на API 30+ лишь запрос политики. Использовать собственный AudioRecord callback/isClientSilenced с API 29+, AudioManager callback API 24+ по доступности, route callback и ошибки. Не считать общий callback полным аудитом приложений; не угадывать пакет. На API 23–28 отмечать ограниченную наблюдаемость. Audio focus не является сигналом захвата. При звонке/VoIP или конфликте не удерживать ресурс агрессивно и не перезапускать в цикле. События только наблюдаемые и минимальные; интеграция через M23, без обхода PIN или миграции EventLogger.

## Критерии приёмки

| ID | Проверка | Ожидание |
|---|---|---|
| A01 | 100 последовательных fake Start/Stop, двойной Start, Stop до старта | максимум один backend, release один раз на созданный ресурс |
| A02 | Start A → Stop → Start B; поздний callback A | ни данные, ни completion A не меняют B |
| A03 | Lock при Starting/Active/Silenced/Stopping | немедленная очистка UI, eventual release, no restart |
| A04 | Ненулевой PIN deadline в фоне; возврат до/после срока | политика не продлевает захват после истечения; безопасный fallback при непроверенном deadline |
| A05 | Revoke/FGS denial/Mic access off | безопасное состояние, без crash/retry loop |
| A06 | Partial/zero/negative read, смена route | только валидное полное окно; reset; корректная ошибка |
| A07 | Silenced true/false, отсутствие API | без ложной гарантии, unknown на старых API |
| A08 | UI consumer медленнее PCM | ограниченная очередь, нет блокировки DSP на Main; измерены потери |
| A09 | API 23/29/31/33/34/35/36, screen-off, notification Stop, process death | API guards, корректный lifecycle, без скрытого старта |
| A10 | Реальный диктофон/звонок/Bluetooth/USB и 8h soak | измеренные ограничения и поведение OEM, CPU/RAM/battery; без заявления об эксклюзивности |

A01–A08: JVM fake tests плюс применимые instrumentation; A09: emulator/device; A10: физические устройства. Сохранить существующие AudioObservationTest, AudioDiagnosticsTest и SpectrumAnalyzerTest; если меняется доставка callback на Main, обновить контракт и тест осознанно. Проверка build/vault не заменяет audio-api23/internal-smoke. Статус каждого теста: PASS/FAIL/SKIPPED/NOT RUN, SHA и run ID; не переносить результат между SHA.

## Границы PR и порядок

M04 — reducer/fake/tests; M05 — policy + permission/lifecycle tests; M06 — backend без FGS; M07 — service/notification/manifest; M08 — reservation; M09 — callbacks. Согласовать зависимости до M11. M26/M28 и P2 release hardening остаются параллельными отдельными работами. PR #7 только документация; не сливать main, не публиковать и не изменять существующие PR без согласования.
