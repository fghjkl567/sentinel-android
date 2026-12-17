# Active privacy contract — M17–M22

[Russian](PLAYBACK_AUTOMATION_CONTRACT.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md) · [Capture](AUDIO_SESSION_CONTRACT.en.md) · [DSP](DSP_CONTRACT.en.md)

[ADDED] Design requirements, not implementation. Baseline dev/0.2-diagnostics e5bbb19. Recheck integration before implementation. Baseline manifest has no playback/microphone FGS or TileService; preserve current PIN Lock stop behavior. M17 foreground prototype → M19 background playback → M20 profiles; M18 separate after M13 and safety review; M21/M22 after M04–M09 and M19 for playback. Agree M23 before logging events.

## M17 [MODIFIED] AudioMaskingEngine

Ordinary masking is user-controlled audio playback, not proven anti-eavesdropping. No guarantee against external microphones or system recording. One PlaybackController owns AudioTrack and decoder; serialized commands, generation token and release barrier as in capture. ProtectionController coordinates mutually exclusive Capture/Masking until separate validation; switch only after prior resource release. UI shows Starting/Playing/Paused/Degraded/Stopping/Idle/Error and confirmed route, not desired flag.

- Foreground prototype: PCM16 streaming AudioTrack, public media AudioAttributes, white/pink/brown noise, user-selected volume; no voice-call routing, global volume changes, DND or platform bypass. Start at zero gain and ramp to chosen level; digital amplitude limiter is not safe SPL.
- Generator/decoder off Main; bounded buffers, partial writes, underrun/error handling, cancel, stop/flush/release. Negative writes and ERROR_DEAD_OBJECT end session; no infinite restarts. Stop/Lock invalidate commands, release track/focus/decoder/file descriptors and clear transient buffers. No persisted PCM.
- Route preference: System default, Speaker, Wired, Bluetooth, USB, Combined (only with actual OS/OEM support). AudioTrack.setPreferredDevice (API 23+) is a request, not proof; getRoutedDevice (API 23+) valid during playback; AudioRouting callbacks API 24+, legacy AudioTrack listener on API 23. getRoutedDevices API 36 requires compileSdk 36 and runtime guard; with compileSdk 35 do not claim multi-output verification or use reflection/hidden API.
- Do not force concurrent routes via multiple AudioTracks or communication-device APIs. Headphone disconnect, ACTION_AUDIO_BECOMING_NOISY, unexpected route change or inability to confirm selected route: stop/mute and require explicit resume after verification, not automatic speaker playback. Best effort: Android cannot guarantee zero transient sound during hardware switching. Headphones do not mask external microphones.

## M18 [ADDED] NUHF Lab

Separate P2 experiment, excluded from ordinary profiles, tiles, schedules and background sessions. Documented safety assessment and external reference measurements M13 before implementation. No claim that high-frequency sound is inaudible, safe or blocks recording. Audible artifacts and hearing risk to people/animals are possible. No headphones, public spaces, automation or unverified audio path. Controlled laboratory mode only after SPL measurement and agreed safe conditions, bounded duration, immediate Stop on route change/error. If safety cannot be established, defer; not required for first release.

## M19 [MODIFIED] Media playback FGS and Audio Focus

Separate non-exported service, mediaPlayback foreground type and API/target-required permissions, separate notification channel and Stop. Start initiated by visible Activity; handle Android 12+ restrictions, foreground promotion deadline, SecurityException and denied start. START_NOT_STICKY; no resume from persisted flag after process death/reboot/force stop. API 26+ AudioFocusRequest, API 23–25 legacy AudioManager request/abandon; target 35+ focus only top app or FGS. No playback if focus denied, pause/stop on LOSS, LOSS_TRANSIENT and duck request under conservative policy; resume only explicitly while unlocked. Focus does not detect microphone capture. Do not fight calls or route changes. MediaSession if system transport controls needed, commands only to own controller; no remote Start bypassing PIN. Notification Stop without PIN, start/config changes require app gate. POST_NOTIFICATIONS denial does not prohibit FGS, but adopt conservative no-background-playback fallback if clear visibility/Stop unavailable. Never hide system indicators.

## M20 [MODIFIED] SAF, mixing, profiles

