# Acceptance matrix, release and development handoff — M37–M40

> Historical snapshot through 18 December 2026. For current results and workflow decisions see the [QA checkpoint](QA_CHECKPOINT.md).

[Russian](RELEASE_ACCEPTANCE.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md)

[ADDED] Proposed implementation/acceptance contract; not implementation or a claim that tests passed. Recheck actual SHA before code changes.


## Current checkpoint (2026-12-18)

Read-only snapshot at 13:30 UTC. Earlier paragraphs and tables below are historical records, not a live status. main d87f8c4 and master 018e19a remain unchanged; no published releases. Dev 0bb5413, internal b4167ad and main rollout 971744c reverted to the pre-SDK-cache workflow with skip-ci to conserve minutes; see [CI/CD](CI_CD.en.md). Current #5 is cac9f11; #19 consolidates audit at db8e0e3; both drafts and failed at latest inspected runs. #11–13 still drafts; do not mark their feature gates DONE.

| Run | Head / context | Result |
|---|---|---|
| [50192107744](https://github.com/fghjkl567/sentinel-android/actions/runs/50192107744) | cac9f11 · ci/budget-matrix-v2 · PR attempt 2 | PASS: 6 jobs (build, release-validation, API23/29/35/36) |
| [50190872242](https://github.com/fghjkl567/sentinel-android/actions/runs/50190872242) | 4d442d5 · QA API36 AOSP artifact diagnostic | PASS: 45 instrumentation tests; distinct artifact |
| [50265264796](https://github.com/fghjkl567/sentinel-android/actions/runs/50265264796) | cac9f11 · integration/0.1.0-audit · PR #5 | FAIL: build/release-validation PASS, API23/29 FAIL, modern matrix SKIPPED |
| [50266442765](https://github.com/fghjkl567/sentinel-android/actions/runs/50266442765) | db8e0e3 · integration/rc-audit-consolidated · PR #19 | FAIL: build/release-validation FAIL, emulator jobs SKIPPED |

Run 50190872242 logs confirm OK (45 tests) and successful instrumentation code; the artifact came from a different checkout, not the current RC. For the two newer failed runs, the job log endpoint returned 404/BlobNotFound; only job conclusions are verified. No diagnosis of quota, SDK, app defect or signing failure is established by those conclusions. R01/R02/R05/R06 remain open for the final exact candidate. A previous full-matrix PASS on the same PR head does not supersede a later failed run on another PR/test merge. Physical testing, signed production release, resolved SBOM and license decision remain unverified.

Integration #19 introduces tools/test_documentation.py. Its ARCHITECTURE*.md glob expects a component table in every matching document, including the ADR register. This is a predicted merge-time test incompatibility, not the proven cause of the latest failed job. Implementation owner should scope the test to component inventories rather than fabricate ADR rows. Planned components in ARCHITECTURE are explicitly marked [planned]. Review also overlapping docs/README/Architecture/Privacy changes in #1/#5/#19; preserve evidence and requirements across merges.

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

## Documentation ownership and evidence update (2026-12-18)

This workstream owns Roadmap, architecture, privacy/threat model, API compatibility, test/acceptance design and documentation review. Read implementation and CI evidence as needed, but do not write or modify application source, tests, build scripts, workflows, implementation branches or release configuration. Report defects and suggested acceptance criteria to the implementation workstream. No new code PRs, no merges, tags or releases from this workstream. Existing #11–#13 remain for the implementation owner to review; no automatic closure/revert/merge. Keep RU/EN synchronized and use the existing #7 documentation branch, with small reviewable diffs. The implementation team owns code decisions and execution.

Current checkpoint (historical baselines elsewhere refer to the revision originally inspected, not the current head): main d87f8c4; dev/0.2-diagnostics ef59ab6, [CI 50166071272](https://github.com/fghjkl567/sentinel-android/actions/runs/50166071272) PASS; integration/0.1.0-audit 018e19a, [CI 50167439433](https://github.com/fghjkl567/sentinel-android/actions/runs/50167439433) PASS, PR #5 still draft. #7 head d2a8bda before this docs update, [CI 50165721386](https://github.com/fghjkl567/sentinel-android/actions/runs/50165721386) build/vault PASS, audio-api23/internal-smoke SKIPPED. RC QA: three failed runs and new attempt 50171348602; see M03/M37 evidence below. No new physical or signed production evidence verified in this review.

| Milestone / PR | Head | CI | Integration |
|---|---|---|---|
| M29.1 [#11](https://github.com/fghjkl567/sentinel-android/pull/11) | 163dcac | [50166429103](https://github.com/fghjkl567/sentinel-android/actions/runs/50166429103) PASS (build, API23, API29) | Draft / unmerged |
| M06.1 [#12](https://github.com/fghjkl567/sentinel-android/pull/12) | 833b04a | [50167129249](https://github.com/fghjkl567/sentinel-android/actions/runs/50167129249) PASS (build, API23, API29) | Draft / stacked on #11 |
| M11.1 [#13](https://github.com/fghjkl567/sentinel-android/pull/13) | b403f83 | [50169597392](https://github.com/fghjkl567/sentinel-android/actions/runs/50169597392) PASS (build, API23, API29) | Draft / independent of #11/#12 |

All milestone checkboxes remain unchanged until integration and applicable acceptance evidence. M29.1 is OEM-declared read-only capabilities, not actual route or calibrated bandwidth. M06.1 is source-selection fallback and reported client sample rate, not completed controller/FGS/route quality. M11.1 is a normalized internal FFT API, not yet live capture; M11.2 workspace reuse remains unimplemented. #12 must be reviewed against #11 and retargeted/revalidated after dependency integration; #13 independent. Do not duplicate the open PR scopes. Implementation handoff priorities: M01/M03 release and device evidence, M04–M09 lifecycle/ownership gates, M26/M28 security work; M11.2/M12 only after applicable dependencies. No claim that all 40 milestones are implemented.

Distribution note: [Google Play policy](https://developer.android.com/google/play/requirements/target-sdk) rechecked 2026-12-18: standard new Android mobile apps and updates require target API 36 since 2026-08-31; the existing-app availability threshold differs. Closed sideload and Google Play submission have different gates. No SDK bump in this docs PR.

## M03/M37 [MODIFIED] RC QA evidence — 2026-12-18

The original API36 ZIP/ADB provisioning failure (50144904362) is historical. The newer RC matrix failures are distinct. Read-only review of Actions job logs and QA commit 7a00064; no QA changes from this documentation workstream.

| Run / head | Observed result | Classification |
|---|---|---|
| [50166068519](https://github.com/fghjkl567/sentinel-android/actions/runs/50166068519) / 6d4fb52 | Plan/build PASS; both profiles fail SDK preinstall; API35 log: sdkmanager command not found | Provisioning failure, no app result |
| [50167321686](https://github.com/fghjkl567/sentinel-android/actions/runs/50167321686) / bbd9c44 | Plan/build PASS; both UI jobs FAIL; API35 log confirms exact APK installed then App did not render | UI startup gate failed |
| [50169421275](https://github.com/fghjkl567/sentinel-android/actions/runs/50169421275) / d4bd780 | Both API35/36 logs confirm exact APK installed, correct actual API, only android visible in UI hierarchy | UI startup gate failed; root cause not established by job log alone |
| [50171348602](https://github.com/fghjkl567/sentinel-android/actions/runs/50171348602) / 7a00064 | Plan/build PASS; both profiles FAIL before install, checks=[]; Emulator did not settle at initial boot | Readiness gate failed, no app result |
| [50173320686](https://github.com/fghjkl567/sentinel-android/actions/runs/50173320686) / 3fe7997 | Plan/build and API36 Google APIs quick smoke PASS; API35 fails at boot (Google setup ANR) | Partial profile evidence; matrix FAIL |

For d4bd780 both failed reports identify the same APK SHA-256: 2c0dbd684eba7212e9b4adc4f1fa606a93f4769ffaab9dc4e9c5c90fcb299727 (reported hash, not independently recomputed). [API35 job](https://github.com/fghjkl567/sentinel-android/actions/runs/50169421275/job/154714961216) and [API36 job](https://github.com/fghjkl567/sentinel-android/actions/runs/50169421275/job/154714961348). Run lists unexpired reports for both profiles and the APK; artifact contents were not independently inspected. [QA DEVICE_LAB at 7a00064](https://github.com/fghjkl567/sentinel-android/blob/7a0006487b865aff98e8221ba6c1eb78d6daae7e/docs/DEVICE_LAB.md) reports am start Status: ok, top-resumed Sentinel, foreground ANR dialogs (launcher on API35, system on API36), no app crash in crash buffer. This is the QA author's recorded diagnosis, not a proof of app correctness. Latest QA commit already increases emulator resources and checks stable boot/viewport; do not duplicate or weaken its checks.

Acceptance stages (R02 refinement, not new milestone): provisioning/boot stable → exact APK hash/install → explicit Activity start → Sentinel foreground hierarchy with expected controls → full profile checks. Each stage has separate evidence; successful install or am start is not UI PASS. Preserve failures and reports; no dismissing ANR, skipping checks, weakening FLAG_SECURE or accepting unknown dialogs to get green. Use fresh synthetic emulator data; capture redacted foreground/window/activity/ANR/crash diagnostics as allowed. If UI failure repeats on a stable system, hand off to implementation owner to reproduce exact APK and investigate startup, not automatically label infrastructure. Release blocker P0 for claimed API35/36 RC compatibility; not a confirmed P0 application defect. Physical-device compatibility and signed release remain NOT VERIFIED.

CI policy: the current dev workflow at ef59ab6 uses paths-ignore for docs/Markdown. No new Android CI for a docs-only change is expected under that workflow; report NOT TRIGGERED only after checking the actual PR base/workflow and runs, not PASS. Older docs CI success applies only to its SHA; do not force unrelated code edits or a release to trigger tests.

## M02/M38 evidence index

[Threat model](THREAT_MODEL.en.md) (F01–F09, SEC-01–SEC-12) and [security acceptance](SECURITY_ACCEPTANCE.en.md) provide the current source-review mapping for R05/R07. All newly proposed validation scenarios remain NOT RUN unless independently evidenced. No new milestones or implementation claims.

Follow-up evidence: [API35](https://github.com/fghjkl567/sentinel-android/actions/runs/50171348602/job/154721480195), [API36](https://github.com/fghjkl567/sentinel-android/actions/runs/50171348602/job/154721480217) both report empty checks and boot-settle failure, reported APK SHA-256 7a90f808899c9d527b1b01706203f491011bccf48336ec3a69f4eb16abf97caf (not independently recomputed). QA commit 3fe7997 adjusts focus detection using activity diagnostics when the narrower window dump omits focus; does not establish a successful boot/UI. Do not duplicate the parallel QA fix. See [ADR register](ARCHITECTURE_DECISIONS.en.md) and [dependency/license baseline](SECURITY_ACCEPTANCE.en.md) for M38/M39 handoff.

## Current RC and CI evidence (2026-12-18, follow-up)

RC candidate **master 018e19a**, not latest integration e52b110 or dev c21844e. Source [CI 50169342755](https://github.com/fghjkl567/sentinel-android/actions/runs/50169342755) PASS, debug artifact ID 17169119558, exact reported SHA-256 2cc7d2666d6d63645978130f2ebcb96cffe44750bbb5932c0fac734b06d823e6 (not independently recomputed). [QA run 50178622457](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457) at 1a49fd2 reuses that artifact.

| Profile | Result | Stage/evidence |
|---|---|---|
| [API36 Google APIs](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439498) | PASS — quick only | Install, main screen, detailed profile and refresh, acoustic section, no initial microphone grant, inspector after ADB grant |
| [API35 Google APIs](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439685) | FAIL | Initial boot ANR: NexusLauncher; checks=[] |
| [API35 AOSP](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439572) | FAIL | Initial boot ANR: launcher3; checks=[] |
| [API36 AOSP](https://github.com/fghjkl567/sentinel-android/actions/runs/50178622457/job/154745439415) | FAIL | Initial boot ANR: SystemUI; checks=[] |

Earlier 50173320686 also passed API36 Google APIs quick smoke with a different reported APK hash; do not combine results as one exact artifact. Run 50177735655 failed all four SDK-install jobs (exit 127 observed in API36 job); run 50177014468 cancelled. R02 remains OPEN; latest RC has narrow positive API36 evidence, not complete Android 16 compatibility, no physical audio, modem, system permission dialog or signed-production evidence. Failed profiles have no app result, not proven app defects. Do not make a new candidate just to discard failures.

CI-only changes: dev 091d3d1 (SDK cache, #15), [50181433824](https://github.com/fghjkl567/sentinel-android/actions/runs/50181433824) all three jobs PASS; dev c21844e (#16, warm Gradle caches/single emulator boot), [50183890698](https://github.com/fghjkl567/sentinel-android/actions/runs/50183890698) running at inspection. Integration e52b110 [50183910658](https://github.com/fghjkl567/sentinel-android/actions/runs/50183910658) and internal 5a68d9b [50183880640](https://github.com/fghjkl567/sentinel-android/actions/runs/50183880640) running; previous heads have success, not evidence for latest. main d87f8c4 unchanged. #11–13 remain drafts. No new app implementation from this documentation workstream.

[User guide](USER_GUIDE.en.md) and [reporting procedure](REPORTING.en.md) refine R07 and closed testing; do not count as executed acceptance tests.

## M39 — CI/CD operational reference

[CI/CD architecture and operations](CI_CD.en.md) is the authoritative documentation checkpoint for the current rollout. It distinguishes dev/internal/main-rollout from hardened integration e52b110 and describes the exact master-tip release gate; historical run records above are not overwritten. New production signing, full rollout and R06 remain unverified.
