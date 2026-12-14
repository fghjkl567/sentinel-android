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


## Зашифрованный журнал событий

`EncryptedVaultStore` stores one versioned binary payload under `noBackupFilesDir`, encrypts it with AES-256-GCM, and keeps the non-exportable AES key under a dedicated Android Keystore alias separate from the PIN HMAC key. The envelope includes a format marker, version, 12-byte nonce and ciphertext length; the marker/version are authenticated as additional data. Writes use `AtomicFile` to avoid exposing partially written ciphertext.

`destroy()` first deletes the vault key from Android Keystore and then deletes the app-owned ciphertext file. This is cryptographic key revocation plus best-effort file deletion, not a promise of physical flash overwrite. `EventLogger` уже использует это хранилище для локального журнала. Старые записи мигрируются только после успешной записи и обратного чтения зашифрованной копии. Журнал ограничен последними 1 000 событиями и не должен содержать сырое аудио, PIN, API-ключи, идентификаторы сот или точное местоположение.

Текущий PIN gate **пока криптографически не связан с доступом к vault**. Разблокировка интерфейса не выводит и не разблокирует ключ хранилища. Журнал зашифрован при хранении, но это не защищает его от работающего, разблокированного или скомпрометированного процесса Sentinel.

`destroy()` сначала удаляет ключ vault из Android Keystore, а затем файл ciphertext приложения. Это криптографический отзыв ключа и наилучшее усилие по удалению файла, а не обещание физической перезаписи flash. Duress Mode пока не реализован.
