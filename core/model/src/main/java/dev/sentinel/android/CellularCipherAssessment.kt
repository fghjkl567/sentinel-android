package dev.sentinel.android

/**
 * Pure Kotlin assessment and reference catalog for mobile-network air-interface ciphering (0.26).
 *
 * Security & honesty invariants:
 * - Never infer a GSM A5 algorithm from signal strength, Cell ID or 2G registration alone.
 * - Accept a negotiated cipher only when a trusted source explicitly provides algorithm, source and timestamp.
 * - Clearly distinguish GSM A5 radio-link ciphering from UMTS/LTE/5G protection and app-level E2EE.
 * - Never claim passive interception, IMSI capture, downgrade control or guaranteed IMSI-catcher detection.
 */
object CellularCipherAssessment {
    enum class Status { UNKNOWN, UNENCRYPTED, WEAK_LEGACY, LEGACY_CIPHER, UNRECOGNIZED }

    enum class Availability {
        EXPOSED,
        NOT_EXPOSED_BY_ANDROID,
        UNTRUSTED_OR_INVALID
    }

    data class Assessment(
        val status: Status,
        val algorithm: String?,
        val source: String?,
        val observedAtMs: Long?,
        val explanation: String,
        val availability: Availability = when {
            status != Status.UNKNOWN && !source.isNullOrBlank() && observedAtMs != null && observedAtMs > 0L ->
                Availability.EXPOSED
            else -> Availability.NOT_EXPOSED_BY_ANDROID
        },
        val observedTechnology: String? = null
    ) {
        fun statusLabel(isRussian: Boolean): String = when (status) {
            Status.UNKNOWN -> if (isRussian) {
                "Неизвестно — Android не раскрывает алгоритм"
            } else {
                "Unknown — Android does not expose the algorithm"
            }
            Status.UNENCRYPTED -> if (isRussian) {
                "Радиоканал GSM не зашифрован (A5/0)"
            } else {
                "GSM radio link is unencrypted (A5/0)"
            }
            Status.WEAK_LEGACY -> if (isRussian) {
                "Слабый устаревший алгоритм GSM (${algorithm ?: "A5"})"
            } else {
                "Weak legacy GSM cipher (${algorithm ?: "A5"})"
            }
            Status.LEGACY_CIPHER -> if (isRussian) {
                "Алгоритм GSM активен (${algorithm ?: "A5"})"
            } else {
                "GSM cipher reported active (${algorithm ?: "A5"})"
            }
            Status.UNRECOGNIZED -> if (isRussian) {
                "Неизвестный или несогласованный алгоритм"
            } else {
                "Unrecognized or inconsistent algorithm"
            }
        }

        fun availabilityLabel(isRussian: Boolean): String = when (availability) {
            Availability.EXPOSED -> if (isRussian) {
                "Предоставлено доверенным источником"
            } else {
                "Exposed by a trusted source"
            }
            Availability.NOT_EXPOSED_BY_ANDROID -> if (isRussian) {
                "Не раскрывается публичными API Android"
            } else {
                "Not exposed by public Android APIs"
            }
            Availability.UNTRUSTED_OR_INVALID -> if (isRussian) {
                "Источник не доверен или данные неполны"
            } else {
                "Untrusted source or incomplete observation"
            }
        }

        fun sourceLabel(isRussian: Boolean): String = when {
            !source.isNullOrBlank() -> source
            isRussian -> "Публичный API Android (данные о шифре отсутствуют)"
            else -> "Android public API (cipher not exposed)"
        }

        fun localizedExplanation(isRussian: Boolean): String {
            if (!isRussian) return explanation
            return when {
                status == Status.UNRECOGNIZED && observedTechnology != null && observedTechnology != "GSM" &&
                    algorithm?.startsWith("A5/") == true ->
                    "Алгоритмы A5 относятся только к GSM (2G); сочетание технологии $observedTechnology и $algorithm несогласовано."
                status == Status.UNENCRYPTED ->
                    "Сообщается, что шифрование радиоинтерфейса GSM отключено (A5/0). Это само по себе не раскрывает трафик со сквозным шифрованием (E2EE)."
                status == Status.WEAK_LEGACY ->
                    "Сообщается об устаревшем алгоритме GSM с известными практическими уязвимостями."
                status == Status.LEGACY_CIPHER ->
                    "Сообщается об активном шифре GSM. Это не эквивалентно защите UMTS/LTE/5G или сквозному шифрованию приложений."
                status == Status.UNRECOGNIZED ->
                    "Указанный алгоритм не входит в проверенный справочник GSM Sentinel."
                availability == Availability.UNTRUSTED_OR_INVALID ->
                    "Недоверенный или неполный источник отклонён: Sentinel не выводит алгоритм шифрования из силы сигнала, Cell ID или регистрации в 2G."
                else ->
                    "Публичные API Android обычно не раскрывают согласованный шифр GSM/радиоканала. Sentinel не угадывает его по уровню сигнала, Cell ID или типу сети 2G."
            }
        }
    }

