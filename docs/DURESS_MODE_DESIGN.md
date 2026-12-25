# Sentinel Duress Mode — security design

Status: implemented in Android (`DuressAndGuestPinStore`, `DuressDestructionCoordinator`, `VaultDestructionMarker`, `LockScreens`). Opt-in only after explicit consequence acknowledgement.

## Goal

Offer an optional app-level lock with two independent credentials:

- **Primary PIN/password** unlocks Sentinel normally.
- **Duress PIN/password** starts the user-configured emergency response and never opens the protected vault.

The feature is opt-in. The user must explicitly enable it, set both credentials, confirm the recovery consequences, and test the configuration before activation.

## Cross-platform compatibility requirements

Sentinel is intended to support a broad platform and device matrix, not become an Android-only product. The Android implementation is the first platform adapter, not the definition of the whole security design.

- Keep vault, credential-routing, event and policy logic behind platform-neutral interfaces.
- Keep cryptographic formats and versioned data schemas documented and interoperable across supported clients.
- Use each platform's native secure key store: Android Keystore, Apple Keychain/Secure Enclave where available, and the appropriate OS credential/key store on desktop.
- Never assume identical hardware-backed key support, biometric behavior, background execution, or secure deletion semantics across platforms. Detect capabilities and report limitations.
- Keep platform-specific code in adapters; do not leak Android-only APIs such as Android Keystore into the shared core.
- Maintain a build matrix for supported operating systems, CPU architectures, minimum OS versions, and distribution formats. Build variants are not separate security implementations.
- Test vault migration and recovery compatibility between supported Sentinel versions and platforms. Do not silently downgrade encryption or export plaintext keys to achieve compatibility.
- If a platform cannot safely provide a required guarantee, disable that specific feature there and explain why rather than simulate support.

## Scope and honest limits

Duress Mode can revoke access to Sentinel's own protected data. A normal Android application cannot erase Android itself, other applications' data, or the whole device. Desktop and mobile platform permissions also differ; Sentinel must not claim a universal device wipe.

The emergency action should use cryptographic erasure: destroy the app-held vault key (and any wrapped copies under Sentinel's control), then remove the app's encrypted records and metadata best-effort. Flash storage wear-levelling means overwriting individual physical flash cells cannot be guaranteed. The cryptographic key must therefore protect all sensitive vault content from the moment it is created.

It does not remotely wipe a device, contact a server, disable an operating system, or attempt to bypass OS security controls.

## Proposed user experience

1. Optional app lock: off by default; user may enable it in Settings.
2. User chooses a primary credential and a distinct duress credential. Reject identical credentials.
3. Explain clearly that the duress credential permanently destroys Sentinel's protected vault and cannot be undone.
4. Require the user to re-enter both credentials to verify setup.
5. On the lock screen, either credential is accepted. Primary opens the app; duress starts the configured response and does not reveal which path was taken.
6. Provide a separate, clearly labelled ordinary “Erase Sentinel data” action in Settings, protected by primary authentication.

## Cryptographic design

- Define a platform-neutral vault/key-provider interface; implement its first adapter using Android Keystore.
- Generate a random data-encryption key (DEK) using the platform's cryptographically secure random source.
- Encrypt vault records with an authenticated encryption scheme such as AES-256-GCM, using a unique nonce per encryption. Document the format and parameters so other clients can interoperate.
- Wrap the DEK with a key held in the platform secure key store; do not store the DEK in plaintext.
- Derive credential verifiers using a deliberately costly password KDF with a unique random salt per credential. Prefer a vetted Argon2id implementation; if dependency and platform review do not permit it, choose a vetted, platform-compatible alternative with calibrated work factor. Never store PINs/passwords.
- Compare verifiers in constant time. Do not log credentials, verifiers, salts, or key material.
- Keep primary and duress verifiers indistinguishable in storage layout and metadata as far as practical.
- Keep the vault key separate from non-sensitive app preferences so deleting the vault does not corrupt the OS or unrelated app state.

## Emergency response

The [M27 contract](VAULT_EVENT_CONTRACT.en.md) requires M26 and security review first. The app currently exposes only non-destructive Emergency Lock. The steps below describe a future response. Setup, confirmation and rehearsal must never enter it.

1. Stop diagnostics and lock the interface. Persist the destruction marker and read it back before irreversible work. Close all sessions even if the write fails.
2. On startup check the marker before opening a session or creating keys. A partial, unreadable or unknown marker blocks access and deletion. Report an unresolved state without exposing the trigger. Never infer completion from a missing file.
3. With a complete marker, retry revocation of all applicable keys, including both sides of interrupted migration. Check alias absence and key lookup. Confirm that ordinary unlock cannot read the old journal. Do not create replacement keys during verification.
4. Only after confirmed revocation, remove remaining ciphertext, migration files, temporary copies and app-owned caches where possible. Keep the marker across failures and retries. Local recovery must work offline.
5. Allow a new vault only through a separate, explicitly confirmed reset after cleanup is verified. Generate independent keys. A restart, ordinary PIN or repeated trigger must never reset the marker or reopen old records.

On launch and resume, the app blocks access if the marker or its `.new` or `.bak` file exists. An unfinished or ambiguous write cannot authorize cleanup. Startup never triggers deletion or reset.

**Open release checks.** The isolated stores enforce local cleanup checks. A coordinated startup recovery path, reviewed reset flow, interruption tests across both formats and physical device validation are still pending. Contact notification requires separate consent and review.

## Failure handling

- If secure key deletion fails, report that erasure could not be confirmed and do not claim success.
- If cleanup is interrupted, retry key revocation and cleanup on next launch, without restoring the old key.
- Never silently fall back to plaintext storage.
- Never store backups of the vault key in preferences, logs, cloud sync, or exported diagnostic files.

## Safety and testing

- Unit-test primary and duress credential routing, identical-credential rejection, lockout/rate limiting, and disabled-mode behavior.
- Instrumentation-test secure key revocation and verify old ciphertext cannot be decrypted afterward.
- Test process death and reboot during emergency cleanup.
- Verify logs and crash reports contain no credential or key material.
- Make the destructive behavior explicit during setup; no hidden trigger or deceptive UI.
- Document that cryptographic erasure applies only to Sentinel-controlled data and cannot guarantee forensic removal of every physical flash remnant.
- Run the same shared-core test vectors on every supported platform and maintain platform-specific security tests.

## Implementation milestones

1. Define platform-neutral vault, credential and key-provider interfaces plus versioned encrypted data format.
2. Implement the Android secure-storage adapter and encrypted local vault.
3. Add optional lock screen and primary credential.
4. Add duress credential routing with explicit setup confirmation.
5. Add cryptographic erasure and restart-safe cleanup.
6. Add platform adapters incrementally; verify compatibility with the shared test vectors.
7. Complete security review and device testing before enabling the feature in a release build.
