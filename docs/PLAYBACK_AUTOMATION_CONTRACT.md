# Контракт активной приватности — M17–M22

[English](PLAYBACK_AUTOMATION_CONTRACT.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md) · [Capture](AUDIO_SESSION_CONTRACT.md) · [DSP](DSP_CONTRACT.md)

[ADDED] Проектные требования, не реализация. База dev/0.2-diagnostics e5bbb19. До реализации проверить актуальную интеграцию. В манифесте этой базы нет playback/microphone FGS или TileService; действующая остановка при PIN Lock сохраняется. M17 foreground prototype → M19 background playback → M20 profiles; M18 отдельно после M13 и safety review; M21/M22 после M04–M09 и M19 для playback. M23 согласовать до записи событий.

## M17 [MODIFIED] AudioMaskingEngine

Обычное маскирование — пользовательское воспроизведение звука, не доказанная защита от прослушивания. Никаких обещаний подавления внешних микрофонов или системной записи. Один PlaybackController владеет AudioTrack и декодером; команды сериализованы, generation token и release barrier аналогичны capture. ProtectionController координирует режимы: Capture и Masking взаимоисключающие до отдельной проверки. Переход между ними только после release предыдущего ресурса. UI отображает Starting/Playing/Paused/Degraded/Stopping/Idle/Error и подтверждённый маршрут, не желаемый флаг.

- Базовый foreground prototype: PCM16, streaming AudioTrack, public media AudioAttributes, белый/розовый/коричневый шум, user-selected volume; не использовать voice-call routing, не изменять глобальную громкость, не обходить DND или системные ограничения. Начинать с нулевого gain и плавно выводить на выбранный уровень; ограничить цифровую амплитуду, но не путать limiter с безопасным SPL.
- Генератор и декодирование вне Main; bounded buffers, частичные write, underrun/error handling, cancel, stop/flush/release. Отрицательные write и ERROR_DEAD_OBJECT завершают сессию; никаких бесконечных перезапусков. Stop/Lock инвалидируют команды, освобождают track/focus/decoder/file descriptors и очищают transient buffers. Не сохранять PCM.
- Приоритет маршрутов: System default, Speaker, Wired, Bluetooth, USB, Combined (только если реально поддержан ОС/OEM). AudioTrack.setPreferredDevice (API 23+) — запрос, не доказательство; getRoutedDevice (API 23+) действителен во время playback; routing callbacks через AudioRouting API 24+, legacy AudioTrack listener на API 23. getRoutedDevices API 36 требует compileSdk 36 и runtime guard; пока compileSdk 35 — не заявлять проверку нескольких выходов, не использовать reflection/hidden API.
- Не форсировать одновременную маршрутизацию несколькими AudioTrack или communication-device API. При отсоединении наушников, ACTION_AUDIO_BECOMING_NOISY, непредвиденном route change или невозможности подтвердить выбранный route — остановить/приглушить и потребовать явное возобновление после проверки, а не автоматически продолжать на динамике. Best effort: Android не гарантирует нулевой кратковременный звук при аппаратном переключении. Наушники не обеспечивают маскирование внешнего микрофона.

## M18 [ADDED] NUHF Lab

Отдельный P2 эксперимент, не включать в обычные профили, плитки, расписания или фоновые сессии. До реализации — документированная оценка безопасности и измерения внешним эталоном M13. Не утверждать, что высокочастотный звук неслышен, безопасен или блокирует запись. Возможны слышимые артефакты и риск для слуха людей/животных. Не использовать наушники, публичные пространства, автоматические сценарии или непроверенный аудиотракт. Контролируемый лабораторный режим только после измерения SPL и согласованных безопасных условий, с ограниченной длительностью и немедленным Stop при смене маршрута/ошибке. Если безопасность не подтверждена — отложить функцию, не считать обязательной для первого релиза.

## M19 [MODIFIED] Media playback FGS и Audio Focus

Для фонового playback отдельный non-exported service, mediaPlayback foreground type и соответствующие разрешения при target/API требованиях, отдельный notification channel и Stop. Видимая Activity инициирует запуск; обработать ограничения Android 12+, foreground promotion deadline, SecurityException и отказ запуска. START_NOT_STICKY; после process death/reboot/force stop не возобновлять по сохранённому флагу. API 26+ AudioFocusRequest, API 23–25 legacy AudioManager request/abandon; target 35+ focus доступен только top app или FGS. Не стартовать воспроизведение при focus denied, pause/stop на LOSS, LOSS_TRANSIENT и duck request по консервативной политике; возобновление только явное, если пользователь всё ещё разблокирован. Focus не сигнал захвата микрофона. На звонках и смене маршрута не бороться за ресурс. MediaSession при необходимости системных transport controls, только команды собственному контроллеру; никаких remote Start обходящих PIN. Notification Stop доступен и без PIN, запуск/изменения требуют app gate. Отказ POST_NOTIFICATIONS не означает запрет FGS, но для новой фоновой функции выбрать консервативный fallback без фонового playback, если нет понятного пользователю Stop/видимости. Не скрывать системные индикаторы.

