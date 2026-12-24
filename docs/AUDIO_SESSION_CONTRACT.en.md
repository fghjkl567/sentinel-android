# Acoustic session contract — M04–M09

[Russian](AUDIO_SESSION_CONTRACT.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md)

[ADDED] Design contract, 2026-12-17; implementation is outside documentation PR #7. Reviewed source baseline: dev/0.2-diagnostics e5bbb19. Recheck SHA and audit integration #5 before implementing. Preserve existing behavior and tests.

## Current implementation and risks

- ARCH-01 (P0): MainActivity checks nonzero PIN grace period on ProcessLifecycle ON_START; moving capture into an FGS requires expiry and sensitive-session termination while backgrounded too. Do not claim a current foreground-only vulnerability without reproduction.
- ARCH-02 (P0): Compose owns captureJob and already retains it until release completes. Transfer ownership without losing this invariant.
- ARCH-03 (P0): Ignore stale callbacks after Stop/Lock or session change, including completion and Waterfall updates. Add race tests.
- ARCH-04 (P1): AudioDiagnostics.capture delivers each Sample using withContext(Main.immediate); a slow UI can hold up capture. Separate acquisition/analysis from latest-only UI.
- ARCH-05 (P1): DeviceCapabilityProfile.inspect uses getMinBufferSize; these are candidates, not proof of working streams or acoustic sensitivity. AudioDiagnostics separately checks initialization/start/recordingState.
- ARCH-06 (P1): SpectrumAnalyzer already uses Hann but allocates real/imag and a list each frame. Optimize the existing algorithm after tests, not an unmeasured replacement.

## M04 [ADDED] Single owner and state machine

Implement pure Kotlin reducer/controller and fake capture backend before FGS. Names are proposals, not a bulk package rename. Serialize commands through one owner (e.g. actor/channel or mutex with documented cancellation rules). Never hold a mutex while awaiting a callback that needs the same mutex.

| State | Event | Result |
|---|---|---|
| Idle | Start, user unlocked and permission available | Starting; new generation |
| Idle | Start without allowed context | Idle/Error with reason; no recorder |
| Starting | Confirmed capture for current generation | Active; no exclusivity claim |
| Starting/Active/Degraded/Silenced | Stop, Lock, revoke or fatal error | Stopping; invalidate delivery, cancel |
| Active | Own isClientSilenced=true | Silenced; silence is not absence of signals |
| Silenced | isClientSilenced=false for same live client | Active/Degraded after config validation |
| Active | Route/config change | Degraded pending re-evaluation; reset partial window |
| Stopping | Start | Reject as busy; no second recorder |
| Stopping | Confirmed release completion | Idle or Error with reason |
| Any | Stale generation event | Ignore |
| Any | New process | Idle; no automatic recovery |

Invariants: at most one owned AudioRecord; start only after previous release; Stop/Lock idempotent; lifecycle, notification, tile and UI send commands to one controller. StateFlow reflects actual state, not persisted intent. Typed errors (permission, background denied, unavailable, silenced, route, read failure); no third-party attribution. Hide sensitive UI immediately at Lock even while release is pending.

## M05 [MODIFIED] Policy priority

PIN/Manual/Emergency Lock, permission revocation and system stop outrank profiles, tiles, schedules and background continuation. Preserve independent stopMicOnBackground. For nonzero grace period use monotonic elapsedRealtime deadline in live session, not only Activity return or exact alarms. After CPU suspension/delay check deadline before processing/publishing further data and stop; do not promise hard real-time timing. If unverified, safe fallback is stopping capture on backgrounding. No capture restoration after process death. No Duress activation or Vault format change.

## M06 [MODIFIED] Capture backend contract

Preserve PCM16 mono, 48/44.1/32/16 kHz candidates, PcmFrameBuffer, cancellation, finally stop/release and PCM cleanup. Confirm actual recorder.sampleRate, format, source and route where API supports them; candidates are not measurements. Accumulate partial nonblocking reads into complete windows; zero read is not an event; distinguish negative codes; ERROR_DEAD_OBJECT ends session, safe restart only on explicit command. No recapture after system mute/revoke. Do not block reading on rendering; bound buffers, count drops/overruns, separate detection from latest-only UI. Reset FFT window after invalid frame or route change. No persisted PCM or PCM in StateFlow; memory clearing best effort.

## M07 [ADDED] FGS

After M04–M06: separate non-exported microphone service, API-appropriate permissions/type, explicit visible Activity start. Notification channel, visible ongoing notification with Stop, timely startForeground, START_NOT_STICKY. Check while-in-use and start eligibility; on exceptions release resources and report Error. Stop/Lock invalidates → cancels → awaits cleanup → stops foreground/service; no false active UI. Service destruction initiates cleanup, process death does not restore session. No mediaPlayback service until M19; no manifest change in documentation PR. No platform restriction bypass.

## M08–M09 [ADDED] Mic Reservation and conflicts

One capture backend, separate reservation mode without DSP or persistent PCM. API 30+ setPrivacySensitive is a policy request, not guaranteed exclusivity. Own AudioRecord callback/isClientSilenced API 29+, AudioManager callback API 24+ as available, route callbacks and errors. Global callbacks are not a complete audit; never guess package identity. API 23–28 limited observability. Audio focus is not capture detection. Yield appropriately to calls/VoIP/conflicts; no aggressive reacquisition loop. Observable minimal events only, integrate via M23 without PIN bypass or EventLogger migration.

## Acceptance

| ID | Test | Expected |
|---|---|---|
| A01 | 100 sequential fake Start/Stop, double Start, Stop before start | at most one backend, release once per created resource |
| A02 | Start A → Stop → Start B; late callback A | neither data nor completion A alters B |
| A03 | Lock during Starting/Active/Silenced/Stopping | immediate UI clearing, eventual release, no restart |
| A04 | Nonzero PIN deadline in background; return before/after expiry | no capture extension after expiry; safe fallback if deadline unverified |
| A05 | Revoke/FGS denial/Mic access off | safe state, no crash/retry loop |
| A06 | Partial/zero/negative read, route change | complete valid windows only; reset; correct error |
| A07 | Silenced true/false, unavailable API | no false guarantee, unknown on older APIs |
| A08 | UI consumer slower than PCM | bounded queue, no DSP blocking on Main; measured drops |
| A09 | API 23/29/31/33/34/35/36, screen-off, notification Stop, process death | API guards, correct lifecycle, no hidden start |
| A10 | Real recorder/call/Bluetooth/USB and 8h soak | measured OEM behavior, limitations, CPU/RAM/battery; no exclusivity claim |

A01–A08: JVM fakes plus applicable instrumentation; A09: emulator/device; A10: physical devices. Preserve AudioObservationTest, AudioDiagnosticsTest and SpectrumAnalyzerTest; deliberately revise contract/test if Main callback delivery changes. Build/vault checks do not replace audio-api23/internal-smoke. Each result PASS/FAIL/SKIPPED/NOT RUN with SHA/run ID; do not transfer results across SHAs.

## PR boundaries and sequence

M04 reducer/fakes/tests; M05 policy and permission/lifecycle tests; M06 backend without FGS; M07 service/notification/manifest; M08 reservation; M09 callbacks. Agree dependencies before M11. M26/M28 and P2 release hardening remain separate parallel work. PR #7 is docs only; no main merge, publication or changes to existing PRs without agreement.
