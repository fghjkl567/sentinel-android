# Development sequence and acoustic security

**Current evidence:** [release checkpoint](RELEASE_ACCEPTANCE.en.md#current-checkpoint-2026-12-18) and [CI/CD](CI_CD.en.md). Dated baseline below is historical; later success/failure supersedes it only for the corresponding artifact.

Updated 2026-12-17. **Design proposal, not implementation status.** The original [Roadmap](ROADMAP.en.md) retains its tasks and checkboxes; this document specifies dependencies and acceptance gates. [Russian](ACOUSTIC_ROADMAP.md).

## Historical baseline and enduring priorities

- main d87f8c4; dev/0.2-diagnostics e5bbb19, [CI 50138415768](https://github.com/fghjkl567/sentinel-android/actions/runs/50138415768) success.
- integration/0.1.0-audit a48f12b, [PR #5](https://github.com/fghjkl567/sentinel-android/pull/5) draft, [CI 50142934076](https://github.com/fghjkl567/sentinel-android/actions/runs/50142934076) success. PR #6 (OpenCellID bounds) separate; neither is assumed merged.
- qa/device-matrix 93bd944, [CI 50144904362](https://github.com/fghjkl567/sentinel-android/actions/runs/50144904362) failure: build and api35-modern succeeded, api36-wide failed on exact APK installation and virtual-device compatibility step. The [api36-wide log](https://github.com/fghjkl567/sentinel-android/actions/runs/50144904362/job/154628393222) reports Google APIs Intel x86_64 System Image preparation `Error on ZipFile unknown archive`, then ADB `could not connect to TCP port 5554: Connection refused`. Classification: emulator provisioning/startup infrastructure failure before APK verification, not a confirmed application bug. Retry with a valid image, boot readiness checks and installation of the same APK; API 36 remains NOT VERIFIED. No physical device or production APK validation.
- Documentation PR #7: [CI 50149913324](https://github.com/fghjkl567/sentinel-android/actions/runs/50149913324) succeeded for prior head 370eb13; build and vault-instrumented passed, audio-api23 and internal-smoke were skipped. Debug artifact was published for the test merge SHA, not physical validation or a production release. Do not apply this result to new SHAs without checking.
- Earlier installed-APK smoke tests on API 23/29 passed at d2ab427, not physical audio tests. minSdk 23, compileSdk/targetSdk 35; API 19 remains separate legacy evaluation without weakening security.
- Complete audit integration and closed 0.1.0 testing first (M01/M03). Continue existing M26/M28 separately: authenticated migration manifest, recovery and PIN-session store tests before switching EventLogger. Retain the old journal/key until verified transactional commit; Duress disabled. Do not block existing security fixes on new features.
- Acoustic path: M02/M04–M10 then M11–M16. Agree M23 event contract before M15; integrate events without conflicting with M26. M13 is required for efficacy claims. M19 precedes background M17/M20; M18 only after physical safety evaluation. M21/M22 follow M07/M09. M29–M36 independent, preserve existing diagnostics. M37–M40 are gates for each release, not only 1.0.
- Do not renumber versions or rename branches just to match M-IDs. No merge to main, tags or publication without owner approval. Closed debug builds are not production.

## [ADDED] Threat model and contracts

Unprivileged Kotlin/Compose app using public Android APIs; no root, Shizuku, Sui, Dhizuku, Device Owner, Accessibility/Usage Stats for surveillance of other apps, or hidden APIs. No guarantee against privileged/system clients, root, compromised OS, external microphones or modified hardware. Stream probes cannot reliably detect a speaker repurposed as a microphone. System Mic access is a stronger built-in control for the device mic; Sentinel cannot programmatically toggle it.

Extend AudioDiagnostics/SpectrumAnalyzer instead of adding a second capture engine. One AudioRecord owner and serialized transitions; playback separate. Compose observes StateFlow: Idle/Starting/Active/Degraded/Silenced/Suspended/Stopping/Error; Active means only a confirmed own session. Observe, Mic Reservation and Ultrasound Watch share capture; Masking separate. No simultaneous capture and masking until specially validated. Capability Profile exposes negotiated rate, route, source and supported/calibrated band. Avoid wholesale package moves.

## [ADDED] Android 12–16

- API 23: runtime RECORD_AUDIO, fallback without tile; API 24+: TileService, AudioManager recording callback and UNPROCESSED when supported; API 26+: notification channel, foreground startup; API 28+: FOREGROUND_SERVICE.
- API 29+: shared input policy; own recording callback, isClientSilenced(), route and read errors. Priority can give audio to another client and silence ours; absence of conflicts is not proof of exclusivity.
- API 30+: consider setPrivacySensitive(true) separately for reservation, not absolute protection; UNPROCESSED/documented fallback for measurement. Audio Focus coordinates playback, not microphone access detection.
- API 31+: background FGS limits, green privacy indicator and system Mic access. Do not hide them. API 33+: POST_NOTIFICATIONS and user/system app stop; notification denial is not an FGS prohibition but explain reduced visibility.
- API 34+: declare microphone type and FOREGROUND_SERVICE_MICROPHONE with implementation; check while-in-use RECORD_AUDIO before start from visible Activity. Separate mediaPlayback FGS and permission. Handle SecurityException, ForegroundServiceStartNotAllowedException and timely startForeground; services non-exported. API 35+: audio focus requires top app or FGS at target 35+; no microphone FGS start from BOOT_COMPLETED. API 36: separate regression including background jobs and UI. New standard Play apps/updates require target 36 from 2026-08-31; not a blocker for closed sideload APK.
- Screen-off, device keyguard and Sentinel PIN are distinct. Opt-in continuation of a previously user-started session respects independent mic auto-stop preference and existing mandatory stop/clear on PIN-lock. No new microphone FGS from ACTION_SCREEN_OFF, timer, WorkManager or reboot. START_NOT_STICKY default; actual Idle after process death. No retry loops.
- TileService API 24+, direct stop of active session, start via visible Activity; API 34+ startActivityAndCollapse(PendingIntent), unlockAndRun for protected actions. State from controller, not persisted flags.

## [MODIFIED] Acoustic design, DSP and tests

References: PilferShush separates passive capture and NUHF playback (F-Droid description, not verified efficacy); UltraSound Detector offers frequency threshold/background alerts (internal FFT not verified); Micro Guard offers logging and UX (extra privileges; do not copy universal-blocking claims); Privacy Flip offers lock/unlock, tiles and profiles (root/Sui/Shizuku/Dhizuku, the latter two can be rootless but require special authority). Check licenses before any code reuse; FFT is an independent design.

- Mono PCM16, 48 kHz preferred, 44.1/32/16 fallback by actual config. FFT 2048/4096, Hann, 50% overlap as initial experiment; 4096/48k gives 11.72 Hz bins and 85.3 ms window. Analyze below Nyquist with margin and verified audio path; 24 kHz is at Nyquist at 48 kHz. Upsampling cannot recover missing frequencies.
- Reusable arrays, bounded ring buffer, backpressure, DSP off UI, 10–20 FPS measurable UI target, no waterfall rendering screen-off. Eco duty cycling may miss short beacons; Balanced continuous; Precision/Lab explicit. Goertzel only after profiling for individual frequencies.
- Noise floor, relative band energy, duration/stability, hysteresis and debounce. Discard invalid/silenced frames. Synthetic tones, noise, aliasing, pulses, false-positive/negative fixtures; real measurements with external reference and known audio path. Signal is not evidence of tracking; dBFS is not dB SPL.
- AudioTrack separate from capture; handle write errors/underruns, routes and focus loss. Ordinary masking is explicit playback: built-in speaker, external Bluetooth/USB/wired audio, headphones or combined output only where actual Android/OEM routing supports it. White/pink/brown noise, MP3/WAV via SAF, mixing, profiles and schedules; scheduling does not authorize new background microphone FGS starts, and background playback has its own FGS policy. Never force unsupported routes; headphones do not protect against external microphones. Experimental 18–24 kHz is not guaranteed inaudible; audible artifacts, hearing/animal risk and unverified efficacy. Controlled laboratory only, no headphones, measured SPL before bounded level/duration, stop on route change. Never ship active NUHF enabled by default.
- EventLogger records observable facts only: MIC_CAPTURE_SILENCED/RESTORED, AUDIO_ROUTE_CHANGED, PERMISSION_REVOKED, FOREGROUND_START_DENIED, ULTRASONIC_SIGNAL_DETECTED. No PCM, coordinates, PIN, API keys, other subscribers' identifiers. attribution=UNKNOWN unless trusted source; cannot guarantee a log of all third-party attempts. No bypass or plaintext on PIN-vault lock; agree bounded in-memory/drop policy separately.
- Tests: repeated start/stop, partial reads, cancellation/PIN-lock races, calls/VoIP, other recorder, assistant, system Mic access, permission revocation, notification/FGS denial, Bluetooth/USB route, screen, process death/force stop/reboot, CPU/RAM/battery soak, offline, storage-full and tampered vault. Emulators do not verify acoustic hardware or real OEM policy.

## Milestones: one task = one chat = one reviewable PR

[ADDED] new; [MODIFIED] refinement of existing scope. P0 mandatory gate, P1 core, P2 extension. Rows are scope/acceptance, not completion marks. Dependency order above.

| ID | Priority | Change | Task | Acceptance / boundary |
|---|---|---|---|---|
| M01 | P0 | [MODIFIED] | Integration and internal APK | Compare PRs #5/#6 against dev; verify artifacts and regressions without merging main. |
| M02 | P0 | [ADDED] | Threat model and contracts | No-root boundaries, ADR, states and evidence sources; [threat model](THREAT_MODEL.en.md) |
| M03 | P0 | [MODIFIED] | Android matrix and target SDK | API35/36 positive emulator evidence exists; current RC integration failed. [Current evidence](RELEASE_ACCEPTANCE.en.md#current-checkpoint-2026-12-18); SDK36 separately. |
| M04 | P0 | [ADDED] | ProtectionController | Single session owner, serialized transitions; race tests. |
| M05 | P0 | [MODIFIED] | Permissions and visibility | Denial/revocation, notifications, Mic access, system indicator; no bypass. |
| M06 | P0 | [MODIFIED] | AudioCaptureEngine | Extend AudioDiagnostics/PcmFrameBuffer; partial reads, cancellation and release. |
| M07 | P0 | [ADDED] | Microphone FGS | Visible start, Stop, screen-off, denied background start; instrumentation. |
| M08 | P1 | [ADDED] | Mic Reservation | Opt-in session without PCM persistence; verify priorities on devices. |
| M09 | P0 | [ADDED] | Audio Conflict Monitor | Callbacks, silenced, route, errors; unknown attribution; no resource-grabbing loop. |
| M10 | P1 | [MODIFIED] | Privacy Dashboard | Actual states, system settings, package visibility limits. |
| M11 | P1 | [MODIFIED] | FFT DSP | Windows, buffers, normalization, synthetic vectors and partial frames. |
| M12 | P1 | [MODIFIED] | Ultrasound Watch | 18–22 kHz only in supported band; noise floor and hysteresis. |
| M13 | P1 | [MODIFIED] | Calibration | External reference, input/output measurement; unsupported/unknown instead of zero. |
| M14 | P1 | [MODIFIED] | Waterfall UI | Preserve dev spectrogram, RMS and thresholds; independent UI refresh. |
| M15 | P1 | [ADDED] | Acoustic events | Metadata, deduplication, false alarm evaluation; not proof of surveillance. |
| M16 | P0 | [ADDED] | Power and performance | Profile CPU/memory/heat, soak test, bounded queues. |
| M17 | P1 | [MODIFIED] | AudioMaskingEngine | Separate AudioTrack, explicit controls, safe output; no suppression claims. |
| M18 | P2 | [ADDED] | NUHF Lab | Lab-only safety and efficacy evaluation; disabled by default. |
| M19 | P0 | [MODIFIED] | Playback FGS and Audio Focus | Focus, route changes, stop; focus is not evidence of capture. |
| M20 | P2 | [MODIFIED] | SAF and audio profiles | User tracks without copying, noise/mixing, profiles and schedules subject to OS restrictions, quotas and access revocation. |
| M21 | P1 | [ADDED] | Quick Settings Tile | API 24+, verify state; start via visible Activity, Stop. |
| M22 | P1 | [ADDED] | Screen Lock Automation | Opt-in existing session only; no new mic FGS from screen-off. |
| M23 | P1 | [MODIFIED] | EventLogger | Typed observable events without PCM; no Vault schema change outside dedicated task. |
| M24 | P1 | [MODIFIED] | History and export | Limits, cleanup, explicit export; exclude PIN, coordinates and keys. |
| M25 | P1 | [MODIFIED] | PIN lifecycle | Change/disable PIN, independent mic auto-stop, Emergency Lock. |
| M26 | P0 | [MODIFIED] | PIN-bound Vault | Separate manifest MAC, DEK, crash recovery checks before EventLogger switch. |
| M27 | P2 | [MODIFIED] | Guest/Duress | Only after M26 and security review; no duplicate vault or device wipe claims. |
| M28 | P0 | [MODIFIED] | Storage/Backup | Quotas, backup exclusions, storage exhaustion; no plaintext fallback. |
| M29 | P1 | [MODIFIED] | Capability Profile | Actual API/route, stream probe is not calibration. |
| M30 | P2 | [MODIFIED] | Cellular Watch | RAT-aware baseline, confidence, bounded OpenCellID; no IMSI-catcher proof. |
| M31 | P2 | [MODIFIED] | Mobile Cipher | A5/0–A5/4 reference; negotiated cipher only from trusted source. |
| M32 | P2 | [MODIFIED] | Wireless Privacy | Read-only states and system panels, preserve feature/wireless-status work. |
| M33 | P2 | [MODIFIED] | Network Watch | Separate opt-in VPN, DNS/metadata, no MITM. |
| M34 | P2 | [MODIFIED] | Location Fusion | GNSS/Wi-Fi/cell with age and uncertainty; no background collection by default. |
| M35 | P2 | [MODIFIED] | Maps | Google/Yandex/OSM, provider-neutral, licensing and cache limits. |
| M36 | P2 | [MODIFIED] | Incident Reports | User reports, sources and limitations, safe export. |
| M37 | P0 | [MODIFIED] | Device Lab | Physical devices, calls, routes, screen, battery and API 23–36. |
| M38 | P0 | [ADDED] | Security Regression | IPC, permissions, backup, dependency audit, negative tests; map applicable OWASP MASVS controls to MASTG test evidence; [security acceptance](SECURITY_ACCEPTANCE.en.md) |
| M39 | P0 | [MODIFIED] | Release hardening | [CI/CD rollout and signing gates](CI_CD.en.md); exact master CI, signature identity, SHA-256, SBOM, R8 regression, secrets. |
| M40 | P0 | [MODIFIED] | Release Candidate | Verified matrix, changelog, privacy; manual approval. |

## [ADDED] Chat handoff

**Documentation workstream:** [current implementation evidence and ownership](RELEASE_ACCEPTANCE.en.md#documentation-ownership-and-evidence-update-2026-12-18). Code, tests, CI changes and merges belong to the separate implementation workstream. Historical checkpoints below/above are not current status.


At start read actual HEAD/SHA, Roadmap, Architecture, Privacy, tests and open PRs; check overlaps. At end one logical commit, changed files, exact SHA, CI run/results (not run if unexecuted), hardware limits, acceptance and next dependency. No scope changes to other PRs. Preserve separate PIN auto-lock and mic stop preferences, existing UI/history/local data. Local-first; network only by explicit action. Retain all original Roadmap tasks including opt-in emergency contacts, maps/offline, storage budgets and cross-platform schemas. Update RU/EN together; documentation does not override verified code. Before integrating PR #7 into main reconcile seven overlapping documentation paths with PRs #1 and #5 (ARCHITECTURE, DEVELOPMENT, ROADMAP in RU/EN and docs/README.md); path overlap is not proof of line conflicts. PR #6 does not overlap #7 documentation. Preserve capture lifecycle, partial PCM reads, PIN and EventLogger changes from development and audit; do not replace whole files. Approve PIN-bound migration separately; no Duress activation before security review.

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

## [ADDED] M04–M09 implementation contract

[Acoustic session contract](AUDIO_SESSION_CONTRACT.en.md) — source review at e5bbb19, ARCH-01–06, transitions, PIN/Stop priorities, A01–A10 acceptance. CI [50152075582](https://github.com/fghjkl567/sentinel-android/actions/runs/50152075582) for fff45a5: build/vault-instrumented PASS; audio-api23/internal-smoke SKIPPED. PR #7 mergeable/clean at checked base. P2 d4b0107 is separate Gradle Wrapper/CI/signing work; reconcile DEVELOPMENT RU/EN overlap, do not duplicate.

## [ADDED] M11–M16 DSP contract

[DSP and ultrasonic observation contract](DSP_CONTRACT.en.md) — e5bbb19 source review, DSP-01–05, normalization, coverage/calibration, bounded resources and D01–D12. CI [50154120757](https://github.com/fghjkl567/sentinel-android/actions/runs/50154120757) for prior head 3c6805a: build/vault-instrumented PASS; audio-api23/internal-smoke SKIPPED. Implementation and hardware validation not performed. P2 and ci/optimize-android-pipeline remain separate work.

## [ADDED] M17–M22 active privacy contract

[Playback, profiles, TileService and automation](PLAYBACK_AUTOMATION_CONTRACT.en.md) — routing API 23–36, focus/FGS, safe Stop, SAF, bounded scheduling and P01–P13. CI [50158953927](https://github.com/fghjkl567/sentinel-android/actions/runs/50158953927) for c210636: build/vault-instrumented PASS, audio-api23/internal-smoke SKIPPED. PR #5 includes P2 at 6898262; ci/optimize-android-pipeline and integration/ci-p2-optimized remain separate, do not modify. NUHF lab optional until safety established.

## Complete implementation contract index (design only)

- [M04–M09: AUDIO_SESSION_CONTRACT](AUDIO_SESSION_CONTRACT.en.md)
- [M11–M16: DSP_CONTRACT](DSP_CONTRACT.en.md)
- [M17–M22: PLAYBACK_AUTOMATION_CONTRACT](PLAYBACK_AUTOMATION_CONTRACT.en.md)
- [M23–M28: VAULT_EVENT_CONTRACT](VAULT_EVENT_CONTRACT.en.md)
- [M29–M36: DEVICE_NETWORK_CONTRACT](DEVICE_NETWORK_CONTRACT.en.md)
- [M37–M40: RELEASE_ACCEPTANCE](RELEASE_ACCEPTANCE.en.md)

M01–M03 and M10 remain defined in the acoustic roadmap; M37–M40 are recurring gates. Documentation covers all 40 milestones, not implementation status. Start M01/M03 and continue existing M26/M28 separately; see RELEASE_ACCEPTANCE for handoff.
