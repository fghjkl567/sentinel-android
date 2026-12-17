# Контракт DSP и наблюдения ультразвука — M11–M16

[English](DSP_CONTRACT.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md) · [M04–M09](AUDIO_SESSION_CONTRACT.md)

[ADDED] Проектные требования, не реализация. База проверки исходников: dev/0.2-diagnostics e5bbb19. До реализации сверить актуальный SHA, результаты M04–M09, M23 и пересечения с PR #5. Не менять существующие версии, API, Vault или CI в документационном PR.

## Что уже реализовано

SpectrumAnalyzer: radix-2 FFT, симметричное окно Hann, 7/9/10 широких полос в зависимости от sample rate, верхняя полоса 14–20 кГц. AudioDiagnostics: PCM16 mono, кадры 2048/4096, частичное чтение через PcmFrameBuffer, без overlap, RMS dBFS, доставка каждого Sample в Main. AudioLevelSummary: гистерезис RMS 3 dB и session peak/crossings. MainActivity: Waterfall ограничен 48 кадрами, пороги задаются до старта. SpectrumAnalyzerTest проверяет доминирующую полосу, Nyquist, тишину и неправильный count; AudioObservationTest — частичные чтения и RMS. Сохранить регрессии.

Наблюдения из кода, не новые воспроизведённые дефекты:
- DSP-01: текущая агрегация 14–20 кГц не позволяет локализовать пик 18–22 кГц или анализировать 20–22 кГц.
- DSP-02: усреднённая амплитуда FFT-бинов делится на N без компенсации окна; результат зависит от ширины полосы и не является калиброванным SPL или RMS dBFS полосы. Не использовать старые значения как новый порог детектора.
- DSP-03: floor на нижней границе и inclusive upper могут включать бин вне полосы или дважды учитывать границу. Новый спектральный контракт использует полуоткрытые интервалы, без скрытого изменения legacy-UI.
- DSP-04: Integer.highestOneBit(count) отбрасывает хвост неполной степени двух. Для нового анализа принимать явный N, полный непрерывный кадр; не дополнять или отбрасывать данные молча.
- DSP-05: переаллокация real/imag, Hann и band lists на кадр и ожидание UI ограничивают производительность; сначала измерить, затем оптимизировать.

## M11 [MODIFIED] Спектральный контракт

Один FFT на окно, общий для legacy band UI и нового детектора. Вход: generation/route epoch, negotiated client rate, N, hop, monotonic sample position, valid/quality flag. Сохранять отдельные часы UTC для пользовательских событий и монотонное время для длительности. При наличии использовать AudioRecord timestamps, иначе sample count + оценка монотонного начала; помечать неопределённость. Client sample rate может отличаться от hardware rate вследствие resampling.

Предпочтительно N=4096, Fs=48000, H=2048; альтернативно N=2048 при низкой производительности. При 48 кГц N=4096: bin spacing 11.71875 Hz, окно 85.333 ms, шаг 42.667 ms, 23.4375 окон/с. При N=2048: 23.4375 Hz, 42.667 ms, hop 21.333 ms, 46.875 окон/с. Шаг бинов не равен физическому разрешению: зависит от окна и SNR. На 44.1 kHz 22 kHz почти у Nyquist; нельзя утверждать подтверждённое покрытие.

Нормализация нового результата (PCM x=s/32768, окно w, X — ненормированная DFT):
- df=Fs/N; U=sum(w^2); coherent gain=sum(w)/N.
- One-sided power spectral density P[k]=|X[k]|^2/(Fs*U); удвоить только внутренние положительные бины, не DC/Nyquist. Band power=sum(P[k]*df) для fLow <= k*df < fHigh, с согласованным правилом для края. Level=10*log10(power) относительно full-scale sample amplitude=1; floor для нуля и отдельно quality. При полной полосе RMS синуса с peak=0.5 около -9.03 dBFS.
- Peak amplitude для bin-centered синуса: 2*abs(X[k])/sum(w) для внутренних бинов; не смешивать peak dBFS, band RMS dBFS и PSD dBFS/Hz. Для off-bin учесть leakage; интерполяция опциональна, точность подтверждать синтетикой. Никаких dB SPL без калибровки.
- Старый UI API analyze/bandLabels/maxFrequency и регрессионные ожидания сохранить до отдельной явной миграции шкалы. Если меняется шкала, маркировать версию метрики, не сравнивать старые пороги/историю напрямую.
- Выделить workspace один раз на сессию (Hann, FFT arrays, bin map); не шарить mutable buffers между сессиями. Публиковать только immutable/owned metadata snapshots, не PCM. Никакого Python runtime в Android; SciPy только независимый offline oracle для тестовых векторов.

## M12 [MODIFIED] Детектор 18–22 кГц

