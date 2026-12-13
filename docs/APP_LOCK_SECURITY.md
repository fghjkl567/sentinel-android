# App lock and in-memory secret handling

## Auto-lock behavior

- PIN setup and the PIN verifier are separate from the auto-lock preference.
- Auto-lock can be enabled or disabled without deleting the configured PIN.
- Supported background grace periods: immediate, 1, 5, 15, 30, and 60 minutes.
- The app records the time it entered the background and checks the elapsed time when it returns. A cold process start also checks the persisted timestamp.
- Manual lock always requests the configured PIN, even when automatic locking is disabled.
- Microphone capture cancellation on background is independently configurable. If disabled, Sentinel does not cancel its capture coroutine, but Android may restrict microphone access while the app is backgrounded. Reliable continuous capture requires a foreground service and a persistent notification.

## Secret lifetime and memory limits

- PIN values are not persisted or logged.
- The UI clears PIN and confirmation fields on submission and when the app enters the background.
- The verifier accepts a `CharArray`; the input array is zeroed in a `finally` block.
- The PBKDF2 `PBEKeySpec` password is cleared. Derived key bytes, temporary salts, verifier bytes, and comparison buffers are zeroed after use.
- The HMAC verifier key is non-exportable and held by Android Keystore.
- `FLAG_SECURE` prevents Sentinel windows from appearing in screenshots and the recent-apps preview on supported Android implementations.

## Explicit limitations

Compose text inputs expose immutable `String` values. Those strings cannot be reliably overwritten in place; clearing Compose state drops references but does not prove that every copy has been erased. Managed runtimes, garbage collection, CPU caches, registers, kernel buffers, and device-specific memory management are outside an ordinary app's ability to flush or certify. Therefore Sentinel minimizes secret lifetime and mutable-buffer copies, but does not claim guaranteed physical erasure from RAM or CPU caches.

`FLAG_SECURE` reduces screenshot/recents exposure; it is not protection against a rooted device, a compromised OS, runtime instrumentation, memory extraction, or a malicious keyboard. The PIN gate protects the Sentinel UI and is not a substitute for Android's device lock or an encrypted vault.