    data class GsmCipherReference(
        val code: String,
        val era: String,
        val securityLevel: String,
        val summary: String
    )

    data class ProtectionLayerReference(
        val layer: String,
        val algorithms: String,
        val scope: String,
        val note: String
    )

    fun assess(
        technology: String?,
        algorithm: String?,
        source: String?,
        observedAtMs: Long?,
        sourceTrusted: Boolean
    ): Assessment {
        val normalizedTechnology = technology?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val normalizedAlgorithm = algorithm?.trim()?.uppercase()?.replace(" ", "")?.replace("-", "/")
            ?.takeIf { it.isNotEmpty() }
        val cleanSource = source?.trim()?.takeIf { it.isNotEmpty() }
        val validTimestamp = observedAtMs?.takeIf { it > 0L }

        if (!sourceTrusted || cleanSource == null || normalizedTechnology == null ||
            normalizedAlgorithm == null || validTimestamp == null
        ) {
            val availability = if (!sourceTrusted && normalizedAlgorithm != null) {
                Availability.UNTRUSTED_OR_INVALID
            } else {
                Availability.NOT_EXPOSED_BY_ANDROID
            }
            return Assessment(
                status = Status.UNKNOWN,
                algorithm = null,
                source = cleanSource,
                observedAtMs = validTimestamp,
                explanation = DEFAULT_UNKNOWN_EXPLANATION_EN,
                availability = availability,
                observedTechnology = normalizedTechnology
            )
        }

        if (normalizedTechnology != "GSM") {
            return if (normalizedAlgorithm.startsWith("A5/")) {
                Assessment(
                    status = Status.UNRECOGNIZED,
                    algorithm = normalizedAlgorithm,
                    source = cleanSource,
                    observedAtMs = validTimestamp,
                    explanation = "A5 algorithms apply to GSM; this technology/algorithm pairing is inconsistent.",
                    availability = Availability.UNTRUSTED_OR_INVALID,
                    observedTechnology = normalizedTechnology
                )
            } else {
                Assessment(
                    status = Status.UNKNOWN,
                    algorithm = null,
                    source = cleanSource,
                    observedAtMs = validTimestamp,
                    explanation = DEFAULT_UNKNOWN_EXPLANATION_EN,
                    availability = Availability.NOT_EXPOSED_BY_ANDROID,
                    observedTechnology = normalizedTechnology
                )
            }
        }

        val status = when (normalizedAlgorithm) {
            "A5/0" -> Status.UNENCRYPTED
            "A5/1", "A5/2" -> Status.WEAK_LEGACY
            "A5/3", "A5/4" -> Status.LEGACY_CIPHER
            else -> Status.UNRECOGNIZED
        }
        val explanation = when (status) {
            Status.UNENCRYPTED -> "GSM air-interface ciphering is reported as disabled. This does not reveal separately end-to-end encrypted traffic."
            Status.WEAK_LEGACY -> "A legacy GSM cipher with known practical weaknesses is reported."
            Status.LEGACY_CIPHER -> "A GSM cipher is reported as active. This is not equivalent to modern LTE/5G security or end-to-end encryption."
            Status.UNRECOGNIZED -> "The reported algorithm is not in Sentinel's verified GSM reference list."
            Status.UNKNOWN -> "The negotiated cipher is not exposed by an available trusted source."
        }
        return Assessment(
            status = status,
            algorithm = normalizedAlgorithm,
            source = cleanSource,
            observedAtMs = validTimestamp,
            explanation = explanation,
            availability = Availability.EXPOSED,
            observedTechnology = normalizedTechnology
        )
    }

