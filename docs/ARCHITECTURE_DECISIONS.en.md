# Architecture decision register — M01–M40

[Russian](ARCHITECTURE_DECISIONS.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md) · [Threat model](THREAT_MODEL.en.md) · [Release gates](RELEASE_ACCEPTANCE.en.md)

Short index of existing decisions and proposals, not a second roadmap. BASELINE means observed architecture; PROPOSED means documented recommendation awaiting implementation-owner review, not approved by implication or implemented. Use superseding ADR and evidence links for changes; never silently rewrite a security decision.

| ID | Roadmap | Status | Decision | Rationale / design | Consequence / limitation | Acceptance |
|---|---|---|---|---|---|---|
| ADR-01 | M02/M29 | BASELINE | Local-first / no-root | Public APIs and minimum permissions; no special privileges, Accessibility/root/Shizuku required in core client. | No global mic/cell/OS control claims. | R05,R07 |
| ADR-02 | M04–M09/M17–M19 | PROPOSED | One owner / session boundary | One AudioRecord owner, separate AudioTrack, serialized controller; ordinary Capture/Masking exclusive until verified lab duplex. | Lifecycle/cancel/route/permission validation before background FGS. | A01–A10,P01–P04 |
| ADR-03 | M11–M16/M29 | PROPOSED | Measurement before claims | Separate OEM declaration, stream evidence and calibrated response; preserve legacy scale until versioned migration; one FFT, metadata only. | #11/#12/#13 CI PASS, but unmerged and not physical validation. | D01–D12 |
| ADR-04 | M17–M20 | PROPOSED | Audible masking first; NUHF deferred | Ordinary local audio profiles, explicit Stop; intelligibility evaluation with synthetic data. Active NUHF outside release before safety review. | No recorder/AI defeat, SPL or directed-beam claims without evidence. | P12–P13,R04 |
| ADR-05 | M23–M28 | PROPOSED | PIN-bound journal / fail closed | Existing v3 coordinator and random DEK, not second implementation; commit intent, verify, authenticated manifest, verify, revoke legacy. No ordinary access during pending. | Guest/duress after M26/M28 only; current UI PIN is not journal cryptographic gate. | V01–V12 |
| ADR-06 | M30–M36 | PROPOSED | Explicit external data boundary | OpenCellID explicit request only; bounded response/cache, no hidden network, privacy notice. New VPN/maps require separate consent/review. | No inferred negotiated cipher, location confidence or IMSI-catcher from insufficient data. | N01–N10 |
| ADR-07 | M03/M37–M40 | PROPOSED | Exact artifact / staged release | Separate build/install/start/UI/profile/security/physical gates; PASS tied to SHA and variant; Android 15/16 RC gate unmet. | Do not gate closed dev tests on every future feature; no unverified compatibility claims. | R01–R07 |
| ADR-08 | M38/M39 | PROPOSED | Dependency and license evidence | Direct/transitive inventory, SBOM, licenses and provenance separate from CI cache. No project license selection without owner. | Version/checksum not proof of no vulnerabilities. | R05,R06 |
| ADR-09 | M02/M17/M33 | PROPOSED | Logical module boundaries first | Keep platform-neutral logic in pure Kotlin/JVM (`:core:model`) and enforce strict boundaries (`*ViewModel`/`*UiState`/`*Screen`, no cross-feature links, isolated vault and network adapters) toward `:core:vault`, `:core:ui`, `:feature:*`, `:data:*` as heavy optional SDKs arrive; if a native layer is ever needed for DSP or cryptography, prefer **Rust (`uniffi`)** over C/C++ for memory safety and clean Kotlin bindings. | Requires review discipline before Gradle enforcement; avoids premature CI and JaCoCo complexity. | R01,R05 |

## Change control

When implementation deviates from a contract, record context, alternatives, decision, consequences, threat/acceptance IDs, owner and exact SHA/PR. The documentation workstream reviews and records, but does not implement, merge or publish.
