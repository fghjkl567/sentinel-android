# Sentinel CI/CD — architecture and operations (M39)

> Historical snapshot through 18 December 2026. For current results and workflow decisions see the [QA checkpoint](QA_CHECKPOINT.md).

[Russian](CI_CD.md) · [Development](DEVELOPMENT.en.md) · [Release](RELEASING.en.md) · [Acceptance](RELEASE_ACCEPTANCE.en.md)

Read-only review on 2026-12-18. Describes workflows at the listed SHAs, not an approved configuration across all branches. This document is the current CI/CD entry point; historical results in RELEASE_ACCEPTANCE keep their date and SHA. The documentation workstream does not change pipelines or initiate publication.


## Current configuration (`main`)

- Primary workflow `.github/workflows/android-ci.yml`: `build` runs `:app:fastCheck` (`:core:model:test` + `:app:testDebugUnitTest`, JaCoCo >= 80%/80% on critical vault classes, Android Lint) and builds debug + instrumentation APKs; `vault-instrumented` runs smoke and the real `AndroidKeyStoreIntegrationTest` + `deviceTest` suite on API 29 (after unit tests migrated to JVM); `audio-api23` runs smoke and `AudioDiagnosticsTest` on API 23; `release-validation` builds and verifies release APK/AAB signatures using an ephemeral key.
- Release workflow `.github/workflows/release.yml` and `tools/verify_release_ref.py`: validate `vMAJOR.MINOR.PATCH` against the default branch (`main`, retaining `master` compatibility) and latest successful push CI before reading signing secrets, then sign and publish `app-release.apk`, `app-release.aab`, `SHA256SUMS.txt`, and curated notes from `docs/releases/<tag>.md`.

## Historical operational snapshot — 2026-12-18

This section supersedes earlier rollout descriptions below for current configuration; historical evidence is preserved.

