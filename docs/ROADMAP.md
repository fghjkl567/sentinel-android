# Roadmap

## Compatibility baseline
- [x] Lower minimum supported Android version to API 23 (Android 6.0), pending CI and device validation
- [ ] Validate install, permission flows, audio capture and Keystore behavior on Android 6.0 / API 23 devices
- [ ] Evaluate a separate API 19 / Android 4.4 legacy client (Views UI, blocking AudioRecord path, reduced security capability disclosure); do not weaken the primary app's security model to force compatibility

## 0.1 — foundation
- [x] Local Device Capability Profile with explicit refresh; no extra permissions or network requests
- [x] Compose application shell
- [x] Local-first privacy policy documented
- [x] Structured local encrypted event journal; export remains TODO
- [x] Explicit microphone permission flow
- [x] User-started foreground AudioRecord session with visible recording state
- [x] Live RMS signal level in dBFS; samples are discarded in memory
- [x] Live FFT spectrum with dynamic bands selected from actual AudioRecord sample rate (80 Hz–7/10/14/20 kHz upper range where Nyquist allows)
- [x] Device Capability Profile: local one-screen report of Android/API level, audio input stream probes, telephony/microphone features, granted permissions and Android Keystore availability
- [ ] Calibrated frequency-response diagnostics and device-specific input capability report
- [x] Probe and negotiate microphone input sample rates (48/44.1/32/16 kHz) with initialized and started AudioRecord instances
- [x] Dynamic frequency bands respect the Nyquist limit; unsupported bands are omitted rather than shown as zero
- [ ] Calibrate actual microphone frequency response; high sample rate does not guarantee ultrasonic sensitivity
- [ ] Ultrasonic-band analysis where the microphone and audio path support it
- [ ] Low-frequency / infrasound assessment only where sensor response supports it; document high-pass filtering limits
- [ ] Test tones, noise-floor baseline and repeatable user-guided measurement reports
- [x] GitHub Actions debug build, JVM tests, Android Lint and debug APK artifact workflow
- [x] Tag-triggered signed APK/AAB release workflow (requires owner-configured signing secrets)
- [ ] Configure protected Android signing secrets and publish first signed release

## 0.2 — device privacy
- [ ] Installed-app permission inventory (Android package-visibility restrictions apply; Sentinel currently inspects its own permissions only)
- [x] Inspect Sentinel's own declared sensitive permissions and grant state
- [x] Link to Android's system privacy dashboard and Sentinel app-permission settings
- [ ] App-op / privacy dashboard guidance, using public Android APIs
- [x] User-triggered read-only cellular snapshot through public Android telephony APIs (LTE/WCDMA/GSM/CDMA/5G NR fields where exposed)
- [x] Explain permission and device capability limits; no silent scanning or network upload
- [x] Persistent local diagnostic event history with timestamps; cellular baseline/freshness comparison remains TODO
- [ ] Local environment baseline: compare cell changes over time with confidence, timestamps and user-controlled retention; no automatic uploads
- [ ] Cellular information coverage for additional radio technologies and OEM variants

## 0.25 — cellular security and rogue base-station indicators
- [x] Read available serving/neighbor cell metadata through permitted Android telephony APIs
- [ ] Track changes in Cell ID, TAC/LAC, MCC/MNC, RAT, channel/band and signal metrics where exposed
- [x] First conservative indicators for 2G registration, serving-cell changes and large signal steps; no single indicator is treated as proof
- [ ] Broader RAT-aware heuristic scoring for possible rogue BTS / IMSI-catcher indicators
- [x] Explicit OpenCellID lookup for a serving cell with per-request API key, response validation and session cache
- [ ] Add other legally usable cell database adapters
- [x] OpenCellID API key is entered per request and not persisted; session cache and local request throttling
- [x] OpenCellID attribution and CC BY-SA 4.0 source disclosure
- [ ] Encrypted persistent cache and additional provider adapters
- [x] Explain missing fields, Android/device restrictions, cached-data age caveat and non-forensic nature of findings
- [ ] Add calibrated confidence rationale across multiple observations
- [ ] No silent scanning, interception, or collection of other subscribers' identifiers

## 0.26 — mobile-network ciphering
- [ ] Show the negotiated GSM air-interface cipher only when explicitly exposed by a trusted modem/diagnostic source; never infer it from signal strength or RAT alone
- [ ] Explain A5/0 (no GSM air-interface ciphering), A5/1 and A5/2 (legacy algorithms), A5/3 (KASUMI) and A5/4 (128-bit key variant) with clear security status and historical context
- [ ] Distinguish GSM A5 ciphering from UMTS/LTE/5G security algorithms and from end-to-end app encryption
- [ ] Add a capability/source field and timestamp to every cipher observation; show “unknown/not exposed” when Android does not provide the negotiated algorithm
- [ ] No passive interception, IMSI capture, downgrade attempts or claims of definitive IMSI-catcher detection

## 0.3 — network diagnostics
- [ ] Opt-in local VPN-based metadata inspection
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
- [x] Specify Android App Lock and Duress PIN user flow
- [x] Initial optional PIN setup and unlock UI
- [x] PIN verifier using PBKDF2-HMAC-SHA-256 plus an Android Keystore HMAC key
- [x] Basic escalating delay after repeated incorrect PIN attempts
- [x] Background lifecycle handling using Android process lifecycle ON_STOP
- [x] Optional auto-lock toggle and configurable grace period (immediate, 1/5/15/30/60 minutes)
- [x] Independent setting to stop microphone capture when app enters background
- [x] Manual lock action
- [x] Add configurable lifecycle timeout
- [ ] Add explicit disable/change PIN flow
- [x] Add standalone AES-256-GCM vault storage primitive backed by a dedicated Android Keystore key (not yet wired to event history or UI)
- [x] Integrate EventLogger with authenticated AES-256-GCM vault; migrate legacy plaintext log only after read-back verification
- [ ] Implement optional Duress PIN and cryptographic erasure
- [x] Add Android instrumentation tests for vault round-trip, tamper detection, key revocation and event-journal migration (emulator CI currently blocked by hosted emulator startup; runtime tests still need a working device/emulator run)
- [ ] Verify data backup/restore exclusions

## Security notes
- The current PIN gate protects entry to the app. Event history is encrypted with a dedicated Android Keystore AES-GCM key, but the PIN is not yet cryptographically bound to vault access and does not itself unlock/decrypt the vault.
- The PIN verifier is locally stored as a salted PBKDF2 result additionally keyed with a non-exportable Android Keystore HMAC key. This reduces offline guessing exposure but is not a substitute for a full vault encryption design.
- Do not enable Duress Mode until the encrypted vault and key-revocation flow are implemented and device-tested. Event-journal encryption is implemented, but Duress Mode itself is not implemented.
- The CI workflow has passed at least one completed run. Debug APKs are uploaded as short-lived CI artifacts; this is not a signed production release.

## Cross-platform compatibility
- Keep vault and event schemas versioned and platform-neutral.
- Implement platform-specific secure-key-store adapters; never assume identical capabilities.
- Run shared cryptographic test vectors on each supported platform.
- Publish build variants from a shared codebase rather than maintaining duplicate apps.

## Acoustic measurement notes
- Microphone frequency response and sample rate vary by handset.
- Ultrasonic detection is only possible if the actual input hardware and audio path preserve the relevant frequencies.
- Sound energy detected by the microphone is not evidence of covert surveillance.
- A loudspeaker-as-microphone hardware modification cannot be reliably identified by a normal Android app.
