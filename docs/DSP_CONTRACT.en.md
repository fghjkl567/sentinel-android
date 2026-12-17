# DSP and ultrasonic observation contract — M11–M16

[Russian](DSP_CONTRACT.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md) · [M04–M09](AUDIO_SESSION_CONTRACT.en.md)

[ADDED] Design requirements, not implementation. Source review baseline: dev/0.2-diagnostics e5bbb19. Recheck current SHA, M04–M09, M23 and overlap with PR #5 before implementation. No version, API, Vault or CI changes in this docs PR.

## Existing implementation

SpectrumAnalyzer: radix-2 FFT, symmetric Hann window, 7/9/10 broad bands depending on sample rate, top band 14–20 kHz. AudioDiagnostics: PCM16 mono, 2048/4096 frames, partial reads via PcmFrameBuffer, no overlap, RMS dBFS, each Sample delivered on Main. AudioLevelSummary: 3 dB RMS hysteresis and session peak/crossings. MainActivity: 48-frame waterfall limit, thresholds set before start. SpectrumAnalyzerTest covers dominant band, Nyquist, silence and invalid count; AudioObservationTest covers partial reads and RMS. Preserve regressions.

Source observations, not newly reproduced defects:
- DSP-01: broad 14–20 kHz band cannot locate 18–22 kHz peaks or analyze 20–22 kHz.
- DSP-02: current averaged FFT-bin magnitude divides by N without window compensation; values depend on band width and are not calibrated SPL or band RMS dBFS. Do not reuse legacy values as new detector thresholds.
- DSP-03: flooring lower bin and inclusive upper edge may include out-of-band bins or count a boundary twice. New spectral contract uses half-open intervals without silent legacy UI changes.
- DSP-04: Integer.highestOneBit(count) discards a non-power-of-two tail. New analysis requires explicit N and a complete contiguous frame; no silent padding or discard.
- DSP-05: real/imag, Hann and band-list allocations per frame plus UI waits limit performance; measure before optimizing.

## M11 [MODIFIED] Spectral contract

One FFT per window shared by legacy band UI and new detector. Input: generation/route epoch, negotiated client rate, N, hop, monotonic sample position, valid/quality flag. Separate UTC event time from monotonic duration. Use AudioRecord timestamps when available, otherwise sample count plus estimated monotonic start and uncertainty. Client rate may differ from hardware rate due to resampling.

Prefer N=4096, Fs=48000, H=2048; alternatively N=2048 on constrained devices. At 48 kHz N=4096: 11.71875 Hz bins, 85.333 ms window, 42.667 ms hop, 23.4375 windows/s. N=2048: 23.4375 Hz, 42.667 ms, 21.333 ms hop, 46.875 windows/s. Bin spacing is not physical resolution: window and SNR matter. At 44.1 kHz, 22 kHz is very close to Nyquist; do not claim verified coverage.

New normalization (PCM x=s/32768, window w, X unnormalized DFT):
- df=Fs/N; U=sum(w^2); coherent gain=sum(w)/N.
- One-sided PSD P[k]=|X[k]|^2/(Fs*U); double only internal positive bins, not DC/Nyquist. Band power=sum(P[k]*df) for fLow <= k*df < fHigh, with documented edge rule. Level=10*log10(power) relative to full-scale sample amplitude=1; zero floor and separate quality. Full-band RMS of peak=0.5 sine is about -9.03 dBFS.
- Bin-centered sine peak amplitude: 2*abs(X[k])/sum(w) for internal bins; distinguish peak dBFS, band RMS dBFS and PSD dBFS/Hz. Off-bin leakage; optional interpolation requires synthetic accuracy tests. No dB SPL without calibration.
- Preserve analyze/bandLabels/maxFrequency legacy UI API and regressions until explicit scale migration. If metric changes, version it; do not compare old thresholds/history directly.
- Allocate workspace once per session (Hann, FFT arrays, bin map); do not share mutable buffers across sessions. Publish immutable/owned metadata snapshots, never PCM. No Python runtime on Android; SciPy only independent offline oracle for fixtures.

## M12 [MODIFIED] 18–22 kHz detector