ACTION_OPEN_DOCUMENT, read-only URI grant, takePersistableUriPermission only when granted; releasePersistableUriPermission on last reference removal. No MANAGE_EXTERNAL_STORAGE or READ_MEDIA_AUDIO for SAF. MP3/WAV via platform decoder/MediaExtractor or justified media library; validate actual format/errors, bound metadata/duration/decoder count/memory. Stream URI without app-cache copy by default; moved/deleted file, revoked access, offline cloud provider or unsupported format yields explanation and Stop, not hidden download. A user-selected provider may access network; Sentinel does not download music itself. No filenames/URI in exposed logs; store minimal local refs, respect PIN-vault and backup policy. No codec dependency without license/security review.

Profile: version/id, mode, noise/track refs, local gains, preferred route, duration/stop policy, schedule opt-in. No persisted active state. Shared bounded PCM mixer with limiter/clip metrics, no safe-volume claim from digital level. Missing source does not silently substitute audio. Profiles disabled by default; no activation on import.

Schedule: local timezone, DST, missed intervals, idempotency, cancellation on edits, PIN Lock/Stop outrank schedule. First release schedule is reminder only with explicit Activity start; WorkManager is not exact scheduling or permission for background microphone/FGS start. No exact alarm, boot receiver or battery exemptions. Background scheduled media playback requires separate review of current Android rules; never apply to mic/NUHF.

## M21 [ADDED] Quick Settings

API 24+ TileService exported with android.permission.BIND_QUICK_SETTINGS_TILE (signature binding), ACTION_QS_TILE; distinct from non-exported capture/playback services. API 23 in-app button. onStartListening reflects actual controller state; ACTIVE only for confirmed session; Starting/Stopping/unknown neutral/UNAVAILABLE, no false protection. Idle after process death. API 33+ optional requestAddTileService only on explicit action. Active click safely Stops without PIN; otherwise open Activity with explicit immutable PendingIntent API 34+ (Intent.FLAG_ACTIVITY_NEW_TASK), legacy Intent overload API 24–33; unlockAndRun if device unlock needed, then independent Sentinel PIN gate and permission flow. No new capture directly from tile. No filenames, PIN, events or sensitive profiles on lockscreen tile/notification. Repeated clicks idempotent; onStopListening does not itself stop session.

## M22 [ADDED] Screen Lock Automation

Screen-off, keyguard, app background and Sentinel PIN independent; screen-off is not proof of keyguard. Preserve stopMicOnBackground and M05 policy. Opt-in continuation only of previously explicitly started eligible FGS session until PIN deadline/Stop/permission loss. If background deadline validation unproven, safe fallback is Stop on background. No new capture/playback session from ACTION_SCREEN_OFF/ON, USER_PRESENT, timer or boot. Dynamic receivers only during live session, minimal scope and API guards; unregister during cleanup. Screen-on/unlock never auto-resume sound. No Accessibility, Device Owner, root or privileged settings. System Mic access remains manual user control.

## Acceptance

| ID | Test | Expected |
|---|---|---|
| P01 | Capture→Masking→Capture; double start; stale callback | One owner, release barrier, no overlap |
| P02 | Short write, underrun, dead object, cancellation | Bounded buffers, typed error, release once |
| P03 | Focus denial/loss/duck, call, notification Stop | No aggressive reacquire, correct stop |
| P04 | Wired/Bluetooth/USB disconnect, preferred≠actual | Stop/degraded, no automatic speaker fallback |
| P05 | Multi-output API 23–35 and 36 | No false guarantee; API36 after SDK upgrade only |
| P06 | SAF revoked/moved, malformed MP3/WAV, offline | Error/Stop, no copy or broad permissions |
| P07 | Mixing/clipping, profile edit, quotas | Limited digital peaks, bounded memory, no SPL claim |
| P08 | Schedule DST, missed window, duplicate, reboot | Reminder, no hidden start/repeat |
| P09 | Tile API 23/24/33/34/35/36, locked/unlocked | Correct state, secure Activity start, Stop |
| P10 | Screen off/on, PIN grace/lock, process death | No gate bypass, explicit restart only |
| P11 | IPC and notification/Tile intents | Authorized commands only, no exported internal service |
| P12 | Lab safety gate | NUHF disabled, no user activation before review |
| P13 | 8h playback, thermal, battery, routes | Physical device measurements, no leaks |

