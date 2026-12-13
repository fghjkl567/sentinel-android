# Roadmap

## 0.1 — foundation
- [x] Compose application shell
- [x] Local-first privacy policy documented
- [ ] Structured local event logger and export
- [ ] Explicit microphone permission flow
- [ ] User-started AudioRecord session with visible recording state
- [ ] Audio level and FFT spectrum display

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
- [ ] Implement optional app lock and lifecycle timeout
- [ ] Implement Keystore-backed vault key lifecycle
- [ ] Store event history inside authenticated encrypted vault
- [ ] Implement primary PIN verification with rate limiting
- [ ] Implement optional Duress PIN and cryptographic erasure
- [ ] Add device tests for interruption, reboot, and key revocation
- [ ] Verify data backup/restore exclusions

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