Quality: UNAVAILABLE (band absent), PARTIAL (partial coverage), UNCALIBRATED (stream available, path unknown), CALIBRATED (valid profile), INVALID/GAP (loss, mute, clipping, route change). Separate NO_EVENT/CANDIDATE/CONFIRMED_SIGNAL; NO_EVENT does not mean absence of surveillance. Low Fs must not show zero signal as no threat.

Intersect band with valid digital range below Nyquist including guard margin and actual calibration. For uncalibrated paths report digital-stream observations only. Upsampling cannot extend physical bandwidth; Bluetooth/USB route requires re-evaluation. Profile keyed by device, OS, source, route, rate and configuration.

Candidate: local spectral peak, robust noise floor ratio (median/quantiles), band energy, temporal/frequency stability. Compare consistent units, not PSD versus peak. Initial lab tuning option: 10–12 dB above baseline, several consecutive valid windows, 3 dB hysteresis; these values do not promise sensitivity and require fixture measurements. Freeze baseline during active events, mute or self playback; show warm-up. Account for short pulses and gaps as limitations; do not zero-fill gaps. Merge events by monotonic time, frequency proximity and configurable gap; reset on generation/route change.

## M13 [MODIFIED] Calibration and quality

Separate digital verification (synthetic PCM), stream verification (real AudioRecord), and hardware validation (external measured reference, controlled acoustics). Measure input and output separately: response, noise floor, clipping, filtering/AGC, repeatability and routing. A phone's uncharacterized own speaker cannot establish absolute mic calibration. No default high-frequency test playback on user devices. Lab tests require safe level, bounded duration and conditions, no headphones for NUHF, no suppression efficacy claim before validation. Calibration UNKNOWN on configuration change; never fabricate sensitivity.

## M14 [MODIFIED] UI and history

Preserve RMS, peak, threshold crossings, themes and waterfall. Separate broadband RMS threshold and ultrasonic relative threshold. Refresh UI independently of DSP; 10–20 FPS initial target, not a guarantee. Fixed frame/byte history budget (existing 48 frames until separate optimization); show gaps, age and coverage. No waterfall rendering screen-off. PIN Lock/Stop follow M04–M09; reject late snapshots after Lock. No PCM recording or automatic spectrogram export by default.

## M15 [ADDED] Events

Agree M23 before integration: ULTRASONIC_SIGNAL_DETECTED, schema version, session-local generation, wall time, monotonic duration, observed frequency/relative level, coverage/calibration/quality, attribution UNKNOWN. Metadata only; no promise of beacon/app/source identification. Dedup/rate limit, bounded retention, opt-in export. Do not change EventLogger format in DSP PR; locked PIN vault uses agreed bounded drop policy, no plaintext fallback. No concurrent masking and detection before separate validation.

## M16 [ADDED] Resource budgets and tests

Balanced (continuous 48k where available), Precision (selectable N/overlap), Eco (explicit duty cycle with possible misses). Never silently reduce Fs below required band. Detector gets ordered windows via bounded queue; UI latest-only. No Main-thread capture wait; count overload losses and reset detector, expose gaps. No NDK, wake lock, FFT library or new permissions without measured need and review.

Acceptance (design criteria; tests not executed):

| ID | Test | Expected |
|---|---|---|
| D01 | Legacy SpectrumAnalyzerTest/AudioObservationTest | No regression |
| D02 | Zero PCM, DC, clipping, invalid count | Finite outputs, quality flag, no false event |
| D03 | Bin-centered sine, peak=0.5, 48k, N4096 | Peak about -6.02, integrated RMS about -9.03 dBFS; 0.1 dB synthetic tolerance |
| D04 | 18/19/20/21/22 kHz, off-bin and multi-tone | Estimate within available band; isolated peak within one bin at fixture SNR; correct edges |
| D05 | 16/32/44.1/48k, Nyquist/guard | Honest UNAVAILABLE/PARTIAL/UNCALIBRATED; no guaranteed 22k |
| D06 | Noise, harmonics, pulses, repeat/gap | Fixed seed labeled dataset; precision/recall and latency including missed short pulses |
| D07 | Partial reads, overlap, gap, route/lock | Contiguous complete windows, state reset, no stale events |
| D08 | DSP slower than capture, UI stalled | Bounded memory, accounted drops, UI does not block DSP |
| D09 | Physical-device profiling | p50/p95/p99 DSP time, allocation/GC, CPU/thermal/RAM, battery vs idle under same conditions; p95 < hop initial target |
| D10 | 8h screen-off + stop/lock | No queue/memory growth, confirmed Stop, measured energy; no guaranteed protection claims |
| D11 | Calibrated external source and routes | Real band, false positives/negatives, known conditions; no SPL without reference |
| D12 | Local journal/export/locked vault | No PCM/plaintext fallback; minimal metadata and limits |

