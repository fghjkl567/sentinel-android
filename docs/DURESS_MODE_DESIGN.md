# Sentinel Duress Mode — security design

Status: design proposal for the Android MVP; not implemented yet.

## Goal

Offer an optional app-level lock with two independent credentials:

- **Primary PIN/password** unlocks Sentinel normally.
- **Duress PIN/password** starts the user-configured emergency response and never opens the protected vault.

The feature is opt-in. The user must explicitly enable it, set both credentials, confirm the recovery consequences, and test the configuration before activation.

## Scope and honest limits

Duress Mode can revoke access to Sentinel's own protected data. A normal Android application cannot erase Android itself, other applications' data, or the whole device. It must not claim to do so.

The emergency action should use cryptographic erasure: destroy the app-held vault key (and any wrapped copies under Sentinel's control), then remove the app's encrypted records and metadata best-effort. Flash storage wear-levelling means overwriting individual physical flash cells cannot be guaranteed. The cryptographic key must therefore protect all sensitive vault content from the moment it is created.

It does not remotely wipe a device, contact a server, disable Android, or attempt to bypass OS security controls.

## Proposed user experience

1. Optional app lock: off by default; user may enable it in Settings.
2. User chooses a primary credential and a distinct duress credential. Reject identical credentials.
3. Explain clearly that the duress credential permanently destroys Sentinel's protected vault and cannot be undone.
4. Require the user to re-enter both credentials to verify setup.
5. On the lock screen, either credential is accepted. Primary opens the app; duress starts the configured response and does not reveal which path was taken.
6. Provide a separate, clearly labelled ordinary “Erase Sentinel data” action in Settings, protected by primary authentication.

## Cryptographic design

- Generate a random data-encryption key (DEK) using Android's cryptographically secure random source.
- Encrypt vault records with an authenticated encryption scheme such as AES-256-GCM, using a unique nonce per encryption.
- Wrap the DEK with a key held in Android Keystore; do not store the DEK in plaintext.
- Derive credential verifiers using a deliberately costly password KDF with a unique random salt per credential. Prefer a vetted Argon2id implementation; if dependency and platform review do not permit it, use Android-supported PBKDF2-HMAC-SHA-256 with calibrated work factor. Never store PINs/passwords.
- Compare verifiers in constant time. Do not log credentials, verifiers, salts, or key material.
- Keep primary and duress verifiers indistinguishable in storage layout and metadata as far as practical.
- Keep the vault key separate from non-sensitive app preferences so deleting the vault does not corrupt Android or unrelated app state.

## Emergency response

1. Immediately transition the app into a locked emergency state and stop active diagnostics.
2. Delete the Keystore wrapping key / vault key material so encrypted vault contents become computationally inaccessible.
3. Delete encrypted vault files, database rows, temporary exports, and app-managed caches best-effort.
4. Clear in-memory buffers where practical and terminate the current app process after cleanup.
5. On next launch, show the normal first-run setup; do not retain a “duress activated” flag that unnecessarily exposes the trigger.

No external network request is made. The action is local and does not depend on connectivity.

## Failure handling

- If Keystore key deletion fails, report that erasure could not be confirmed and do not claim success.
- If cleanup is interrupted, retry key revocation and cleanup on next launch, without restoring the old key.
- Never silently fall back to plaintext storage.
- Never store backups of the vault key in preferences, logs, cloud sync, or exported diagnostic files.

## Safety and testing

- Unit-test primary and duress credential routing, identical-credential rejection, lockout/rate limiting, and disabled-mode behavior.
- Instrumentation-test Keystore key revocation and verify old ciphertext cannot be decrypted afterward.
- Test process death and reboot during emergency cleanup.
- Verify logs and crash reports contain no credential or key material.
- Make the destructive behavior explicit during setup; no hidden trigger or deceptive UI.
- Document that cryptographic erasure applies only to Sentinel-controlled data and cannot guarantee forensic removal of every physical flash remnant.

## Implementation milestones

1. Encrypted local vault abstraction and key lifecycle.
2. Optional lock screen and primary credential.
3. Duress credential routing with explicit setup confirmation.
4. Cryptographic erasure and restart-safe cleanup.
5. Security review and device testing before enabling the feature in a release build.
