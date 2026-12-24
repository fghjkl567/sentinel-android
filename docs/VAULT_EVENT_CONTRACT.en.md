# Event journal and protected vault contract — M23–M28

[Russian](VAULT_EVENT_CONTRACT.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md)

[ADDED] Proposed implementation/acceptance contract; not implementation or a claim that tests passed. Recheck actual SHA before code changes.

## Reviewed baseline and limits

e5bbb19: EventLogger uses EncryptedVaultStore (AES-256-GCM, Android Keystore, AtomicFile, noBackupFilesDir), SEVT v1, 1000 events, 2 MiB serialized payload, 48/500 character category/message limits. PIN gate is not yet a cryptographic journal boundary. VaultKeyManager (random DEK, PBKDF2-HMAC-SHA256 310000 iterations, salt, Keystore HMAC pepper), PinEncryptedVaultStore (8 MiB plaintext maximum) and VaultMigrationCoordinator exist with instrumentation tests but are not wired into EventLogger. Manifest v3 domain-separated MAC, authenticated v2 reading; persistent intent and destruction marker. No hardware anti-rollback or production security claim. Preserve current KDF/formats pending dedicated migration and review.

## M23 [MODIFIED] EventLogger

Typed EventSink, single writer, bounded queue, versioned schema. Allow type, UTC, monotonic duration, local generation, quality/source/UNKNOWN and bounded numeric metadata. No PCM, PIN, API keys, coordinates, cell IDs, SSID/BSSID, URIs, DNS payload or raw exception messages. Distinguish start requested from confirmed active and stop requested from released. Dedup/rate limit; write only in authorized session, on Lock cancel/await writer, close DEK and clear UI. Conservative locked-vault default is drop without plaintext fallback or hidden sensitive queue. Do not claim persistence on storage failure. M23 contract before M15/M09; integration after M26; explicitly read old SEVT v1, fail closed for unsupported version.

## M24 [MODIFIED] History and export

Pagination, bounded retention, filters, explicit deletion and SAF CREATE_DOCUMENT export after primary authentication. Versioned JSON/CSV and preview; neutralize CSV formula injection, omit secrets and precise location by default. Optional compact spectral snapshot only on explicit request, no PCM, separate quota and sensitivity warning. Plaintext export only after explicit warning: copies outside Sentinel are not destroyed by Duress. No temporary plaintext app-cache file. Export failure/cancellation: report and attempt partial cleanup; do not promise provider deletion.

## M25 [MODIFIED] PIN lifecycle

Preserve independent auto-lock and stopMicOnBackground; manual Lock always requires PIN. Isolate primary/guest/duress routes; current PIN 6–12 digits, rate-limit all attempts, KDF off Main, generic rejection. PIN change requires reauthentication and crash-safe rewrap of the same random DEK; new PIN becomes active only after coordinated wrapper/verifier commit, test old/new after each interruption. Do not disable PIN-bound vault via a toggle: initially deny disable after migration until separate secure rekey/explicit reset. Emergency Lock is non-destructive: stop sessions, close DEK, clear UI/fields. Monotonic live deadline (M05), cold start fail closed on ambiguous clock state. Mutable-buffer cleanup best effort; String/GC/OS/RAM not fully controllable.

## M26 [MODIFIED] PIN-bound vault integration

Reuse existing coordinator, not a second one. Shared transaction/serialization boundary for EventLogger and coordinator: separate locks alone cannot prevent concurrent append during migration. Freeze writer/readers, define empty/new-install path (current coordinator refuses absent legacy payload), finish plaintext migration and verify schema before transition. After durable intent, MIGRATION_PENDING forbids ordinary legacy read/write; explicit safe resume with primary PIN only. Verify new copy, authenticated PIN_ACTIVE manifest, verify payload again; only then revoke legacy key and clean up. After PIN_ACTIVE never recreate legacy key or read legacy as fallback. Never remove the only decryptable copy on error. Test v2/v3, partial deletion, missing pepper, corrupted wrapper/manifest/ciphertext, wrong PIN, storage full and process death at every checkpoint. AtomicFile per file is not atomicity of whole transaction. No claim against compromised-OS rollback/deletion of both marker and manifest. Synchronize session close with writer/key copies; no valid session means denial. Separate reviewed implementation PR and real upgrade fixtures; no EventLogger switch in docs PR.

## M27 [MODIFIED] Guest, Duress and emergency contacts

After M26 and security review; off by default. Guest is an allowlist of safe screens/data, never receives DEK, full journal, settings, export or credential change; no duplicate vault. Duress setup requires primary auth, distinct PIN, explicit irreversibility warning, confirmation and non-destructive verification. Emergency Lock is separate. Confirmed Duress: stop diagnostics, commit durable destruction latch, close sessions, revoke controlled wrappers/pepper and legacy aliases, verify ordinary unlock/read unavailable, then best-effort cleanup. Partial destruction is not success; crash recovery repeats revocation, never restores key. No NAND, other-app data, external-export or whole-device wipe claims. Emergency contacts: separate opt-in, preselected recipients/message, explicit transfer consent, delivery/failure/offline state; no silent SMS or hidden networking, do not delay key revocation. No automatic location/PIN/journal transmission; independent risk review before enabling.

## M28 [MODIFIED] Storage and backup

Preserve existing bounds until tested separately: journal 1000/2 MiB, PIN payload 8 MiB, waterfall 48 frames. Proposed additional ceilings (unmeasured): snapshot 256 KiB/32 entries, cell cache 256 entries/1 MiB, media refs 64, offline maps off; maps get separate user quota after review. Bounded queue and byte accounting including temporary AtomicFile/migration copies. On ENOSPC stop writes and preserve last valid copy; evict only safe disposable data, never delete vault to free space. allowBackup=false exists; separately test backup/dataExtractionRules, OEM device transfer, noBackupFilesDir, wrapper prefs, URI grants, exports, notification previews and screenshots; no universal transfer prevention claim. Cross-platform versioned schemas/shared vectors, native keystore adapters; API19 separate legacy experiment without weakening primary client.

## Acceptance criteria

| ID | Test | New criterion status |
|---|---|---|
| V01 | SEVT v1 upgrade, typed schema, malformed/oversize input | NOT RUN |
| V02 | Lock/write/close race, stale callback, no plaintext | NOT RUN |
| V03 | SAF export, CSV injection, cancel/revoke | NOT RUN |
| V04 | PIN rewrap, wrong PIN, rate limit, clock/reboot | NOT RUN |
| V05 | All 6 coordinator checkpoints + empty/new/legacy plaintext | NOT RUN |
| V06 | Concurrent append/migrate, v2/v3 MAC, no fallback | NOT RUN |
| V07 | Missing pepper/key, tamper, ENOSPC, recovery | NOT RUN |
| V08 | Guest allowlist, Emergency Lock without data loss | NOT RUN |
| V09 | Duress opt-in, interrupted revoke, repeat activation | NOT RUN |
| V10 | Backup/restore, OEM transfer, export copies, key revocation | NOT RUN |
| V11 | Quota/eviction, long-running writes, no raw audio | NOT RUN |
| V12 | Emergency contacts consent/offline/failure; no silent delivery | NOT RUN |

These are prospective criteria; preserve existing regression tests. Report exact SHA/run, actual result and test environment; existing partial evidence is not a pass of a new criterion.

## Existing design documents

- [APP_LOCK_SECURITY](APP_LOCK_SECURITY.en.md)
- [DURESS_MODE_DESIGN](DURESS_MODE_DESIGN.en.md)
- [ANDROID_LOCK_SCREEN](ANDROID_LOCK_SCREEN.en.md)