## M20 [MODIFIED] SAF, микширование, профили

ACTION_OPEN_DOCUMENT, read-only URI grant, takePersistableUriPermission только если предоставлен; releasePersistableUriPermission при удалении последней ссылки. Не запрашивать MANAGE_EXTERNAL_STORAGE или READ_MEDIA_AUDIO для SAF. MP3/WAV через штатный decoder/MediaExtractor или обоснованную media library; проверять реальный формат/ошибки, ограничивать metadata/длительность/число декодеров и память. Stream из URI без копирования в app cache по умолчанию; перемещённый/удалённый файл, отзыв доступа, облачный provider без сети или unsupported format дают объяснение и Stop, не скрытую загрузку. Пользовательский provider может обращаться к сети; Sentinel не загружает музыку самостоятельно. Имена/URI не писать в общедоступный журнал; хранить минимальные локальные ссылки, учитывать PIN-vault и backup policy. Не добавлять codec dependency без license/security review.

Профиль: version/id, mode, noise/track refs, локальные gain, preferred route, duration/stop policy, schedule opt-in. Не сохранять активное состояние. Для микширования использовать общий bounded PCM renderer с limiter/clip metrics; не обещать безопасную громкость по цифровому уровню. При недоступности источника не подменять профиль другим звуком без согласия. Профили выключены по умолчанию; без автоматической активации при импортировании.

Расписание: локальный timezone, DST, пропущенные интервалы, идемпотентность, отмена при редактировании, PIN Lock/Stop выше расписания. В первом релизе расписание только напоминание с явным запуском через Activity; WorkManager не точный таймер и не разрешение начать microphone/FGS из фона. Не запрашивать exact alarm, boot receiver или battery exemptions. Возможность фонового media playback по расписанию — отдельный review действующих ограничений Android; не применять к mic или NUHF.

## M21 [ADDED] Quick Settings

API 24+ TileService, exported с android.permission.BIND_QUICK_SETTINGS_TILE (signature binding), ACTION_QS_TILE; не путать с non-exported capture/playback services. Для API 23 кнопка внутри приложения. В onStartListening показать актуальное состояние controller; ACTIVE только при подтверждённой сессии; Starting/Stopping/unknown — нейтральное состояние/UNAVAILABLE, не ложная защита. При смерти процесса Idle. На API 33+ optional requestAddTileService только явным действием. Click активной сессии — безопасный Stop без PIN; иначе открыть Activity с explicit immutable PendingIntent API 34+ (Intent.FLAG_ACTIVITY_NEW_TASK), старый Intent overload API 24–33; unlockAndRun при необходимости device unlock, затем независимый Sentinel PIN gate и permission flow. Не запускать новую запись прямо из tile. Не раскрывать имена файлов, PIN, события или чувствительные профили в lockscreen tile/notification. Повторный click идемпотентен; onStopListening не останавливает саму сессию.

## M22 [ADDED] Screen Lock Automation

Screen off, keyguard, app background и Sentinel PIN — независимые сигналы; screen off не доказывает keyguard. Сохранить stopMicOnBackground и политику M05. Опционально продолжать только уже явно начатую допустимую FGS-сессию до PIN deadline/Stop/permission loss. При отсутствии доказанной фоновой проверки PIN deadline безопасный fallback — Stop при background. Не создавать новую capture/playback сессию по ACTION_SCREEN_OFF/ON, USER_PRESENT, таймеру или boot. Динамические receiver только в живой сессии, минимальная область и API guards; unregister в cleanup. Screen on/unlock не возобновляют звук автоматически. Не использовать Accessibility, Device Owner, root или привилегированные настройки. Системный Mic access остаётся ручным контролем пользователя.

## Приёмка

| ID | Проверка | Ожидание |
|---|---|---|
| P01 | Capture→Masking→Capture; double start; stale callback | Один владелец, release barrier, нет overlap |
| P02 | Short write, underrun, dead object, cancellation | Bounded buffers, typed error, release once |
| P03 | Focus denial/loss/duck, звонок, notification Stop | Без агрессивного reacquire, корректная остановка |
| P04 | Wired/Bluetooth/USB disconnect, preferred≠actual | Stop/degraded, нет автоматического speaker fallback |
| P05 | Multi-output на API 23–35 и 36 | Нет ложной гарантии; API36 только после SDK upgrade |
| P06 | SAF revoked/moved, malformed MP3/WAV, offline | Ошибка/Stop, без копирования и широких разрешений |
| P07 | Mixing/clipping, profile edit, quotas | Limited digital peaks, bounded memory, не SPL claim |
| P08 | Schedule DST, missed window, duplicate, reboot | Напоминание, без скрытого старта/повтора |
| P09 | Tile API 23/24/33/34/35/36, locked/unlocked | Правильное состояние, secure Activity start, Stop |
| P10 | Screen off/on, PIN grace/lock, process death | Нет обхода gate, restart только явно |
| P11 | IPC и notification/Tile intents | Только разрешённые команды, no exported internal service |
| P12 | Lab safety gate | NUHF disabled, нет user activation до review |
| P13 | 8h playback, thermal, battery, routes | Измерения на физическом устройстве, нет утечек |

