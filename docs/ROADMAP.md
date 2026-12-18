# Roadmap

**Как читать статусы:** продуктовый backlog и исторические отметки функций. Зависимости реализации — [M01–M40](ACOUSTIC_ROADMAP.md); актуальные доказательства релиза — [приёмка](RELEASE_ACCEPTANCE.md#актуальная-контрольная-точка-2026-12-18). Отметки не означают production-сертификацию.

## Compatibility baseline
- [x] Minimum API 23 (Android 6.0); installed-APK smoke tests on API 23/29 passed at d2ab427
- [ ] Validate permission dialogs, audio capture and Keystore behavior on physical Android 6.0 / API 23 devices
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
- [x] Device Capability Profile: local one-screen report of Android/API level, audio sample-rate candidates from minimum-buffer queries, telephony/microphone features, granted permissions and Android Keystore availability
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
- [ ] Implement a distinct Duress PIN with an irreversible, explicitly documented emergency flow; never activate destructive behavior during setup or verification
- [x] Add a PIN-wrapped random 256-bit DEK primitive using PBKDF2-HMAC-SHA-256 and a separate Android Keystore HMAC pepper (not yet connected to EventLogger)
- [x] Add an isolated AES-256-GCM PIN-session store using the unwrapped DEK, AtomicFile, bounded payloads and the persistent destruction marker (not yet connected to EventLogger)
- [ ] Bind the primary PIN to the active EventLogger vault through a crash-safe migration; never derive the vault AES key directly from a short PIN
- [ ] Implement a persistent migration manifest/state machine and recovery for interruption before/after temporary ciphertext write, wrapped-key write, manifest switch and old-key deletion; never silently discard the only decryptable copy
- [ ] Test wrong PIN, corrupted wrapper, missing Keystore pepper, tampered ciphertext, process restart and device reboot across the integrated migration; all failures must remain fail-closed
- [ ] Keep the unwrapped DEK only in a short-lived in-memory session; clear session references on Emergency Lock, auto-lock, process background timeout and app exit

- [ ] Add Duress handling that revokes/destroys the wrapped vault key first, verifies the vault is no longer decryptable, then performs best-effort ciphertext/file cleanup
- [ ] Add optional emergency-contact notification with explicit opt-in, preconfigured recipients/message, delivery-state reporting and a clear offline/failure path; do not promise silent or guaranteed delivery
- [ ] Add a guest PIN as a restricted view over explicitly allowlisted data, not a duplicate full vault or a second copy of all app data
- [ ] Add a non-destructive Emergency Lock distinct from Duress; it clears sensitive UI/session state without deleting keys or history
- [ ] Define recovery, re-enrollment and accidental-trigger safeguards; after confirmed Duress activation, ordinary unlock must not restore destroyed data
- [ ] Test process death, interrupted erasure, Keystore key invalidation, storage-full conditions, notification failure and repeated activation
- [x] Add Android instrumentation tests for legacy vault round-trip, tamper detection, key revocation, event-journal migration and isolated PIN-session store round-trip / closed-session / tamper / destruction-marker behavior (27 tests passed on Android API 29 emulator in CI)
- [ ] Verify data backup/restore exclusions

## 0.45 — emergency security and storage discipline
- [ ] Treat storage as a device-wide constrained resource: every cache, journal, snapshot, map/offline asset and imported-media workflow must have a documented bound and cleanup policy
- [ ] Keep rolling acoustic history in memory with a fixed frame limit; persist only user-requested compact snapshots
- [ ] Enforce bounded event-journal size/retention and expose a user-controlled cleanup action
- [ ] Do not duplicate imported media or create full duplicate vaults for guest/decoy access; use Storage Access Framework references where possible
- [ ] Apply explicit quotas and eviction rules to caches and optional offline assets; never silently consume unbounded storage
- [ ] Do not claim secure physical overwrite on NAND flash; use cryptographic erasure of per-vault keys as the primary emergency data-destruction mechanism
- [ ] Keep exported files, Android backups, screenshots, notification previews and copies outside Sentinel's vault in the threat model
- [ ] Document that Android apps cannot wipe the entire device or other apps' data without separate system-level authority; Sentinel must never imply otherwise

## Security notes
- The current PIN gate protects entry to the app. Event history is encrypted with a dedicated Android Keystore AES-GCM key, but the PIN is not yet cryptographically bound to vault access and does not itself unlock/decrypt the vault.
- The PIN verifier is locally stored as a salted PBKDF2 result additionally keyed with a non-exportable Android Keystore HMAC key. This reduces offline guessing exposure but is not a substitute for a full vault encryption design.
- Do not enable Duress Mode until PIN-bound key wrapping, crash-safe migration, key-revocation flow and emergency behavior are implemented and device-tested. Event-journal encryption is implemented, but Duress Mode itself is not implemented.
- Duress Mode must not promise full-device wipe or reliable NAND overwrite. The supported target is cryptographic erasure of Sentinel-controlled data, followed by best-effort file cleanup.
- Guest access, if implemented, is a restricted projection of explicitly permitted data; it must not require a second full data store. Storage limits apply across all features, not only the vault.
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

## [ADDED] Уточнённая последовательность и критерии приёмки
См. [M01–M40, Android 12–16 и акустическая архитектура](ACOUSTIC_ROADMAP.md). Исходные задачи и отметки сохраняются; это уточнение последовательности, не реализация. CI dev на e5bbb19 прошёл; проверка API 36 остаётся открытой. Текущие аудит/закрытое тестирование и безопасность PIN-vault продолжаются независимо от новых аудиофункций.

## Контракты реализации и релизные gates

См. [полный индекс](ACOUSTIC_ROADMAP.md) и [приёмку/передачу задач](RELEASE_ACCEPTANCE.md). Исходный scope сохранён; проектная полоса 18–22 кГц не заменяет исходный настраиваемый вариант 17.8–20 кГц. Существующий отдельный migration coordinator v3 и тесты не означают интеграцию EventLogger.