D01–D08: JVM fixtures + fake capture; D09–D11: physical lab, compare baseline and new SHA; D12: integration/security tests. Build success is not device validation. Report SHA, device/route profile, Fs/N/H, dataset/version, PASS/FAIL/SKIPPED/NOT RUN. Approve precision/recall and battery targets after baseline measurements rather than inventing them.

## References

- [Android AudioRecord](https://developer.android.com/reference/android/media/AudioRecord)
- [Android AudioFormat](https://developer.android.com/reference/android/media/AudioFormat)
- [SciPy periodogram: scaling](https://docs.scipy.org/doc/scipy/reference/generated/scipy.signal.periodogram.html)
- [SciPy Welch: overlapping segments](https://docs.scipy.org/doc/scipy/reference/generated/scipy.signal.welch.html)

## [MODIFIED] M06/M13/M29 refinement: hardware profile and self-test (2026-12-18)

Add to D03–D05/D11, no new milestone. Android AudioManager.getProperty: PROPERTY_SUPPORT_MIC_NEAR_ULTRASOUND and PROPERTY_SUPPORT_SPEAKER_NEAR_ULTRASOUND (API 23+; separate default paths), PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED (API 24+), PROPERTY_OUTPUT_SAMPLE_RATE/FRAMES_PER_BUFFER. Tri-state REPORTED_SUPPORTED/REPORTED_UNSUPPORTED/UNKNOWN; null/unrecognized is not false. OEM declarations, not measurements of actual route, SPL or protection. Android API describes 18–21 kHz; CDD near-ultrasound tests 18.5–20 kHz conditionally on declaration. Do not extrapolate to 21–24 kHz. Nyquist 24 kHz at 48k; higher rate is not proof of physical bandwidth.

M06: select UNPROCESSED only API24+ with support; fallback VOICE_RECOGNITION (Android documents no AGC/NS), then MIC with explicit PROCESSING_UNKNOWN if source unavailable. No guaranteed hardware bypass: AudioEffect AEC/NS/AGC only on own session, check isAvailable/hasControl/enabled, errors and release; OEM/HAL processing may remain. No global setting changes or mute/permission bypass. Record source, requested/actual sample rate, route epoch and quality in Capability Profile; separate declaration/stream/calibrated.

M13: offline PCM fixtures and passive spectrum first; explicit foreground self-test with ordinary audible limited-level test signal is a separate lab gate after M04–M09/M17, no background duplex. Relative loopback check (latency, gaps, clipping, repeatability) is not absolute calibration: speaker, room and microphone all affect the result. Absolute response/SPL requires external calibrated instrumentation; never infer from dBFS or volume percentage. No active high-frequency sweeps on user devices; M18 remains research-only. Reset on route change, Lock/Stop, errors and deadline.

Implementation handoff status: #11 and #12 now exist with passing CI; #13 normalized spectrum core has build/API23 PASS, remaining API29 pending at inspection. All remain unmerged drafts; see [current evidence and ownership](RELEASE_ACCEPTANCE.en.md#documentation-ownership-and-evidence-update-2026-12-18). Preserve existing fields/rate candidates and no new permissions/FGS/Vault changes for these scopes. Next implementation recommendations (not tasks executed by documentation workstream): verify source/route quality, workspace reuse and synthetic regression before live DSP.

References: [AudioManager](https://developer.android.com/reference/android/media/AudioManager), [MediaRecorder overview](https://developer.android.com/media/platform/mediarecorder), [Android 16 CDD](https://source.android.com/docs/compatibility/16/android-16-cdd), [AOSP preprocessing](https://source.android.com/docs/core/audio/implement-pre-processing), [audio latency](https://developer.android.com/ndk/guides/audio/audio-latency).
