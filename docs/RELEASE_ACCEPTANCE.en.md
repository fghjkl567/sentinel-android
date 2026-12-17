# Acceptance matrix, release and development handoff — M37–M40

[Russian](RELEASE_ACCEPTANCE.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md)

[ADDED] Proposed implementation/acceptance contract; not implementation or a claim that tests passed. Recheck actual SHA before code changes.

## Evidence baseline and status rules

main d87f8c4; dev/0.2-diagnostics e5bbb19 (CI 50138415768 success); integration/0.1.0-audit 6898262 includes P2, PR #5 draft; PR #6 bounds separate; PR #7 docs on dev. CI #50158953927 for c210636: build/vault-instrumented PASS, audio-api23/internal-smoke SKIPPED. CI #50161870898 for 8ff93d7 was in progress at inspection (build PASS, vault-instrumented in progress, audio/internal smoke skipped); never transfer result to final SHA. d2ab427/50133043781: API23/29 installed-APK smoke, 43 instrumented API29 per INTERNAL_TEST, not physical mic. QA 93bd944/50144904362 API35 PASS, API36 NOT VERIFIED due system image ZIP error/ADB connection refused before APK verification. Check final run and exact APK hash. ci/optimize-android-pipeline and integration/ci-p2-optimized are parallel work; do not modify.

## M37 [MODIFIED] Device lab

Matrix: API23 minimum; 24 tiles; 26 channels/focus; 28 FGS; 29 sharing/cell; 30 privacy-sensitive; 31 background FGS/Mic access; 33 notifications; 34 typed FGS/while-in-use/tile; 35 target/focus; 36 compatibility/SDK upgrade separate. API19 separate feasibility, not primary support. Emulator: exact APK install, startup, permission deny/grant/revoke, lifecycle, Keystore, PIN, smoke; physical: at least available old API and modern device, at least two OEMs for route/mic claims, call/VoIP, Bluetooth/USB, screen-off, thermal/battery, modem and actual calibration. Unavailable API/OEM NOT RUN and limit claimed scope, never fabricate PASS. Retry QA infra failure with valid image, boot readiness and hash; never suppress failure.

## M38 [ADDED] Security regression

OWASP MASVS/MASTG: map applicable STORAGE, CRYPTO, AUTH, NETWORK, PLATFORM, CODE, RESILIENCE, PRIVACY controls to source and test IDs with N/A rationale; not certification. Negative tests: untrusted intents/IPC, PendingIntent mutability, exported components, permission revocation, parsing bounds, corrupt data, backup/restore, secrets in logs, dependency/license/SBOM, network default-deny features, no cleartext, release signing. Review actual threat model/behavior, no root/privileged bypass. Critical/high issues fixed or feature disabled; documented owner acceptance for lower residual severity. No absolute privacy/anti-surveillance claims.

## M39 [MODIFIED] Release hardening

P2 and CI optimization separate PRs; reconcile actual changes/gates, do not duplicate. Gradle wrapper/distribution checksum, reviewed pinned dependencies/actions, least-privilege token, signing secrets only trusted release job, no production credentials on untrusted PR; ephemeral test signing, APK/AAB certificate identity and SHA-256 verification, SBOM, artifact provenance. R8 only with separate measured regression; release tests/lint must cover tagged commit/variant, debug pass is not release. No publication/tag from docs PR. Check target SDK policy for distribution channel; sideload debug is not Play release.

## M40 [MODIFIED] Release candidate

Do not wait for all 40 milestones for first 0.1.x: closed debug is limited testing of current scope; signed RC only after applicable gates, advanced features disabled/not claimed. No Duress/NUHF/VPN/FGS claims before acceptance. Release gate: exact SHA, clean reviewed PR, build/unit/lint, applicable instrumented/physical tests, APK/AAB identity/hash/install/upgrade, security review, changelog, RU/EN privacy, rollback/upgrade notes, known limits, owner approval. Skipped is not success. If device gate unmet, limit scope/closed testing, do not publish as fully verified compatibility. No rollback promise after irreversible vault migration; verify recovery/compatibility before release.

## Unified order and dependencies

M01/M03 audit integration and QA; M02 threat model; M26/M28 existing independent security work, M23/M25 before PIN-bound writer switch. M04→M05→M06→M07→M08/M09→M10; M11→M12→M13/M14→M15→M16, M23 contract before M09/M15. M17 foreground→M19→M20, M18 optional after M13/safety, M21/M22 after M07/M09/M19. M24 after M23; M27 after M26 and M28/security review. M29→M30→M31; M32 separate, M33 independent opt-in, M34 after M29/M30/M32, M35 after M34, M36 after M24/M30/M34. M37–M40 recurring gates for every scope. P0 mandatory for affected feature, P1 core, P2 optional. Preserve original Roadmap versions. Configurable observation band retains original 17.8–20 kHz option alongside proposed 18–22 kHz only where supported.

## Chat handoff

Task template: ID, goal, base branch/SHA, scope/non-goals, dependent contracts, affected files, acceptance IDs, security/privacy gates. Start: fetch HEAD, open PRs, CI, read current docs/source, check overlap. New branch from agreed base, minimal diff, tests. End: commit SHA, PR URL, changed files, run ID, actual PASS/FAIL/SKIPPED/NOT RUN, APK hash if relevant, limitations/decisions, next step. No duplicate PR for same scope, no main merge/release without explicit approval. Before integrating #7 reconcile overlapping docs with #1/#5 and P2/optimization; no whole-file replacement. Keep documentation and implementation status separate.

## Acceptance criteria

| ID | Test | New criterion status |
|---|---|---|
| R01 | Exact commit CI + unit/lint/build; release variant separately | NOT RUN |
| R02 | API matrix install/start/permission/lifecycle | NOT RUN |
| R03 | Keystore/PIN/upgrade/recovery instrumentation | NOT RUN |
| R04 | Physical device capture/playback/route/modem/battery | NOT RUN |
| R05 | MASVS/MASTG mapped evidence and dependency review | NOT RUN |
| R06 | Signing identity/hash/SBOM/provenance; install/upgrade | NOT RUN |
| R07 | Scope/known limits, RU/EN privacy/changelog, owner approval | NOT RUN |

These are prospective criteria; preserve existing regression tests. Report exact SHA/run, actual result and test environment; existing partial evidence is not a pass of a new criterion.

## References

- https://mas.owasp.org/MASVS/
- https://mas.owasp.org/MASTG/
- https://developer.android.com/studio/publish/app-signing