- Dev 0bb5413, internal b4167ad and main rollout 971744c restore the pre-SDK-cache workflow to conserve runner minutes (skip-ci commits). Actual source has installed Gradle 8.9, default-branch-only Gradle cache writes, API23 clean AVD snapshot restore/save and API29 cold boot. No current-head run established by earlier green results. Main itself remains d87f8c4.
- Integration cac9f11 introduces budget-matrix-v2: mandatory build/API23/API29/release-validation, opt-in API35 Google APIs and API36 AOSP default on workflow_dispatch full_matrix or PR labelled ci-full-matrix before update; max-parallel 2, fail-fast false. No modern matrix on ordinary push solely because of the branch. Gradle cache writes main/master only by ref; PR refs read-only. Optional avd_cache and configuration_cache default false; SDK and clean API23 snapshot opt-in, snapshot generation restricted to manual main/master dispatch, KVM and known runner image. Never cache installed APK or user data. API29/modern cold boot. Integration wrapper and exact APK hash verification remain; release-ref script still requires four core master push jobs; modern results remain a separate acceptance gate.
- API29/modern filters exclude AudioDiagnosticsTest when available; non-API23 instrumentation count must be at least 45. Do not interpret optional modern SKIPPED as successful device test.
- Both latest integration runs failed; earlier budget-matrix attempt 2 succeeded with all six jobs. Logs for latest failures unavailable. See [current release evidence](RELEASE_ACCEPTANCE.en.md#current-checkpoint-2026-12-18). Do not claim rollout complete or measure speedup from different suites. Do not start extra runs merely for docs.

## 1. Historical rollout checkpoint (previous variants)

| Branch | Head | Run | State at inspection |
|---|---|---|---|
| dev/0.2-diagnostics | c21844e | [50183890698](https://github.com/fghjkl567/sentinel-android/actions/runs/50183890698) | SUCCESS; build PASS; vault-instrumented PASS; audio-api23 PASS |
| test/0.1.0-internal | 5a68d9b | [50183880640](https://github.com/fghjkl567/sentinel-android/actions/runs/50183880640) | SUCCESS; build PASS; vault-instrumented PASS; audio-api23 PASS |
| integration/0.1.0-audit | e52b110 | [50183910658](https://github.com/fghjkl567/sentinel-android/actions/runs/50183910658) | SUCCESS; build PASS; release-validation PASS; vault-instrumented PASS; audio-api23 PASS |
| ci/rollout-main (#10, draft) | 60c2a5f | [50181735107](https://github.com/fghjkl567/sentinel-android/actions/runs/50181735107) | SUCCESS; build/API29 PASS; API23 SKIPPED |

Earlier SDK-cache runs dev [50181433824](https://github.com/fghjkl567/sentinel-android/actions/runs/50181433824) at 091d3d1, internal [50181424829](https://github.com/fghjkl567/sentinel-android/actions/runs/50181424829) at 06d4edf, integration [50181477073](https://github.com/fghjkl567/sentinel-android/actions/runs/50181477073) at 712c1f2 succeeded. Do not transfer PASS to new SHAs. master 018e19a is the earlier RC; main d87f8c4 is the default branch, unchanged by these updates. PRs #5/#10 remain drafts. In a PR run github.sha may be a test-merge SHA; record both PR head and actual checkout SHA from build/artifact rather than treating them as identical.

## 2. Android CI pipeline

```mermaid
flowchart TD
    A["Checkout: exact revision"] --> B["JDK 17 / Gradle 8.9 / cache"]
    B --> C["Unit + Lint + build two APKs once"]
    C --> D["SHA-named debug + androidTest artifacts"]
    D --> E["API 23: smoke / audio"]
    D --> F["API 29: smoke / instrumentation"]
    A --> G["Integration only: release-validation with disposable key"]
    E --> H["Test evidence"]
    F --> H
    G --> H
```

| Job | Purpose |
|---|---|
| build | JVM unit, Lint, debug APK + androidTest APK |
| vault-instrumented | API29 x86_64 |
| audio-api23 | API23 x86 |
| release-validation | Ephemeral signing (integration) |

Dev/internal/main-rollout family: ubuntu-24.04, Temurin JDK 17, setup-gradle@v5 with Gradle 8.9, one Gradle invocation with --no-daemon --build-cache --parallel for :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest. Presence of AudioDiagnosticsTest and internal_smoke.py determines applicable suites. API23 conditional; API29 excludes AudioDiagnosticsTest if present. If smoke exists it precedes instrumentation on the same emulator, then app uninstall, viewport reset and fresh app/test APK install. Validate JUnit verdict and nonzero count, not just ADB exit status. API23 may be smoke-only without the audio class.

Hardened integration variant: ./gradlew, SHA-256 verification of wrapper JAR and Gradle 8.9 distributionSha256Sum, --no-configuration-cache. internal_smoke.py required, both emulator jobs mandatory; API29 runs full suite with minimum 45 tests and successful completion count check. API23 runs smoke and AudioDiagnosticsTest if present. Assert app/test packages absent before smoke. Both APK hashes are passed as build outputs and compared after download. Release-validation is a separate parallel job without production secrets.

CI artifacts: sentinel-debug-{checkout SHA}, sentinel-androidtest-{checkout SHA}, sentinel-test-results-api{API}-{checkout SHA}; 14-day retention. No APK recompilation in emulator jobs. Dev/internal check actual API and print APK SHA but lack the integration variant's comparison of both hashes against build outputs. Do not describe these variants as equally strict. Test logs use synthetic data; review redaction before distribution.

## 3. Cache and performance

| Layer | Policy |
|---|---|
| Gradle | setup-gradle@v5; --build-cache --parallel; no clean in CI/release. Write only on pushes to default branch or allowlisted master/dev/internal/integration refs. PR, workflow_dispatch and release read-only. |
| SDK tools | Separate exact key android-sdk-tools-v1: OS, runner arch, ImageVersion, build-tools 37.0.0. Cache emulator, platform-tools, build-tools/37.0.0. |
| SDK image | Separate exact key android-sdk-image-v1: OS, runner arch, ImageVersion, API, target, AVD arch. Cache specific system image and platform. |
| AVD | No snapshot, userdata, installed APK, permission or key caching. One clean boot per job, -no-snapshot. |
| Release | Gradle cache read-only; signing configuration cache disabled. Signing secrets and temporary keystore excluded from SDK/Gradle caches and artifacts. Verify actual release workflow. |

When ImageVersion is unknown, SDK cache is not used; restore/save are best-effort. On miss or incomplete packages, sdkmanager from cmdline-tools (fallback executable search) installs required packages, with up to three attempts and delays. Check package.xml, system.img, android.jar, executables and revision metadata. Presence checks are not independent SDK cryptographic verification. SDK save allowed only on branch push within workflow triggers; do not assume Gradle allowlist also restricts SDK save. Integration push trigger omits integration/0.1.0-audit although Gradle allowlist includes it: current PR run read-only, so a warm branch-local cache is not guaranteed. Check scope/branch access, eviction and runner ImageVersion. Do not restore arbitrary SDK with a broad fallback prefix.

Before emulator boot, check free disk and KVM; unused hosted-runner toolchains may be cleaned when space is low, software emulation may be slower if KVM unavailable. Do not port sudo cleanup to self-hosted runners without separate review. Compare cold/warm duration with same suites, variant, runner and cache-hit; record queue, build, SDK install, boot, instrumentation and upload separately. Cache hit is not a correctness gate; if corrupted, controlled invalidation by CI owner and revalidation without skipping tests. No proven speedup percentage yet.

## 4. Signed release: two different variants

Dev/internal/main-rollout contain tag-triggered release.yml with secret validation, release APK/AAB build, temporary key removal, signature checks and SHA256SUMS.txt. They lack integration's strict master-tip CI gate and split signing/publish jobs; do not treat as verified production route.

Integration variant e52b110:

```mermaid
flowchart TD
    A["Approved stable version tag on current main tip"] --> B["verify_release_ref.py: exact tag / latest main push CI"]
    B --> C["Wrapper integrity + release policy tests"]
    C --> D["Read-only signing job: release unit / lint / APK / AAB"]
    D --> E["Verify signing alias + SHA256SUMS"]
    E --> F["Remove temporary key / upload verified files"]
    F --> G["Separate publish job: verify checksums"]
    G --> H["GitHub Release"]
```

- verify_release_ref.py runs before signing secrets: stable vMAJOR.MINOR.PATCH tag push only, matching app versionName, checkout/tag/event commit; HEAD equals current default-branch tip (`main`, keeping `master` compatibility). Read-only GitHub token checks latest matching push Android CI for exact SHA. All four jobs build, vault-instrumented, audio-api23, release-validation must be completed/success, not SKIPPED; PR runs, old PASS and incomplete job lists are rejected.
- tools/build_signed_release.sh shared by release-validation with disposable PKCS12 and production signing. Release unit/lint rerun on release variant; no clean. Wrapper/JAR and distribution checksum, parser/ref regression tests required. --no-configuration-cache prevents retaining signing configuration.
- tools/verify_release.sh requires exactly one APK and one AAB; APK verified by apksigner, signer SHA-256 matched to selected alias; AAB verified by jarsigner -verify -strict with keystore/alias. SHA256SUMS.txt generated. Temporary production keystore removed always; disposable CI key removed by trap. No physical disk erasure claim.
- Release job contents:read/actions:read only; publish job contents:write, downloads sentinel-release-{checkout SHA}, verifies SHA256SUMS and publishes APK/AAB/checksums. Intermediate release artifact retention 30 days. Publish does not rebuild or receive signing secrets.
- Actual protected branch/tag configuration, environment approval and secret access require separate owner verification; script does not replace ref protection. Review immutable action pinning, resolved SBOM and independently expected production certificate identity before release. Do not tag an old/unverified branch. CI disposable key is not production.

## 5. Operations and handoff

- Triggers differ: dev/internal/main-rollout ignore docs/** and Markdown on push/PR; hardened integration has no paths-ignore. Check actual docs PR base and runs rather than promising no CI. workflow_dispatch uses read-only Gradle cache. Android CI concurrency cancels prior runs on same ref; release does not cancel.
- On failure record SHA, job, step, cache keys/hit, provisioning/install/UI/instrumentation stage, report and artifact. SDK/ANR before APK does not prove app bug; zero tests, checksum mismatch, skipped mandatory job and signing mismatch are FAIL gates. Do not weaken checks.
- Before production rollout: reconcile #5/#10 without losing hardened gates, validate exact master push, physical/upgrade/privacy/security acceptance, owner approval. API35/36 matrix incomplete; production signing and publication unverified. No tag from documentation workstream.
- After current runs complete, update rollout table here and R01/R06 in [acceptance](RELEASE_ACCEPTANCE.en.md) if applicable; do not mark milestones DONE from green CI alone.

Sources: [dev android-ci c21844e](https://github.com/fghjkl567/sentinel-android/blob/c21844ee726fb1463ff428589f3ebe9503dcc20c/.github/workflows/android-ci.yml) · [integration android-ci e52b110](https://github.com/fghjkl567/sentinel-android/blob/e52b1109a74433269e027a8ccac398417c46c9dd/.github/workflows/android-ci.yml) · [integration release](https://github.com/fghjkl567/sentinel-android/blob/e52b1109a74433269e027a8ccac398417c46c9dd/.github/workflows/release.yml) · [ref gate](https://github.com/fghjkl567/sentinel-android/blob/e52b1109a74433269e027a8ccac398417c46c9dd/tools/verify_release_ref.py).