    fun unknown(
        observedTechnology: String? = null,
        source: String? = null,
        observedAtMs: Long? = null
    ): Assessment = Assessment(
        status = Status.UNKNOWN,
        algorithm = null,
        source = source?.trim()?.takeIf { it.isNotEmpty() },
        observedAtMs = observedAtMs?.takeIf { it > 0L },
        explanation = DEFAULT_UNKNOWN_EXPLANATION_EN,
        availability = Availability.NOT_EXPOSED_BY_ANDROID,
        observedTechnology = observedTechnology?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    )

    fun gsmCipherReference(isRussian: Boolean): List<GsmCipherReference> = if (isRussian) {
        listOf(
            GsmCipherReference(
                code = "A5/0",
                era = "GSM (1991)",
                securityLevel = "Без шифрования",
                summary = "Радиоинтерфейс GSM передаётся в открытом виде (null cipher). Исторически допускался для экстренных вызовов или сетей без шифрования; не защищает голосовые вызовы и SMS на участке «телефон ↔ БС»."
            ),
            GsmCipherReference(
                code = "A5/1",
                era = "GSM (1987)",
                securityLevel = "Устарел / слабый",
                summary = "Исходный 64-битный потоковый шифр для Европы и США. Из-за малой фактической энтропии и атак с радужными таблицами считается криптографически слабым."
            ),
            GsmCipherReference(
                code = "A5/2",
                era = "GSM (1989, запрещён в 2006)",
                securityLevel = "Устарел / взламывается мгновенно",
                summary = "Намеренно ослабленный экспортный вариант GSM. Взламывается за миллисекунды на обычном оборудовании; GSMA запретила его поддержку в новых терминалах."
            ),
            GsmCipherReference(
                code = "A5/3",
                era = "GSM / 3GPP (2002)",
                securityLevel = "Усиленный GSM (KASUMI, 64 бит)",
                summary = "Блочный шифр на базе алгоритма KASUMI (как в раннем 3G). Заметно надёжнее A5/1 и A5/2, но ограничен 64-битным ключом GSM и отсутствием взаимной аутентификации 2G."
            ),
            GsmCipherReference(
                code = "A5/4",
                era = "GSM / 3GPP (2007)",
                securityLevel = "Наиболее стойкий GSM (KASUMI, 128 бит)",
                summary = "Вариант A5/3 со 128-битным ключом шифрования. Максимально доступный стандарт для GSM, однако сам протокол 2G остаётся архитектурно слабее 3G/4G/5G."
            )
        )
    } else {
        listOf(
            GsmCipherReference(
                code = "A5/0",
                era = "GSM (1991)",
                securityLevel = "Unencrypted",
                summary = "No GSM air-interface ciphering (null cipher). Radio frames between handset and tower travel in cleartext; historically allowed for emergency or unencrypted networks."
            ),
            GsmCipherReference(
                code = "A5/1",
                era = "GSM (1987)",
                securityLevel = "Legacy / weak",
                summary = "Original 64-bit GSM stream cipher. Practical time-memory trade-off (rainbow table) attacks make it weak against capable passive receivers."
            ),
            GsmCipherReference(
                code = "A5/2",
                era = "GSM (1989, banned 2006)",
                securityLevel = "Obsolete / broken in real time",
                summary = "Deliberately weakened export cipher. Broken in milliseconds on commodity hardware; GSMA banned support in compliant handsets."
            ),
            GsmCipherReference(
                code = "A5/3",
                era = "GSM / 3GPP (2002)",
                securityLevel = "Modernized GSM (KASUMI, 64-bit)",
                summary = "KASUMI-based cipher adapted from 3G. Much stronger than A5/1–A5/2, though still bounded by 64-bit GSM keys and one-way 2G tower authentication."
            ),
            GsmCipherReference(
                code = "A5/4",
                era = "GSM / 3GPP (2007)",
                securityLevel = "Strongest GSM (KASUMI, 128-bit)",
                summary = "128-bit key variant of A5/3 (KASUMI). The strongest standardized GSM radio cipher, though 2G still lacks the mutual authentication and signaling integrity of 3G/4G/5G."
            )
        )
    }

