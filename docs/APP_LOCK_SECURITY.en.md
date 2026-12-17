# App lock and in-memory secret handling

## Auto-lock behavior

- PIN setup and auto-lock preference are separate.
- Auto-lock can be enabled or disabled without deleting the configured PIN.
- Supported background grace periods: immediate, 1, 5, 15, 30 and 60 minutes.
- The app records when it enters the background and checks elapsed time when it returns. A cold process start also checks the persisted timestamp.
- Manual lock always requests the configured PIN, even when automatic locking is disabled.
- Microphone cancellation on background is independently configurable. If disabled, Sentinel does not cancel its capture coroutine, but Android may restrict microphone access while backgrounded. Reliable continuous capture requires a foreground service and persistent notification.

## Secret lifetime and memory limits

- PIN values are not persisted or logged.
- The UI clears PIN and confirmation fields on submission and when the app enters the background.
- The verifier accepts a `CharArray`; the input array is zeroed in a `finally` block.
- The PBKDF2 `PBEKeySpec` password is cleared. Derived key bytes, temporary salts, verifier bytes and comparison buffers are zeroed after use.
- The HMAC verifier key is non-exportable and held by Android Keystore.
- `FLAG_SECURE` prevents Sentinel windows from appearing in screenshots and recent-app previews on supported Android implementations.

## Explicit limitations

Compose text inputs expose immutable `String` values. They cannot be reliably overwritten in place; clearing Compose state drops references but does not prove every copy has been erased. Managed runtimes, garbage collection, CPU caches, registers, kernel buffers and device-specific memory management are outside an ordinary app's ability to flush or certify. Sentinel minimizes secret lifetime and mutable-buffer copies, but does not claim guaranteed physical erasure from RAM or CPU caches.

`FLAG_SECURE` reduces screenshot/recents exposure; it is not protection against a rooted device, compromised OS, runtime instrumentation, memory extraction or a malicious keyboard. The PIN gate protects the Sentinel UI and is not a substitute for Android's device lock.

## Encrypted event journal

`EncryptedVaultStore` stores a versioned binary payload under `noBackupFilesDir`, encrypts it with AES-256-GCM and keeps the non-exportable AES key under a dedicated Android Keystore alias separate from the PIN HMAC key. The envelope includes a format marker, version, 12-byte nonce and ciphertext length; marker and version are authenticated as additional data. Writes use `AtomicFile`.

`EventLogger` uses this vault for the local event journal. Legacy plaintext data is migrated only after the encrypted copy is written and read back successfully. The journal is bounded to the latest 1,000 events and excludes raw audio, PINs, API keys, cell identifiers and precise location.

The PIN gate is **not yet cryptographically bound to vault access**. Unlocking the UI does not derive or unlock the vault key. The UI now loads journal entries only after unlock and clears them from UI state when locked; this reduces incidental exposure but is not a cryptographic boundary. The vault remains accessible to the running Sentinel process, and its key does not require the PIN.

Two isolated components are implemented but not used by `EventLogger`: `VaultKeyManager` wraps a random 256-bit DEK using PBKDF2-HMAC-SHA-256 and a separate Android Keystore HMAC pepper (missing pepper fails closed). `PinEncryptedVaultStore` uses AES-256-GCM, the unlocked session key, `AtomicFile`, bounded payloads and the persistent destruction marker.

### Migration to PIN-bound storage

`VaultMigrationCoordinator` is implemented separately from `EventLogger`. It commits an intent marker, reads the old payload, writes and compares the new copy, atomically commits the `PIN_ACTIVE` manifest, verifies the new payload again, and only then removes the old key and ciphertext. A missing manifest with an existing marker means `MIGRATION_PENDING`; migration must be explicitly resumed. After `PIN_ACTIVE`, read or authentication errors must not silently select the old format.

The v3 manifest uses HMAC-SHA-256 with a dedicated key derived from the DEK using a purpose-specific label; authenticated v2 manifests remain readable. The intent marker is checked against fixed bytes but has no MAC of its own. Deletion of both files or rollback of a full state snapshot is not covered by hardware-backed anti-rollback. Isolated migration tests do not establish the security of app integration.

Before switching `EventLogger`, coordinate journal writes and migration, handle an empty journal and key loss, and verify session closure on lock and in-place upgrades on devices.

`destroy()` first deletes the vault key from Android Keystore and then deletes the app-owned ciphertext file. This is key revocation plus best-effort file deletion, not a promise of physical flash overwrite. Duress Mode is not implemented.
