# Roadmap

## 0.1 — foundation
- [x] Compose application shell
- [x] Local-first privacy policy documented
- [ ] Structured local event logger and export
- [x] Explicit microphone permission flow
- [x] User-started foreground AudioRecord session with visible recording state
- [x] Live RMS signal level in dBFS; samples are discarded in memory
- [ ] FFT spectrum display and calibrated frequency-response diagnostics
- [ ] User-started AudioRecord session with visible recording state
- [ ] Audio level and FFT spectrum display
- [x] GitHub Actions debug build and Android lint workflow

## 0.2 — device privacy
- [ ] Installed-app permission inventory
- [ ] App-op / privacy dashboard guidance, using public Android APIs
- [ ] Cellular information where permission and device support allow it

## 0.3 — network diagnostics
- [ ] Opt-in local VPN-based metadata inspection
- [ ] DNS and connection event logging
- [ ] Clear limits and no unsupported attribution claims

## 0.4 — protected local vault
- [x] Specify Android App Lock and Duress PIN user flow
- [x] Initial optional PIN setup and unlock UI
- [x] PIN verifier using PBKDF2-HMAC-SHA-256 plus an Android Keystore HMAC key
- [x] Basic escalating delay after repeated incorrect PIN attempts
- [ ] Lock on app background / configurable lifecycle timeout
- [ ] Add explicit disable/change PIN flow
- [ ] Implement Keystore-backed encrypted vault key lifecycle
- [ ] Store event history inside authenticated encrypted vault
- [ ] Implement optional Duress PIN and cryptographic erasure
- [ ] Add device tests for interruption, reboot, and key revocation
- [ ] Verify data backup/restore exclusions

## Security notes
- The current PIN gate protects entry to the app; it does not yet encrypt the event log or constitute the protected vault.
- The PIN verifier is locally stored as a salted PBKDF2 result additionally keyed with a non-exportable Android Keystore HMAC key. This reduces offline guessing exposure but is not a substitute for a full vault encryption design.
- Do not enable Duress Mode until the encrypted vault and key-revocation flow are implemented and device-tested.
- No APK build has yet been verified in this development session; GitHub Actions is configured to perform the first CI build.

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