P01/P02/P06–P08: JVM fake + fixtures; P03–P05/P09–P11: instrumented/emulator и physical OEM; P12/P13: отдельный физический lab. Все критерии NOT RUN до реализации. Отчёт SHA/run, route, API, профиль, PASS/FAIL/SKIPPED/NOT RUN. Не считать успешный build доказательством маршрутизации или эффективности.

## Источники

- [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack)
- [AudioRouting](https://developer.android.com/reference/android/media/AudioRouting)
- [Audio focus](https://developer.android.com/media/optimize/audio-focus)
- [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [SAF](https://developer.android.com/training/data-storage/shared/documents-files)
- [Quick Settings](https://developer.android.com/develop/ui/views/quicksettings-tiles)
- [TileService](https://developer.android.com/reference/android/service/quicksettings/TileService)

## [MODIFIED] M17–M20/M37: проверяемое маскирование и физические пределы (2026-12-18)

Дополнение к P01–P13, без новых milestone. Существующие white/pink/brown profiles сохранить; speech-shaped и babble — опциональные обычные audible profiles из синтетических/лицензированных тестовых материалов, не из живого голоса пользователя. Версионировать profile/level/route, не обещать защиту. Не использовать модель для оптимизации помех против конкретного стороннего устройства/AI. M11/M13 могут измерять агрегированный спектр в отдельной Observe-сессии; online adaptive playback и duplex не входят в MVP.

Hardware reality: акустические сейфы объединяют звукоизоляцию, геометрию и активный звук; специализированные ultrasonic устройства используют отдельные transducers. Нелинейность микрофонов и пространственные blind spots зависят от hardware. M18 — исследовательская оценка, не обещание intermodulation/saturation, направленного луча или подавления 24+ kHz обычным смартфоном. Не включать активный NUHF в релиз; без внешней калибровки и safety review не выполнять акустические эксперименты с высокими частотами. RF/EM suppression вне scope; M32 только read-only и системные панели. Не обещать безопасность на основе dBFS/volume limiter.

M17/M19: AudioTrack.Builder MODE_STREAM, native output rate/frames per buffer как hints, PERFORMANCE_MODE_LOW_LATENCY с API26+ только при измеренной необходимости; проверить actual performance mode, underruns (API24+), timestamps, route/focus. Использовать стабильный буфер, без гонки за minimum latency. Off-Main renderer с bounded queue, stop/flush/release, no automatic gain escalation. Low-latency не расширяет частотный диапазон и может ограничивать audio effects.

P01 сохраняет запрет одновременного обычного Capture/Masking. Если отдельный foreground self-test M13 требует duplex, использовать исключительно известный локальный тестовый сигнал как reference, не направлять PCM микрофона в playback и не увеличивать gain по измеренной сумме. Отдельные clocks/timestamps и route epoch; измерять round-trip delay, gaps/drift, residual coupling, stop при неопределённости/clipping/route change. AEC может быть полезен для оценки собственного echo, но меняет измеряемый сигнал; маркировать raw/processed, не считать вычитание эталона идеальным. Не записывать PCM или живую речь. Только после отдельного review и тестов; normal Observe/Masking остаются взаимоисключающими.

M13/M37/P12: privacy validation на согласованных лабораторных данных, собственных устройствах, синтетической/лицензированной речи. Сравнить clean baseline, исходные записи с обычным masker и результат стандартной обработки (RNNoise фиксированный version, доступный voice isolation как отдельный opt-in offline test; proprietary results отдельно). WER/CER, human word recognition при согласии, разборчивость и комфорт участников, SNR и измеренный SPL как контекст. Не использовать WER как доказательство невозможности восстановления, не подбирать adversarial сигналы для обхода AI, не отправлять реальные переговоры в облако. Показать residual intelligibility/UNKNOWN, worst-case limitations, не обещать anti-AI. Все новые измерения NOT RUN. Если речь остаётся доступной, рекомендовать физическое исключение записывающих устройств/изоляцию, а не повышение громкости.

Источники: [GLUSHILKI обзор, 2026-05-31 (описание)](https://www.youtube.com/watch?v=UcQv0zWTv4M), [Aurix acoustic safe (vendor)](https://aurix.ru/product/akusticheskij-sejf-larecz-4/), [Detector Systems (vendor)](https://detsys.ru/catalog/zashchita_telefonov/), [Wearable Microphone Jamming (CHI 2020)](https://sandlab.cs.uchicago.edu/jammer/index.html), [adaptive speech masking study](https://www.sciencedirect.com/science/article/pii/S0003682X2100308X), [RNNoise](https://github.com/xiph/rnnoise), [Krisp voice isolation (vendor)](https://developers-docs.krisp.ai/docs/voice-isolation), [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack), [ICNIRP ultrasound](https://www.icnirp.org/en/frequencies/ultrasound/index.html). Vendor claims and video descriptions are not independent efficacy evidence.