    fun protectionLayers(isRussian: Boolean): List<ProtectionLayerReference> = if (isRussian) {
        listOf(
            ProtectionLayerReference(
                layer = "1. GSM / 2G (радиоинтерфейс)",
                algorithms = "A5/0, A5/1, A5/2, A5/3 (KASUMI), A5/4 (128-бит)",
                scope = "Только эфир «телефон ↔ базовая станция»",
                note = "Односторонняя аутентификация (телефон не проверяет подлинность БС) и отсутствие контроля целостности сигнализации."
            ),
            ProtectionLayerReference(
                layer = "2. UMTS / LTE / 5G (радиоинтерфейс)",
                algorithms = "3G: UEA1–2 / UIA1–2 · LTE: EEA1–3 / EIA1–3 (SNOW 3G, AES, ZUC) · 5G: NEA1–3 / NIA1–3 + SUCI",
                scope = "Эфир «телефон ↔ сеть оператора»",
                note = "Отдельное семейство алгоритмов (не A5) с взаимной аутентификацией AKA и защитой целостности управляющих сообщений; в 5G SA дополнительно скрывается постоянный идентификатор (SUCI)."
            ),
            ProtectionLayerReference(
                layer = "3. Сквозное шифрование приложений (E2EE)",
                algorithms = "TLS 1.3, Signal Protocol, WireGuard / VPN и др.",
                scope = "От приложения на вашем телефоне до сервера или собеседника",
                note = "Не зависит от A5 или оператора связи: даже при слабом радиоканале содержимое E2EE-сообщений не раскрывается, хотя метаданные подключения к соте (факт связи, базовая станция) остаются видны сети."
            )
        )
    } else {
        listOf(
            ProtectionLayerReference(
                layer = "1. GSM / 2G (air interface)",
                algorithms = "A5/0, A5/1, A5/2, A5/3 (KASUMI), A5/4 (128-bit)",
                scope = "Handset ↔ base station radio link only",
                note = "One-way authentication (handset does not authenticate the tower) and no signaling integrity protection."
            ),
            ProtectionLayerReference(
                layer = "2. UMTS / LTE / 5G (air interface)",
                algorithms = "3G: UEA1–2 / UIA1–2 · LTE: EEA1–3 / EIA1–3 (SNOW 3G, AES, ZUC) · 5G: NEA1–3 / NIA1–3 + SUCI",
                scope = "Handset ↔ carrier radio/core access",
                note = "Distinct algorithm families (not A5) with mutual AKA authentication and control-plane integrity; 5G SA also conceals the subscriber identifier (SUCI)."
            ),
            ProtectionLayerReference(
                layer = "3. App end-to-end encryption (E2EE)",
                algorithms = "TLS 1.3, Signal Protocol, WireGuard / VPN, etc.",
                scope = "App on your device ↔ recipient or destination server",
                note = "Independent of GSM A5 or carrier radio ciphers: weak cellular air-interface ciphering does not decrypt E2EE payloads, though radio metadata (tower, timing, 2G fallback) remains observable to the network."
            )
        )
    }

    fun scopeDisclaimer(isRussian: Boolean): String = if (isRussian) {
        "Границы Sentinel: без перехвата чужого трафика, без сбора IMSI, без попыток принудительного понижения стандарта связи и без заявлений о гарантированном обнаружении IMSI-ловушек."
    } else {
        "Sentinel boundaries: no traffic interception, no IMSI capture, no forced downgrade attempts, and no claim of guaranteed IMSI-catcher detection."
    }

    private const val DEFAULT_UNKNOWN_EXPLANATION_EN =
        "Android's public APIs do not normally expose the negotiated GSM cipher. Sentinel will not infer it from signal strength, cell identity or 2G registration."
}