P01/P02/P06–P08: JVM fakes + fixtures; P03–P05/P09–P11: instrumented/emulator and physical OEM; P12/P13: separate physical lab. All criteria NOT RUN until implemented. Report SHA/run, route, API, profile, PASS/FAIL/SKIPPED/NOT RUN. Build success is not routing/efficacy proof.

## References

- [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack)
- [AudioRouting](https://developer.android.com/reference/android/media/AudioRouting)
- [Audio focus](https://developer.android.com/media/optimize/audio-focus)
- [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [SAF](https://developer.android.com/training/data-storage/shared/documents-files)
- [Quick Settings](https://developer.android.com/develop/ui/views/quicksettings-tiles)
- [TileService](https://developer.android.com/reference/android/service/quicksettings/TileService)

## [MODIFIED] M17–M20/M37: verifiable masking and physical limits (2026-12-18)

Add to P01–P13, no new milestone. Preserve white/pink/brown profiles; speech-shaped and babble are optional ordinary audible profiles from synthetic/licensed test material, not live user speech. Version profile/level/route; no protection claim. Do not optimize interference against a particular third-party device/AI. M11/M13 may measure aggregate spectrum in separate Observe session; online adaptive playback and duplex outside MVP.

Hardware reality: acoustic safes combine sound insulation, geometry and active sound; specialized ultrasonic devices use dedicated transducers. Microphone nonlinearities and spatial blind spots are hardware-dependent. M18 is research assessment, not a promise of intermodulation/saturation, directional beams or 24+ kHz suppression from a normal smartphone. No active NUHF in release; no high-frequency acoustic experiments without external calibration and safety review. RF/EM suppression outside scope; M32 read-only and system panels only. No safety claims from dBFS/volume limiter.

M17/M19: AudioTrack.Builder MODE_STREAM, native output rate/frames per buffer as hints, PERFORMANCE_MODE_LOW_LATENCY API26+ only if measured need; check actual performance mode, underruns API24+, timestamps, route/focus. Stable buffer rather than minimum-latency chase. Off-Main renderer, bounded queue, stop/flush/release, no automatic gain escalation. Low latency does not extend frequency response and may restrict audio effects.

P01 retains normal Capture/Masking mutual exclusion. If separate foreground M13 self-test requires duplex, use only a known local test signal as reference, never route mic PCM into playback or raise gain from summed measurement. Separate clocks/timestamps and route epoch; measure round-trip delay, gaps/drift, residual coupling, stop on uncertainty/clipping/route change. AEC may help assess self echo but changes the measured signal; label raw/processed, no claim of perfect reference subtraction. No PCM or live speech recording. Separate review and tests first; ordinary Observe/Masking remain exclusive.

M13/M37/P12: privacy validation on consented lab data, own devices, synthetic/licensed speech. Compare clean baseline, recordings with ordinary masker and standard processing (pinned RNNoise version, available voice isolation as separate opt-in offline test; proprietary results separate). WER/CER, consented human word recognition, intelligibility and participant comfort, SNR and measured SPL for context. WER is not proof of unrecoverability; no adversarial signal tuning to bypass AI, no real conversations uploaded to cloud. Show residual intelligibility/UNKNOWN and worst-case limitations, no anti-AI claim. New measurements NOT RUN. If speech remains recoverable recommend physical removal of recording devices/isolation rather than increasing volume.

References: [GLUSHILKI review 2026-05-31 (description)](https://www.youtube.com/watch?v=UcQv0zWTv4M), [Aurix acoustic safe (vendor)](https://aurix.ru/product/akusticheskij-sejf-larecz-4/), [Detector Systems (vendor)](https://detsys.ru/catalog/zashchita_telefonov/), [Wearable Microphone Jamming (CHI 2020)](https://sandlab.cs.uchicago.edu/jammer/index.html), [adaptive speech masking study](https://www.sciencedirect.com/science/article/pii/S0003682X2100308X), [RNNoise](https://github.com/xiph/rnnoise), [Krisp voice isolation (vendor)](https://developers-docs.krisp.ai/docs/voice-isolation), [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack), [ICNIRP ultrasound](https://www.icnirp.org/en/frequencies/ultrasound/index.html). Vendor claims and video descriptions are not independent efficacy evidence.