Выход состояния качества: UNAVAILABLE (полоса отсутствует), PARTIAL (доступна часть), UNCALIBRATED (поток доступен, тракт неизвестен), CALIBRATED (валидный профиль), INVALID/GAP (потеря, mute, clipping, route change). Отдельно результат NO_EVENT/CANDIDATE/CONFIRMED_SIGNAL; NO_EVENT не означает отсутствие слежки. При низкой Fs не показывать нулевой сигнал как отсутствие угрозы.

Полоса пересекается с допустимой цифровой полосой ниже Nyquist с guard margin и фактической калибровкой. Для некалиброванного тракта показывать только наблюдение в цифровом потоке. Не применять upsampling для расширения физической полосы; маршрут Bluetooth/USB требует новой оценки. Профиль калибровки привязан к устройству, OS, source, route, rate и конфигурации.

Кандидат: локальный спектральный пик, отношение к robust noise floor (median/квантили), energy band, устойчивость во времени/частоте. Сравнение в согласованных единицах, не смешивать PSD и peak. Вариант initial lab tuning: 10–12 dB выше baseline, минимум несколько последовательных валидных окон, hysteresis 3 dB; значения не обещают чувствительность и подлежат измерению на fixtures. Не обучать baseline на активном событии, mute или собственном playback; warm-up явно обозначить. Учитывать краткие импульсы и пропуски как ограничения, не заполнять gaps нулями. Объединять события по монотонному времени, близости частоты и настраиваемому gap; сброс при смене generation/route.

## M13 [MODIFIED] Калибровка и качество

Разделить digital verification (синтетический PCM), stream verification (реальный AudioRecord), hardware validation (внешний измеренный эталон, контролируемая акустика). Измерять входной тракт и отдельно выходной: частотная характеристика, noise floor, clipping, фильтрация/AGC, повторяемость и влияние маршрута. Нельзя калибровать микрофон неизвестным динамиком того же телефона и считать результат абсолютным. Не генерировать высокочастотный тест на пользовательском устройстве по умолчанию. Lab tests — безопасный уровень, ограниченная длительность и условия, без наушников для NUHF, без заявления об эффективности подавления до проверки. Calibration UNKNOWN при смене конфигурации; не выводить fabricated sensitivity.

## M14 [MODIFIED] UI и история

Сохранить текущие RMS, peak, threshold crossings, темы и Waterfall. Развести RMS broadband threshold и ultrasonic relative threshold. Обновлять UI отдельно от DSP, 10–20 FPS — начальная цель, не гарантия. История по фиксированному лимиту кадров/байтов (существующие 48 до отдельной оптимизации); честно показывать gaps/age/coverage. Не строить Waterfall при выключенном экране. PIN Lock/Stop соблюдают M04–M09; исключить late snapshots после Lock. По умолчанию нет записи PCM и автоматических spectrogram exports.

## M15 [ADDED] События

M23 согласовать до интеграции: тип ULTRASONIC_SIGNAL_DETECTED, schema version, session-local generation, wall time, monotonic duration, observed frequency/relative level, coverage/calibration/quality, attribution UNKNOWN. Только метаданные; не обещать идентификацию маяка, приложения или источника. Dedup/rate limit, bounded retention и opt-in экспорт. Не менять формат существующего EventLogger в DSP PR; при заблокированном PIN vault применять согласованную bounded drop policy, никакого plaintext fallback. Собственное маскирование и детектор не работают одновременно до отдельной валидации.

## M16 [ADDED] Бюджет ресурсов и тесты

Профили Balanced (непрерывный 48k где доступен), Precision (выбираемые N/overlap), Eco (явная duty cycle с возможными пропусками). Не снижать Fs ниже необходимой полосы молча. Обработчик детектора получает упорядоченные окна с bounded queue; UI latest-only. Не блокировать захват на Main, при перегрузке считать потери и reset detector, не скрывать gaps. Не вводить NDK, wake lock, FFT-библиотеку или дополнительные разрешения без измеренной необходимости и review.

Acceptance (проектные критерии; не запущенные тесты):

| ID | Проверка | Ожидание |
|---|---|---|
| D01 | Legacy SpectrumAnalyzerTest/AudioObservationTest | Без регрессии |
| D02 | Нулевой PCM, DC, clipping, invalid count | Конечные значения, качество отражено, без ложного события |
| D03 | Bin-centered синус, peak=0.5, 48k, N4096 | Peak около -6.02, integrated RMS около -9.03 dBFS; допуск 0.1 dB на синтетике |
| D04 | 18/19/20/21/22 kHz, off-bin и несколько тонов | Оценить частоту в доступной полосе; изолированный пик в пределах одного бина для тестового SNR; границы корректны |
| D05 | 16/32/44.1/48k, Nyquist/guard | UNAVAILABLE/PARTIAL/UNCALIBRATED честно; 22k не гарантирован |
| D06 | Шум, гармоники, импульсы, repeat/gap | Фиксированный seed и размеченный dataset; precision/recall и latency, включая пропущенные короткие импульсы |
| D07 | Partial reads, overlap, gap, route/lock | Непрерывные полные окна, reset state, без stale events |
| D08 | DSP медленнее capture, UI stalled | Память ограничена, drops учтены, UI не блокирует DSP |
| D09 | Профиль на физическом устройстве | p50/p95/p99 DSP time, allocation/GC, CPU/thermal/RAM, battery vs idle при одинаковых условиях; p95 < hop как стартовая цель |
| D10 | 8h screen-off + stop/lock | Нет накопления очередей/памяти, подтверждённый Stop, измеренный расход; без заявлений о гарантии защиты |
| D11 | Калиброванный внешний источник и разные маршруты | Реальная полоса, false positive/negative, известные условия; нет SPL без эталона |
| D12 | Локальный журнал/экспорт/заблокированный vault | Нет PCM и plaintext fallback; минимальные метаданные, лимиты |

