# Sentinel Android — App Lock and Duress PIN

Status: implemented in Android (`AppLockStore`, `DuressAndGuestPinStore`, `DuressDestructionCoordinator`, `LockScreens`). Optional PIN lock, optional Duress PIN (with fail-closed cryptographic erasure and offline startup recovery), and optional Guest PIN are available in Settings → Privacy.

## User flow

### First launch
- Show the Sentinel dashboard and a clear optional App Lock setup entry.
- App Lock is disabled by default. Do not silently enable it.
- Explain that Android device screen lock remains separate; Sentinel's PIN protects only Sentinel.

### Enable App Lock
1. User enables “Require PIN when opening Sentinel”.
2. User creates a primary PIN (minimum 6 digits; allow a longer passphrase in a later iteration).
3. User confirms the primary PIN.
4. Offer “Set emergency PIN (Duress Mode)” as a separate optional step.
5. Explain in plain language that entering the emergency PIN destroys Sentinel's encrypted vault and cannot be undone. It does not factory-reset Android or erase other apps.
6. User creates and confirms a distinct emergency PIN. Reject a PIN equal to the primary PIN.
7. Show a final review and require explicit confirmation before enabling Duress Mode.

### Subsequent launches
- Display a neutral numeric keypad and a generic “Unlock Sentinel” prompt.
- Primary PIN: unlock normally.
- Duress PIN: stop active Sentinel diagnostics, revoke the Sentinel vault key, remove Sentinel-controlled encrypted records best-effort, then return to a first-run state.
- Do not display a toast, notification, or distinctive animation that reveals which credential was entered.
- A wrong PIN gives a generic error. Apply escalating delay and a bounded verification rate; do not lock the user out permanently.

## Android-specific security requirements

- Store no PIN or password in plaintext, logs, analytics, crash reports, or exported diagnostics.
- Use Android Keystore for non-exportable key material. Keep the vault key separate from UI preferences and event-log configuration.
- Use a vetted password KDF and per-credential random salt; calibrate work factor on supported minimum devices. A short numeric PIN has limited entropy, so rate limiting is mandatory.
- Use authenticated encryption for vault content; never create the vault in plaintext and encrypt it later.
- Android backup is disabled for sensitive app state; verify backup/data-extraction rules for supported Android versions.
- Hide sensitive screen content from recent-app previews where feasible; do not claim this prevents all screen capture.
- Respect Android lifecycle: lock on process recreation and according to the user's configurable background timeout.
- Biometric unlock may be added later as a convenience path, but must not replace the primary and duress credential distinction. Do not let biometrics accidentally bypass duress routing.
- If Keystore deletion or cleanup fails, show an accurate failure state on the next normal launch; never claim data was erased when key revocation was not confirmed.

## Settings

- App Lock: On/Off.
- Lock timing: immediately / after 1 minute / after 5 minutes / after 15 minutes.
- Change primary PIN (requires current primary PIN).
- Change Duress PIN (requires current primary PIN).
- Duress Mode: On/Off (turning it off requires primary authentication and clear confirmation).
- Erase Sentinel vault now (separate, clearly labelled action requiring primary authentication).

## Scope boundary

Duress Mode applies only to data Sentinel controls. A standard Android app cannot factory-reset the phone or erase other apps' data. Physical flash remnants and copies outside Sentinel's control cannot be guaranteed erased. The UI and documentation must say this plainly.
