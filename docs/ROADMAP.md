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

## Acoustic measurement notes
- Microphone frequency response and sample rate vary by handset.
- Ultrasonic detection is only possible if the actual input hardware and audio path preserve the relevant frequencies.
- Sound energy detected by the microphone is not evidence of covert surveillance.
- A loudspeaker-as-microphone hardware modification cannot be reliably identified by a normal Android app.
