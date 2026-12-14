# Roadmap

## Compatibility baseline
- [x] Set minimum Android version to API 23 (Android 6.0); CI and device validation continue
- [ ] Validate installation, permissions, audio capture and Keystore on Android 6.0 / API 23 devices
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
- [x] Device Capability Profile: Android/API level, audio probes, telephony/microphone features, granted permissions and Keystore availability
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
- [ ] Live acoustic observation mode inspired by Skewy's live sound/frequency graphs: level meter, rolling spectrum and spectrogram
- [ ] Configurable ultrasonic observation band (including 17.8–20 kHz only when the device's actual input path supports it); show sample rate, Nyquist limit and hardware caveats
- [ ] Live peak/event markers, adjustable sensitivity/threshold, event timeline and optional local spectrogram snapshots; never save raw microphone audio by default
- [ ] Separate "observe" from "mask": observation is read-only analysis; masking playback is a distinct explicit action
- [ ] Main / detailed information switch for map and acoustic views; concise overview by default, technical metadata on demand
- [ ] App appearance settings: System / Light / Dark theme, persisted locally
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
- [ ] Duress PIN and cryptographic erasure
- [x] Android instrumentation tests authored for vault round-trip, tamper detection, key revocation and journal migration; runtime execution on a working emulator/device remains to be confirmed
- [ ] Verify backup/restore exclusions

## Security notes
- The PIN gate protects entry to the app. Event history is encrypted with a dedicated Android Keystore AES-GCM key, but PIN is not cryptographically bound to vault access and does not unlock/decrypt the vault.
- The PIN verifier is a salted PBKDF2 result additionally keyed with a non-exportable Android Keystore HMAC key. This is not a substitute for vault encryption.
- Do not enable Duress Mode until vault and key-revocation flow are implemented and device-tested. Journal encryption is implemented; Duress Mode is not.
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