D01–D08: JVM fixtures + fake capture; D09–D11: physical lab, сравнение baseline и нового SHA; D12: integration/security tests. Не объявлять device tests пройденными по успешному build. Отчёт включает SHA, профиль устройства/route, Fs/N/H, dataset/version, результаты PASS/FAIL/SKIPPED/NOT RUN. Целевые precision/recall и предел батареи утверждать после исходных измерений, а не выдумывать заранее.

## Источники

- [Android AudioRecord](https://developer.android.com/reference/android/media/AudioRecord)
- [Android AudioFormat](https://developer.android.com/reference/android/media/AudioFormat)
- [SciPy periodogram: scaling](https://docs.scipy.org/doc/scipy/reference/generated/scipy.signal.periodogram.html)
- [SciPy Welch: overlapping segments](https://docs.scipy.org/doc/scipy/reference/generated/scipy.signal.welch.html)

## [MODIFIED] Уточнение M06/M13/M29: аппаратный профиль и self-test (2026-12-18)

Дополнение к D03–D05/D11, без нового milestone. Android AudioManager.getProperty: PROPERTY_SUPPORT_MIC_NEAR_ULTRASOUND и PROPERTY_SUPPORT_SPEAKER_NEAR_ULTRASOUND (API 23+; отдельно для стандартных трактов), PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED (API 24+), PROPERTY_OUTPUT_SAMPLE_RATE/FRAMES_PER_BUFFER. Хранить tri-state REPORTED_SUPPORTED/REPORTED_UNSUPPORTED/UNKNOWN; null/неизвестный ответ не равен false. Это декларации OEM, не измерение конкретного маршрута, SPL или защиты. Android API описывает 18–21 kHz; CDD near-ultrasound проверяет 18.5–20 kHz условно при соответствующей декларации. Не расширять вывод на 21–24 kHz. Nyquist 24 kHz при 48k; более высокий rate не доказывает физическую полосу.

M06: выбирать UNPROCESSED только с API24+ и поддержкой; fallback VOICE_RECOGNITION (по Android без AGC/NS), затем MIC с явным PROCESSING_UNKNOWN, если источник недоступен. Не обещать аппаратный bypass: AudioEffect AEC/NS/AGC только собственная session, проверять isAvailable/hasControl/enabled, ошибки, release; OEM/HAL обработка может оставаться. Не менять глобальные настройки, не обходить mute/permissions. Добавить источник, requested/actual sample rate, route epoch и качество в Capability Profile, отделить declaration/stream/calibrated.

M13: сначала offline PCM fixtures и пассивный спектр; явный foreground self-test с обычным слышимым тестовым сигналом ограниченного уровня — отдельный lab gate после M04–M09/M17, без фонового duplex. Относительная проверка loopback (latency, пропуски, clipping, повторяемость) не абсолютная калибровка: динамик, помещение и микрофон одновременно влияют на результат. Абсолютный отклик/SPL — только внешний калиброванный измерительный тракт; не из dBFS или процента громкости. Никаких активных высокочастотных sweeps на пользовательских устройствах; M18 остаётся research-only. Reset при route change, Lock/Stop, ошибках и истечении времени.

Статус передачи реализации: #11 и #12 уже созданы, CI прошёл; #13 нормализованный спектр — build/API23 PASS, API29 выполнялся при проверке. Все остаются неслитыми draft; см. [актуальные статусы и ответственность](RELEASE_ACCEPTANCE.md#ответственность-документационного-потока-и-актуальная-контрольная-точка-2026-12-18). Сохранить существующие поля/частоты-кандидаты, без новых permissions/FGS/Vault для этих scope. Следующие рекомендации владельцу реализации (не задачи документационного потока): проверка source/route quality, переиспользование workspace и синтетическая регрессия до live DSP.

Источники: [AudioManager](https://developer.android.com/reference/android/media/AudioManager), [MediaRecorder overview](https://developer.android.com/media/platform/mediarecorder), [Android 16 CDD](https://source.android.com/docs/compatibility/16/android-16-cdd), [AOSP preprocessing](https://source.android.com/docs/core/audio/implement-pre-processing), [audio latency](https://developer.android.com/ndk/guides/audio/audio-latency).
