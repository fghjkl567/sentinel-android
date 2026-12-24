# Реестр архитектурных решений — M01–M40

[English](ARCHITECTURE_DECISIONS.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md) · [Threat model](THREAT_MODEL.md) · [Release gates](RELEASE_ACCEPTANCE.md)

Краткий индекс существующих решений и предложений, не второй Roadmap. BASELINE — наблюдаемая архитектура; PROPOSED — документированная рекомендация до review владельца реализации, не автоматическое согласование или реализация. При изменении — superseding ADR и ссылки на доказательства; не переписывать скрыто security-решения.

| ID | Roadmap | Status | Decision | Обоснование / дизайн | Последствие / ограничение | Acceptance |
|---|---|---|---|---|---|---|
| ADR-01 | M02/M29 | BASELINE | Local-first / no-root | Публичные API и минимальные permissions; special privileges, Accessibility/root/Shizuku не требуются основному клиенту. | Нельзя обещать global mic/cell/OS control. | R05,R07 |
| ADR-02 | M04–M09/M17–M19 | PROPOSED | One owner / session boundary | Один владелец AudioRecord, отдельный AudioTrack, serialized controller; обычные Capture/Masking взаимоисключающие до проверенного lab duplex. | Проверка lifecycle/cancel/route/permission перед background FGS. | A01–A10,P01–P04 |
| ADR-03 | M11–M16/M29 | PROPOSED | Measurement before claims | Разделить OEM declaration, stream evidence и calibrated response; legacy scale сохранить до версионированной миграции; один FFT, metadata only. | #11/#12/#13 имеют CI PASS, но не merged и не физическая проверка. | D01–D12 |
| ADR-04 | M17–M20 | PROPOSED | Audible masking first; NUHF deferred | Обычные локальные звуковые профили, явный Stop; оценка разборчивости на синтетических данных. Активный NUHF не входит в релиз до safety review. | Нет заявлений о подавлении диктофонов, AI, SPL или directed beams без доказательств. | P12–P13,R04 |
| ADR-05 | M23–M28 | PROPOSED | PIN-bound journal / fail closed | Существующий coordinator v3 и случайный DEK, не второй vault implementation; commit intent, verify, authenticated manifest, verify, revoke legacy. No ordinary access during pending. | Guest/duress только после M26/M28; UI PIN текущего журнала не cryptographic gate. | V01–V12 |
| ADR-06 | M30–M36 | PROPOSED | Explicit external data boundary | OpenCellID только явный запрос; bounded response/cache, no hidden network, privacy notice. Новые VPN/maps требуют отдельного consent и review. | Не выводить negotiated cipher, location confidence или IMSI-catcher из недостаточных данных. | N01–N10 |
| ADR-07 | M03/M37–M40 | PROPOSED | Exact artifact / staged release | Отдельные gates build/install/start/UI/profile/security/physical; PASS относится к SHA и variant; Android 15/16 RC gate не пройден. | Не блокировать закрытый dev-test всей будущей функциональностью, не заявлять непроверенную совместимость. | R01–R07 |
| ADR-08 | M38/M39 | PROPOSED | Dependency and license evidence | Инвентарь direct/transitive, SBOM, лицензии и provenance отдельно от CI cache. Не выбирать лицензию проекта без владельца. | Нельзя считать версию/checksum доказательством отсутствия уязвимости. | R05,R06 |
| ADR-09 | M02/M17/M33 | PROPOSED | Logical module boundaries first | Выделять чистую платформенно-независимую логику в `:core:model` (pure Kotlin/JVM), сохраняя жёсткие границы (`*ViewModel`/`*UiState`/`*Screen`, отсутствие связей между фичами, изоляция vault и сети) с целевым разделением на `:core:vault`, `:core:ui`, `:feature:*`, `:data:*` при появлении тяжёлых SDK; при необходимости нативного слоя для DSP/криптографии предпочитать **Rust (`uniffi`)** вместо C/C++ ради безопасности памяти и чистых Kotlin-биндингов. | Требует дисциплины ревью до разделения Gradle; предотвращает преждевременное усложнение CI и JaCoCo. | R01,R05 |

## Управление изменениями

При отклонении реализации от контракта фиксировать контекст, альтернативы, решение, последствия, threat/acceptance IDs, владельца и точный SHA/PR. Документационный поток проверяет и фиксирует, но не реализует, не мержит и не публикует.
