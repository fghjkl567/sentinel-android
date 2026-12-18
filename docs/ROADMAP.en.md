# Roadmap

**Reading status:** product backlog and historical feature checkboxes. For implementation dependencies see [M01–M40](ACOUSTIC_ROADMAP.en.md); for exact current release evidence see [acceptance](RELEASE_ACCEPTANCE.en.md#current-checkpoint-2026-12-18). Checkboxes are not production certification.

## Compatibility baseline
- [x] Minimum API 23 (Android 6.0); installed-APK smoke tests on API 23/29 passed at d2ab427
- [ ] Validate permission dialogs, audio capture and Keystore on physical Android 6.0 / API 23 devices
- [ ] Evaluate a separate API 19 / Android 4.4 legacy client; do not weaken the primary app security model for compatibility

## 0.1 — foundation
- [x] Local Device Capability Profile with explicit refresh; no extra permissions or network requests
- [x] Compose application shell
- [x] Local-first privacy policy
- [x] Structured local encrypted event journal; export remains TODO
- [x] Explicit microphone permission flow
- [x] User-started AudioRecord session with visible measurement state
- [x] Live RMS signal level in dBFS; samples discarded in memory
- [x] Live FFT spectrum with dynamic bands selected from actual AudioRecord sample rate
- [x] Device Capability Profile: Android/API level, audio sample-rate candidates from minimum-buffer queries, telephony/microphone features, granted permissions and Keystore availability
- [ ] Calibrated frequency-response diagnostics and device-specific input report
- [x] Probe microphone sample rates (48/44.1/32/16 kHz)
- [x] Respect Nyquist limit and omit unsupported bands
- [ ] Calibrate actual microphone response; high sample rate does not guarantee ultrasonic sensitivity
- [ ] Ultrasonic analysis where hardware and audio path support it
- [ ] Low-frequency/infrasound assessment where sensor response supports it
- [ ] Test tones, noise-floor baseline and repeatable reports
- [x] GitHub Actions debug build, JVM tests, Android Lint and APK artifact workflow
- [x] Tag-triggered signed APK/AAB workflow (requires signing secrets)
- [ ] Configure signing secrets and publish first signed release

## 0.2 — device privacy
- [ ] Installed-app permission inventory (Sentinel currently inspects its own permissions only)
- [x] Inspect Sentinel's own sensitive permissions and grant state
- [x] Link to Android privacy dashboard and Sentinel app settings
- [ ] App-op/privacy guidance using public Android APIs
- [x] User-triggered read-only cellular snapshot through public Android telephony APIs
- [x] Explain permission/device limits; no silent scanning or upload
- [x] Persistent local diagnostic event history; cellular baseline/freshness comparison remains TODO
- [ ] Local environment baseline with confidence, timestamps and user-controlled retention
- [ ] Broader cellular coverage across radio technologies and OEM variants

## 0.25 — cellular security
- [x] Read available serving/neighbor-cell metadata through permitted Android APIs
- [ ] Track Cell ID, TAC/LAC, MCC/MNC, RAT, channel/band and signal changes where exposed
- [x] Initial conservative indicators for 2G registration, serving-cell changes and large signal steps
- [ ] Broader RAT-aware heuristics for possible rogue BTS / IMSI-catcher indicators
- [x] Explicit OpenCellID lookup with per-request key, response validation and session cache
- [ ] Add other legally usable cell database adapters
- [x] API key is entered per request and not persisted; session cache and local throttling
- [x] OpenCellID attribution and CC BY-SA 4.0 disclosure
- [ ] Encrypted persistent cache and additional providers
- [x] Explain missing fields, platform restrictions, cache age and non-forensic limits
- [ ] Calibrated confidence rationale across multiple observations
- [ ] No silent scanning, interception or collection of other subscribers' identifiers

## 0.26 — mobile-network ciphering
- [ ] Display the negotiated GSM air-interface cipher only when a trusted modem/diagnostic source explicitly exposes it; never infer it from signal strength or RAT alone
- [ ] Explain A5/0 (no GSM air-interface ciphering), legacy A5/1 and A5/2, A5/3 (KASUMI), and A5/4 (128-bit key variant), with security status and historical context
- [ ] Distinguish GSM A5 ciphering from UMTS/LTE/5G security algorithms and end-to-end app encryption
- [ ] Attach source and timestamp to every cipher observation; display “unknown/not exposed” when Android does not expose the negotiated algorithm
- [ ] No passive interception, IMSI capture, downgrade attempts, or definitive IMSI-catcher claims

## 0.3 — network diagnostics
- [ ] Opt-in local VPN metadata inspection
- [ ] DNS and connection event logging
- [ ] Clear limits and no unsupported attribution claims

## 0.35 — active privacy controls
- [ ] Audio masking mode, separate from microphone diagnostics, with explicit start/stop and visible playback state
- [ ] Locally generated noise with adjustable level, spectrum/profile and safe output-level guidance
- [ ] User-imported audio tracks through Android Storage Access Framework; selectable track/noise mix, playback order and per-profile settings
- [ ] Audio focus, output-route changes, interruption handling and foreground-service notification for background playback
- [ ] Masking must not capture microphone audio or upload audio; imported files remain user-controlled
- [ ] Wireless privacy profiles showing airplane mode, Wi-Fi, Bluetooth, mobile-network and location state
- [ ] Open relevant Android system panels/settings where direct control is restricted; never silently toggle protected system settings
- [ ] Read-only cellular network-mode status and guided links to preferred-network settings; direct 2G/3G/LTE/5G switching only where explicitly permitted by platform/OEM
- [ ] Location-source and triangulation analysis combining available cell, Wi-Fi and GNSS observations with timestamps and confidence
- [ ] User-controlled privacy profiles and checklists; clearly distinguish observed state from actions the app cannot perform
- [x] Live acoustic observation: level meter, spectrum and bounded in-memory spectrogram
- [ ] Configurable ultrasonic observation band (including 17.8–20 kHz only when the device's actual input path supports it); show sample rate, Nyquist limit and hardware caveats
- [x] Session peak RMS and adjustable threshold-crossing counter with hysteresis; no audio or threshold events persisted (dev CI 50138415768 at e5bbb19 passed; physical audio not verified)
- [ ] Timestamped event timeline and optional local spectrogram snapshots; never save raw microphone audio by default
- [ ] Separate "observe" from "mask": observation is read-only analysis; masking playback is a distinct explicit action
- [ ] Main / detailed information switch for map and acoustic views; concise overview by default, technical metadata on demand
- [x] App appearance settings: System / Light / Dark theme, persisted locally
- [ ] Map screen with a user-selectable provider: Google Maps, Yandex Maps and OpenStreetMap
- [ ] Provider-neutral map layer for current location (only after permission and explicit user action), cell observations, user annotations and confidence/accuracy overlays
- [ ] Provider settings, attribution, API-key handling and graceful fallback; never embed private provider keys in the APK
- [ ] Optional offline maps only through provider-approved downloads or a compliant OpenStreetMap tile/data source; respect licensing, attribution and tile usage policies
- [ ] Keep map rendering separate from location collection; no background location tracking by default

## 0.4 — protected local vault
- [x] Specify App Lock and Duress PIN flow
- [x] Initial optional PIN setup and unlock UI
- [x] PBKDF2-HMAC-SHA-256 verifier plus Android Keystore HMAC key
- [x] Escalating delay after repeated incorrect PIN attempts
- [x] Background lifecycle handling with process lifecycle ON_STOP
- [x] Auto-lock toggle and configurable grace period (immediate/1/5/15/30/60 minutes)
- [x] Independent stop-microphone-on-background setting
- [x] Manual lock action
- [x] Configurable lifecycle timeout
- [ ] Explicit disable/change PIN flow
- [x] Standalone AES-256-GCM vault primitive with dedicated Android Keystore key
- [x] EventLogger integrated with authenticated AES-GCM vault; legacy migration requires read-back verification
- [ ] Implement a distinct Duress PIN with an irreversible, clearly documented emergency flow; destructive behavior must never run during setup or verification
- [ ] Bind the primary PIN to vault access using a random data-encryption key (DEK), a PIN-derived wrapping key and a Keystore-held pepper; never derive the vault AES key directly from a short PIN
- [ ] Test every migration interruption point: before/after temporary ciphertext write, wrapped-key write, manifest switch and old-key deletion; recovery must select one complete format and never silently discard the only decryptable copy
- [ ] Test wrong PIN, corrupted wrapper, missing Keystore pepper, tampered ciphertext, process restart and device reboot; every failure must remain fail-closed
- [ ] Keep the unwrapped DEK only in a short-lived in-memory session; clear session references on Emergency Lock, auto-lock, background timeout and app exit

- [ ] Revoke/destroy the wrapped vault key first, verify the vault is no longer decryptable, then perform best-effort ciphertext/file cleanup
- [ ] Add optional emergency-contact notification with explicit opt-in, preconfigured recipients/message, delivery-state reporting and a clear offline/failure path; do not promise silent or guaranteed delivery
- [ ] Add a guest PIN as a restricted view over explicitly allowlisted data, not a duplicate full vault or second copy of app data
- [ ] Add a non-destructive Emergency Lock distinct from Duress; clear sensitive UI/session state without deleting keys or history
- [ ] Define recovery, re-enrollment and accidental-trigger safeguards; confirmed Duress activation must not be reversible through ordinary unlock
- [ ] Test process death, interrupted erasure, Keystore invalidation, storage-full conditions, notification failure and repeated activation
- [x] Android instrumentation tests authored for vault round-trip, tamper detection, key revocation and journal migration; runtime execution on a working emulator/device remains to be confirmed
- [ ] Verify backup/restore exclusions

## 0.45 — emergency security and storage discipline
- [ ] Treat device storage as constrained everywhere: every cache, journal, snapshot, map/offline asset and imported-media workflow needs a documented bound and cleanup policy
- [ ] Keep rolling acoustic history in memory with a fixed frame limit; persist only user-requested compact snapshots
- [ ] Bound event-journal size/retention and provide user-controlled cleanup
- [ ] Do not duplicate imported media or create full duplicate vaults for guest/decoy access; use Storage Access Framework references where possible
- [ ] Apply explicit quotas and eviction rules to caches and optional offline assets; never consume unbounded storage silently
- [ ] Do not claim secure physical overwrite on NAND flash; cryptographic erasure of per-vault keys is the primary emergency destruction mechanism
- [ ] Include exports, Android backups, screenshots, notification previews and copies outside Sentinel's vault in the threat model
- [ ] Document that ordinary Android apps cannot wipe the whole device or other apps' data without separate system authority

## Security notes
- The PIN gate protects entry to the app. Event history is encrypted with a dedicated Android Keystore AES-GCM key, but PIN is not cryptographically bound to vault access and does not unlock/decrypt the vault.
- The PIN verifier is a salted PBKDF2 result additionally keyed with a non-exportable Android Keystore HMAC key. This is not a substitute for vault encryption.
- Do not enable Duress Mode until PIN-bound key wrapping, crash-safe migration, key revocation and emergency behavior are implemented and device-tested. Journal encryption is implemented; Duress Mode is not.
- Duress Mode must not promise a full-device wipe or reliable NAND overwrite. Its supported target is cryptographic erasure of Sentinel-controlled data followed by best-effort file cleanup.
- Guest access, if implemented, is a restricted projection of explicitly allowed data; it must not require a second full data store. Storage constraints apply across all features, not only the vault.
- At least one completed CI run has passed. Debug APKs are temporary CI artifacts, not signed production releases.

## Cross-platform compatibility
- Keep vault and event schemas versioned and platform-neutral.
- Implement platform-specific secure-key-store adapters; do not assume identical capabilities.
- Run shared cryptographic test vectors on every supported platform.
- Publish build variants from a shared codebase rather than maintaining duplicate apps.

## Acoustic measurement notes
- Microphone response and sample rate vary by handset.
- Ultrasonic analysis is possible only if the actual input hardware and audio path preserve those frequencies.
- Detected sound energy is not evidence of covert surveillance.
- A loudspeaker-as-microphone hardware modification cannot be reliably identified by a normal Android app.

## [ADDED] Ordered milestones and acceptance gates
See [M01–M40, Android 12–16 and acoustic architecture](ACOUSTIC_ROADMAP.en.md). Original scope and checkboxes remain; this is a sequencing refinement, not implementation. Current dev CI at e5bbb19 passed; API 36 matrix remains unresolved. Complete existing audit/internal testing and PIN-vault safety work without waiting for new audio features.

## Implementation contracts and release gates

See [complete index](ACOUSTIC_ROADMAP.en.md) and [release acceptance/handoff](RELEASE_ACCEPTANCE.en.md). All original scope remains; the proposed 18–22 kHz band does not replace the original configurable 17.8–20 kHz option. Existing standalone migration coordinator v3 and tests are not EventLogger integration.
