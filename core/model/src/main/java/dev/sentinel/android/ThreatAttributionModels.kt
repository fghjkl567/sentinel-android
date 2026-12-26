package dev.sentinel.android

import dev.sentinel.android.cell.CellTowerCheckState
import dev.sentinel.android.cell.CellTowerCheckStatus
import java.util.Locale
import kotlin.math.roundToInt

// ===================== 1. ULTRASONIC BEACON SIGNATURE ATTRIBUTION =====================

enum class UltrasonicBeaconFamily {
    SILVERPUSH_LIKE,
    SHOPKICK_OR_RETAIL_LIKE,
    TV_OR_MEDIA_WATERMARK_LIKE,
    NEARBY_PAIRING_LIKE,
    PSU_DISPLAY_CARRIER,
    UNKNOWN_ULTRASONIC_SOURCE
}

data class BeaconAttributionReport(
    val family: UltrasonicBeaconFamily,
    val confidencePercent: Int,
    val isLikelyThreat: Boolean,
    val headlineRu: String,
    val headlineEn: String,
    val summaryRu: String,
    val summaryEn: String,
    val reasonsRu: List<String>,
    val reasonsEn: List<String>,
    val adviceRu: String,
    val adviceEn: String,
    val honestLimitRu: String,
    val honestLimitEn: String
) {
    fun headline(isRussian: Boolean): String = if (isRussian) headlineRu else headlineEn
    fun summary(isRussian: Boolean): String = if (isRussian) summaryRu else summaryEn
    fun reasons(isRussian: Boolean): List<String> = if (isRussian) reasonsRu else reasonsEn
    fun advice(isRussian: Boolean): String = if (isRussian) adviceRu else adviceEn
    fun honestLimit(isRussian: Boolean): String = if (isRussian) honestLimitRu else honestLimitEn
}

object UltrasonicBeaconIdentifier {
    fun identify(
        detection: BeaconDetection,
        classification: UltrasonicClassificationReport,
        history: List<UltrasonicPeakSample> = emptyList(),
        matchedRule: BeaconRule? = null
    ): BeaconAttributionReport {
        val freqHz = detection.frequencyHz
        val khzRu = "%.2f".format(Locale("ru", "RU"), freqHz / 1000.0)
        val khzEn = "%.2f".format(Locale.US, freqHz / 1000.0)
        val snrRu = "%.1f".format(Locale("ru", "RU"), detection.snrDb)
        val snrEn = "%.1f".format(Locale.US, detection.snrDb)
        val driftInt = classification.frequencyDriftHz.roundToInt()

        val family = when {
            classification.classification == UltrasonicClassification.PSU_OR_DISPLAY_INTERFERENCE ->
                UltrasonicBeaconFamily.PSU_DISPLAY_CARRIER

            classification.classification == UltrasonicClassification.MODULATED_FSK_BEACON &&
                freqHz in 17_500.0..18_399.0 ->
                UltrasonicBeaconFamily.TV_OR_MEDIA_WATERMARK_LIKE

            classification.classification == UltrasonicClassification.MODULATED_FSK_BEACON &&
                freqHz in 18_400.0..19_600.0 ->
                UltrasonicBeaconFamily.SILVERPUSH_LIKE

            classification.classification == UltrasonicClassification.MODULATED_FSK_BEACON &&
                freqHz > 19_600.0 ->
                UltrasonicBeaconFamily.SHOPKICK_OR_RETAIL_LIKE

            (classification.classification == UltrasonicClassification.IMPULSIVE_TRANSIENT ||
                detection.consecutiveFrames <= 4) &&
                freqHz in 18_200.0..20_200.0 &&
                detection.kind == BeaconSignalKind.MODULATED_BEACON ->
                UltrasonicBeaconFamily.NEARBY_PAIRING_LIKE

            else -> UltrasonicBeaconFamily.UNKNOWN_ULTRASONIC_SOURCE
        }

        val isLikelyThreat = family in setOf(
            UltrasonicBeaconFamily.SILVERPUSH_LIKE,
            UltrasonicBeaconFamily.SHOPKICK_OR_RETAIL_LIKE,
            UltrasonicBeaconFamily.TV_OR_MEDIA_WATERMARK_LIKE
        )

        val reasonsRu = mutableListOf(
            "Пиковая частота: $khzRu кГц · уровень ${"%.1f".format(Locale("ru", "RU"), detection.peakDbfs)} dBFS · SNR +$snrRu дБ",
            "Профиль сигнала: ${if (detection.kind == BeaconSignalKind.MODULATED_BEACON) "модулированный (скачки частоты)" else "ровная несущая"} · кадров подряд: ${detection.consecutiveFrames}",
            "Разброс частоты Δf ≈ $driftInt Гц · σ(SNR) ≈ ${"%.1f".format(Locale("ru", "RU"), classification.snrStdDb)} дБ (выборка: ${history.size.coerceAtLeast(1)} кадр.)"
        )
        val reasonsEn = mutableListOf(
            "Peak frequency: $khzEn kHz · level ${"%.1f".format(Locale.US, detection.peakDbfs)} dBFS · SNR +$snrEn dB",
            "Signal shape: ${if (detection.kind == BeaconSignalKind.MODULATED_BEACON) "modulated (frequency hops)" else "steady carrier"} · streak: ${detection.consecutiveFrames} frame(s)",
            "Frequency drift Δf ≈ $driftInt Hz · σ(SNR) ≈ ${"%.1f".format(Locale.US, classification.snrStdDb)} dB (window: ${history.size.coerceAtLeast(1)} frame(s))"
        )
        if (matchedRule != null) {
            val rKhz = "%.2f".format(Locale.US, matchedRule.frequencyHz / 1000.0)
            reasonsRu += "Совпало локальное правило beacon_rules: $rKhz кГц ±${matchedRule.toleranceHz.toInt()} Гц (${matchedRule.action.name})"
            reasonsEn += "Matched local beacon_rules entry: $rKhz kHz ±${matchedRule.toleranceHz.toInt()} Hz (${matchedRule.action.name})"
        }

        val (headlineRu, headlineEn, summaryRu, summaryEn, adviceRu, adviceEn) = when (family) {
            UltrasonicBeaconFamily.SILVERPUSH_LIKE -> Sextuple(
                "Вероятно: кросс-девайсный УЗ-маяк (профиль SilverPush / FSK)",
                "Likely: cross-device ultrasonic beacon (SilverPush / FSK profile)",
                "Модулированные скачки в полосе 18.4–19.6 кГц характерны для рекламных и аналитических УЗ-маяков связывания устройств.",
                "Modulated hops in 18.4–19.6 kHz match cross-device advertising and analytics ultrasonic beacons.",
                "Нажмите «Прослушать пик (pitch-down)» (цифровой чирп слышен отчётливо), запишите в журнал или включите маскирующий шум.",
                "Tap Audible preview (pitch-down) to hear digital chirps, log to journal, or turn on masking noise."
            )
            UltrasonicBeaconFamily.SHOPKICK_OR_RETAIL_LIKE -> Sextuple(
                "Вероятно: маяк присутствия / ритейл-УЗ (профиль Shopkick / 19.6+ кГц)",
                "Likely: presence / retail ultrasonic beacon (Shopkick / 19.6+ kHz profile)",
                "Модулированный сигнал выше 19.6 кГц часто используется маяками геолокации в магазинах, ТЦ и переговорных.",
                "Modulated packets above 19.6 kHz are commonly used by in-store presence and proximity beacons.",
                "Отойдите на 2–3 метра, чтобы проверить направленность источника; при необходимости включите маскировку.",
                "Move 2–3 meters away to verify source directionality, and enable masking if needed."
            )
            UltrasonicBeaconFamily.TV_OR_MEDIA_WATERMARK_LIKE -> Sextuple(
                "Вероятно: медиа-метка / ТВ-маяк (17.5–18.4 кГц)",
                "Likely: TV / media acoustic watermark (17.5–18.4 kHz)",
                "Нижняя часть УЗ-диапазона с модуляцией характерна для акустических водяных знаков ТВ, рекламы и стриминга.",
                "Modulated energy in 17.5–18.4 kHz matches broadcast, TV, and streaming acoustic watermarks.",
                "Проверьте, не включён ли рядом телевизор, колонка или рекламный экран; при желании добавьте исключение или включите маскировку.",
                "Check nearby TVs, speakers, or digital signage; add an ignore rule or turn on masking if unwanted."
            )
            UltrasonicBeaconFamily.NEARBY_PAIRING_LIKE -> Sextuple(
                "Вероятно: короткий УЗ-маяк сопряжения (профиль Nearby / Chromecast)",
                "Likely: short pairing beacon (Nearby / Chromecast profile)",
                "Краткий модулированный импульс в 18.2–20.2 кГц часто отправляют смарт-ТВ и устройства при поиске поблизости.",
                "Brief modulated bursts in 18.2–20.2 kHz are often emitted by smart TVs and nearby pairing accessories.",
                "Если рядом есть смарт-ТВ или медиаприставка, проверьте повтор через 10–15 секунд; постоянные пакеты стоит записать в журнал.",
                "If a smart TV or casting device is nearby, watch for repeats over 10–15 s and log persistent bursts."
            )
            UltrasonicBeaconFamily.PSU_DISPLAY_CARRIER -> Sextuple(
                "Вероятно: бытовая наводка БП / экрана (не маяк)",
                "Likely: electronics PSU / display carrier (not a beacon)",
                "Ровная немодулированная частота без скачков типична для импульсного блока питания, LED-лампы или монитора.",
                "A steady unmodulated tone without hops is typical of switching power adapters, LED drivers, or displays.",
                "Можно безопасно нажать «Запомнить помеху комнаты», чтобы не получать ложных срабатываний на этой частоте.",
                "You can safely tap Remember room hum to suppress repeated alerts on this frequency."
            )
            UltrasonicBeaconFamily.UNKNOWN_ULTRASONIC_SOURCE -> Sextuple(
                "Неопределённый ВЧ-сигнал ($khzRu кГц)",
                "Unclassified HF signal ($khzEn kHz)",
                "Зафиксирована заметная энергия в ВЧ-диапазоне, но профиль пока не совпадает с типовыми FSK-маяками или ровным БП.",
                "Noticeable high-frequency energy detected, though the pattern does not yet match a clear FSK beacon or steady PSU hum.",
                "Подождите 3–5 секунд для накопления кадров, прослушайте pitch-down и сравните уровень в другой точке комнаты.",
                "Wait 3–5 seconds for more frames, try pitch-down preview, and check the level from another spot."
            )
        }

        return BeaconAttributionReport(
            family = family,
            confidencePercent = classification.confidencePercent,
            isLikelyThreat = isLikelyThreat,
            headlineRu = headlineRu,
            headlineEn = headlineEn,
            summaryRu = summaryRu,
            summaryEn = summaryEn,
            reasonsRu = reasonsRu,
            reasonsEn = reasonsEn,
            adviceRu = adviceRu,
            adviceEn = adviceEn,
            honestLimitRu = "Оценка по частотно-модуляционной сигнатуре (не декодированный ID передатчика и не доказательство слежки).",
            honestLimitEn = "Estimated from frequency and modulation signature (not a decoded transmitter ID or forensic proof)."
        )
    }
}

private data class Sextuple<A, B, C, D, E, F>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E,
    val f: F
)

// ===================== 2. CELL TOWER / CATCHER VERDICT & PER-TOWER REASONS =====================

enum class CellVerdictLevel {
    NORMAL,
    WATCH,
    SUSPICIOUS,
    DANGEROUS
}

enum class CellAnomalyProfile {
    NORMAL_OBSERVATION,
    BLACKLISTED_TOWER,
    IMSI_CATCHER_PATTERN,
    UNVERIFIED_TOWER,
    SIGNAL_OR_HANDOVER_ANOMALY
}

data class CellVerdictFactor(
    val code: String,
    val title: String,
    val explanation: String,
    val severity: CellularRiskAnalyzer.Severity
)

data class CellServingVerdict(
    val level: CellVerdictLevel,
    val profile: CellAnomalyProfile,
    val headlineRu: String,
    val headlineEn: String,
    val summaryRu: String,
    val summaryEn: String,
    val factors: List<CellVerdictFactor>,
    val adviceRu: String,
    val adviceEn: String,
    val honestLimitRu: String,
    val honestLimitEn: String
) {
    fun headline(isRussian: Boolean): String = if (isRussian) headlineRu else headlineEn
    fun summary(isRussian: Boolean): String = if (isRussian) summaryRu else summaryEn
    fun advice(isRussian: Boolean): String = if (isRussian) adviceRu else adviceEn
    fun honestLimit(isRussian: Boolean): String = if (isRussian) honestLimitRu else honestLimitEn
}

data class TowerSuspicionDetail(
    val level: CellVerdictLevel,
    val shortReasonRu: String,
    val shortReasonEn: String,
    val reasonsRu: List<String>,
    val reasonsEn: List<String>
) {
    fun shortReason(isRussian: Boolean): String = if (isRussian) shortReasonRu else shortReasonEn
    fun reasons(isRussian: Boolean): List<String> = if (isRussian) reasonsRu else reasonsEn
}

object CellTowerVerdictAnalyzer {
    private val CATCHER_CODES = setOf(
        "RAT_DOWNGRADE_TO_2G",
        "UNEXPECTED_2G_IN_REGION",
        "UNUSUALLY_STRONG_2G_SIGNAL",
        "SIGNAL_SPIKE_ON_SWITCH",
        "NEIGHBOR_ISOLATION_ANOMALY",
        "OPEN_CELL_ID_NOT_FOUND",
        "HYBRID_TOWER_UNVERIFIED",
        "BLACKLISTED_SERVING_CELL"
    )

    private val UNVERIFIED_CODES = setOf(
        "OPEN_CELL_ID_NOT_FOUND",
        "HYBRID_TOWER_UNVERIFIED",
        "UNVERIFIED_NEIGHBOR_CELLS"
    )

    fun evaluateServingVerdict(
        findings: List<CellularRiskAnalyzer.Finding>,
        isBlacklisted: Boolean = false,
        isTrusted: Boolean = false,
        servingTechnology: String? = null
    ): CellServingVerdict {
        val actionable = findings.filter { it.severity != CellularRiskAnalyzer.Severity.INFO }
        val factors = findings.map {
            CellVerdictFactor(
                code = it.code,
                title = it.title,
                explanation = it.explanation,
                severity = it.severity
            )
        }
        val codes = findings.mapTo(mutableSetOf()) { it.code }
        val catcherScore = codes.count { it in CATCHER_CODES } +
            if ("LEGACY_2G" in codes && catcherScoreBoost(codes)) 1 else 0
        val hasDowngrade2g = "RAT_DOWNGRADE_TO_2G" in codes ||
            ("LEGACY_2G" in codes && ("UNEXPECTED_2G_IN_REGION" in codes || "UNUSUALLY_STRONG_2G_SIGNAL" in codes))
        val hasBlacklisted = isBlacklisted || "BLACKLISTED_SERVING_CELL" in codes
        val hasUnverified = codes.any { it in UNVERIFIED_CODES }
        val moderateCount = actionable.count { it.severity == CellularRiskAnalyzer.Severity.MODERATE }

        val (level, profile, headlineRu, headlineEn, summaryRu, summaryEn, adviceRu, adviceEn) = when {
            hasBlacklisted && !isTrusted -> Octuple(
                CellVerdictLevel.DANGEROUS,
                CellAnomalyProfile.BLACKLISTED_TOWER,
                "Опасная БС: станция в вашем чёрном списке",
                "Dangerous tower: serving cell is blacklisted",
                "Текущая обслуживающая вышка помечена в ЧС (${actionable.size} риск-фактор.).",
                "Your serving base station is in your local Blacklist (${actionable.size} risk factor(s)).",
                "Избегайте голосовых звонков и SMS по сотовой сети, при необходимости включите Авиарежим или отойдите; если вышка легитимна — отметьте её как «Доверенная».",
                "Avoid sensitive cellular calls/SMS, toggle Airplane mode or move away if needed, or mark Trusted if you confirmed it is a legitimate carrier tower."
            )
            catcherScore >= 2 || (hasDowngrade2g && moderateCount >= 2) -> Octuple(
                CellVerdictLevel.DANGEROUS,
                CellAnomalyProfile.IMSI_CATCHER_PATTERN,
                "Высокий риск: совпало несколько признаков ложной БС / IMSI-ловушки",
                "High risk: multiple rogue-BTS / IMSI-catcher indicators matched",
                "Одновременно сработали $catcherScore коррелирующих признака (например, 2G/сброс, скачок сигнала, пропажа соседей или отсутствие в базах).",
                "$catcherScore correlated indicators fired together (e.g., 2G downgrade, signal spike, neighbor wipeout, or database absence).",
                "Не передавайте конфиденциальные данные по обычной связи и SMS, сверьте вышку на карте БС, используйте E2EE-мессенджеры или Авиарежим.",
                "Avoid sensitive voice/SMS over cellular, inspect the tower on the map, and rely on E2EE messengers or Airplane mode."
            )
            hasUnverified && (moderateCount >= 1 || servingTechnology.equals("GSM", ignoreCase = true)) -> Octuple(
                CellVerdictLevel.SUSPICIOUS,
                CellAnomalyProfile.UNVERIFIED_TOWER,
                "Подозрительная БС: отсутствует в базах провайдеров",
                "Suspicious tower: missing from tower databases",
                "Станция не найдена в локальном Room и выбранных базах БС (${actionable.size} фактор.).",
                "Tower was not found in local Room or enabled lookup databases (${actionable.size} factor(s)).",
                "Откройте спойлер с причинами и сверьте на карте: новые или сельские вышки оператора тоже могут отсутствовать в базах, но в паре со сбросом в 2G это повод для осторожности.",
                "Expand the reasons spoiler and check the map: newly deployed carrier towers can also be missing, though combined with 2G drops it warrants caution."
            )
            moderateCount >= 1 -> Octuple(
                CellVerdictLevel.SUSPICIOUS,
                CellAnomalyProfile.SIGNAL_OR_HANDOVER_ANOMALY,
                "Подозрительная активность сотовой сети (${actionable.size})",
                "Suspicious cellular behavior (${actionable.size})",
                "Зафиксированы умеренные аномалии переключения, уровня сигнала или технологии сети.",
                "Moderate anomalies detected in handover, signal strength, or radio technology.",
                "Раскройте детали ниже и повторите снимок через 15–30 секунд в другой точке, чтобы отличить переход в лифте/подвале от аномальной вышки.",
                "Expand details below and re-check in 15–30 seconds from another spot to distinguish indoor coverage drops from an anomalous tower."
            )
            actionable.isNotEmpty() -> Octuple(
                CellVerdictLevel.WATCH,
                CellAnomalyProfile.SIGNAL_OR_HANDOVER_ANOMALY,
                "Есть замечания низкого уровня (${actionable.size})",
                "Low-level notices (${actionable.size})",
                "Отмечены базовые изменения (например, 2G, смена кода оператора или скачок сигнала).",
                "Basic changes noted (such as 2G registration, operator code change, or signal step).",
                "Раскройте спойлер, если хотите увидеть причины; единичное замечание обычно объясняется покрытием или перемещением.",
                "Expand the spoiler to inspect reasons; a single low-level notice is usually explained by coverage or movement."
            )
            else -> Octuple(
                CellVerdictLevel.NORMAL,
                CellAnomalyProfile.NORMAL_OBSERVATION,
                "Признаков ложной БС не выявлено",
                "No rogue-BTS indicators triggered",
                "Простые эвристики по текущему снимку не нашли аномалий.",
                "Basic heuristics found no anomalies in the current snapshot.",
                "Если нужно проверить вышку подробнее, обновите снимок или откройте карту БС.",
                "Refresh again later or open the tower map if you want deeper context."
            )
        }

        return CellServingVerdict(
            level = level,
            profile = profile,
            headlineRu = headlineRu,
            headlineEn = headlineEn,
            summaryRu = summaryRu,
            summaryEn = summaryEn,
            factors = factors,
            adviceRu = adviceRu,
            adviceEn = adviceEn,
            honestLimitRu = "Анализ строится по публичным полям модема Android и базам БС: это контекстные признаки, а не криминалистическое доказательство IMSI-catcher.",
            honestLimitEn = "Built from public Android telephony fields and tower databases: contextual risk indicators, not forensic proof of an IMSI catcher."
        )
    }

    private fun catcherScoreBoost(codes: Set<String>): Boolean =
        "NEIGHBOR_ISOLATION_ANOMALY" in codes ||
            "SIGNAL_SPIKE_ON_SWITCH" in codes ||
            "OPEN_CELL_ID_NOT_FOUND" in codes ||
            "HYBRID_TOWER_UNVERIFIED" in codes

    fun evaluateTowerCardReason(
        technology: String,
        signalDbm: Int?,
        isBlacklisted: Boolean,
        isTrusted: Boolean,
        checkStatus: CellTowerCheckStatus?,
        activeRegion: CountryRadioProfile?,
        decodedBand: DecodedChannel?,
        isServing: Boolean,
        servingFindings: List<CellularRiskAnalyzer.Finding> = emptyList()
    ): TowerSuspicionDetail? {
        if (isTrusted && !isBlacklisted) return null

        val reasonsRu = mutableListOf<String>()
        val reasonsEn = mutableListOf<String>()
        var dangerous = false

        if (isBlacklisted) {
            dangerous = true
            reasonsRu += "Станция внесена в ваш локальный чёрный список (ЧС БС)."
            reasonsEn += "Tower is present in your local Cell Blacklist."
        }
        if (checkStatus?.state == CellTowerCheckState.DOWNGRADE_2G) {
            dangerous = true
            reasonsRu += "Зафиксирован принудительный или внезапный переход на 2G (GSM) на этой БС."
            reasonsEn += "Sudden or unexpected downgrade to 2G (GSM) flagged on this tower."
        }
        if (checkStatus?.state == CellTowerCheckState.NOT_FOUND) {
            val providers = checkStatus.checkedProviders.joinToString("/").ifBlank { "Room/API" }
            reasonsRu += "Не найдена в проверенных базах ($providers) — может быть новой вышкой оператора либо неподтверждённой станцией."
            reasonsEn += "Not found in queried databases ($providers) — may be a new carrier mast or an unverified station."
        }
        if (technology.equals("GSM", ignoreCase = true)) {
            if (activeRegion?.status2g == RadioStatus.SUNSET) {
                dangerous = true
                reasonsRu += "Работает в 2G (GSM), хотя для региона «${activeRegion.displayName(true)}» сети 2G отмечены как отключённые."
                reasonsEn += "Uses 2G (GSM) even though 2G is marked sunset in ${activeRegion.displayName(false)}."
            } else {
                reasonsRu += "Использует устаревшее поколение 2G (GSM) со слабой защитой радиоканала."
                reasonsEn += "Uses legacy 2G (GSM) with weaker radio-interface protection."
            }
            if (signalDbm != null && signalDbm in -52..-10) {
                reasonsRu += "Необычно мощный сигнал 2G ($signalDbm dBm) — источник может находиться очень близко."
                reasonsEn += "Unusually strong 2G signal ($signalDbm dBm) — transmitter may be very close."
            }
        }
        if (decodedBand != null && activeRegion != null &&
            decodedBand.band != "NR" && decodedBand.band !in activeRegion.commonBands
        ) {
            reasonsRu += "Редкий диапазон ${decodedBand.band} (${DiagnosticsDisplay.frequencyMhz(decodedBand.downlinkMhz, true)}) для региона «${activeRegion.displayName(true)}»."
            reasonsEn += "Uncommon band ${decodedBand.band} (${DiagnosticsDisplay.frequencyMhz(decodedBand.downlinkMhz, false)}) for ${activeRegion.displayName(false)}."
        }
        if (isServing) {
            for (f in servingFindings) {
                if (f.code in setOf("SIGNAL_SPIKE_ON_SWITCH", "NEIGHBOR_ISOLATION_ANOMALY", "OPERATOR_CHANGED", "RAT_DOWNGRADE_TO_2G")) {
                    if (f.severity == CellularRiskAnalyzer.Severity.MODERATE) dangerous = true
                    if (f.title !in reasonsRu) reasonsRu += f.title
                    if (f.title !in reasonsEn) reasonsEn += f.title
                }
            }
        }

        if (reasonsRu.isEmpty()) return null

        val level = when {
            dangerous || reasonsRu.size >= 3 -> CellVerdictLevel.DANGEROUS
            reasonsRu.size >= 2 || checkStatus?.state == CellTowerCheckState.NOT_FOUND -> CellVerdictLevel.SUSPICIOUS
            else -> CellVerdictLevel.WATCH
        }
        val shortRu = when (level) {
            CellVerdictLevel.DANGEROUS -> "Почему опасна? (${reasonsRu.size})"
            CellVerdictLevel.SUSPICIOUS -> "Почему подозрительна? (${reasonsRu.size})"
            else -> "Детали риска (${reasonsRu.size})"
        }
        val shortEn = when (level) {
            CellVerdictLevel.DANGEROUS -> "Why dangerous? (${reasonsEn.size})"
            CellVerdictLevel.SUSPICIOUS -> "Why suspicious? (${reasonsEn.size})"
            else -> "Risk details (${reasonsEn.size})"
        }
        return TowerSuspicionDetail(
            level = level,
            shortReasonRu = shortRu,
            shortReasonEn = shortEn,
            reasonsRu = reasonsRu,
            reasonsEn = reasonsEn
        )
    }
}

private data class Octuple<A, B, C, D, E, F, G, H>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E,
    val f: F,
    val g: G,
    val h: H
)

// ===================== 3. ACTIVE MICROPHONE OCCUPANCY & CANDIDATE APPS =====================

enum class MicAudioSourceKind {
    VOICE_COMMUNICATION,
    VOICE_RECOGNITION,
    CAMCORDER,
    MIC,
    UNPROCESSED,
    VOICE_PERFORMANCE,
    OTHER;

    fun label(isRussian: Boolean): String = when (this) {
        VOICE_COMMUNICATION -> if (isRussian) "Звонок / мессенджер (VOICE_COMMUNICATION)" else "Call / messenger (VOICE_COMMUNICATION)"
        VOICE_RECOGNITION -> if (isRussian) "Голосовой ассистент (VOICE_RECOGNITION)" else "Voice assistant (VOICE_RECOGNITION)"
        CAMCORDER -> if (isRussian) "Видеокамера / запись видео (CAMCORDER)" else "Video camera (CAMCORDER)"
        MIC -> if (isRussian) "Микрофон / диктофон (MIC)" else "Microphone / recorder (MIC)"
        UNPROCESSED -> if (isRussian) "Сырой захват (UNPROCESSED)" else "Raw audio capture (UNPROCESSED)"
        VOICE_PERFORMANCE -> if (isRussian) "Живой голос / стрим (VOICE_PERFORMANCE)" else "Live voice / stream (VOICE_PERFORMANCE)"
        OTHER -> if (isRussian) "Сторонняя аудиосессия" else "Audio capture session"
    }
}

data class ActiveRecordingSessionInfo(
    val sourceKind: MicAudioSourceKind,
    val deviceLabel: String? = null,
    val sampleRateHz: Int? = null,
    val silenced: Boolean? = null
) {
    fun formatLine(isRussian: Boolean): String {
        val parts = mutableListOf(sourceKind.label(isRussian))
        sampleRateHz?.takeIf { it > 0 }?.let { hz ->
            parts += if (isRussian) "${hz / 1000} кГц" else "${hz / 1000} kHz"
        }
        deviceLabel?.takeIf { it.isNotBlank() }?.let { parts += it }
        if (silenced == true) {
            parts += if (isRussian) "заглушён ОС" else "silenced by OS"
        }
        return parts.joinToString(" · ")
    }
}

data class MicCandidateApp(
    val packageName: String,
    val label: String,
    val hasInternet: Boolean,
    val isSystemApp: Boolean,
    val isTrusted: Boolean = false
)

data class MicOccupancyReport(
    val isBusy: Boolean,
    val activeCount: Int,
    val headlineRu: String,
    val headlineEn: String,
    val sessionLinesRu: List<String>,
    val sessionLinesEn: List<String>,
    val candidates: List<MicCandidateApp>,
    val androidLimitRu: String,
    val androidLimitEn: String
) {
    fun headline(isRussian: Boolean): String = if (isRussian) headlineRu else headlineEn
    fun sessionLines(isRussian: Boolean): List<String> = if (isRussian) sessionLinesRu else sessionLinesEn
    fun androidLimit(isRussian: Boolean): String = if (isRussian) androidLimitRu else androidLimitEn
}

object MicOccupancyAnalyzer {
    fun evaluate(
        activeRecordingCount: Int?,
        sessions: List<ActiveRecordingSessionInfo>,
        candidates: List<MicCandidateApp>,
        micSilencedByOtherApp: Boolean = false
    ): MicOccupancyReport {
        val effectiveCount = maxOf(
            activeRecordingCount ?: 0,
            sessions.size,
            if (micSilencedByOtherApp) 1 else 0
        )
        val isBusy = effectiveCount > 0 || micSilencedByOtherApp

        val sortedCandidates = candidates
            .distinctBy { it.packageName }
            .sortedWith(
                compareBy<MicCandidateApp>(
                    { it.isTrusted },
                    { it.isSystemApp },
                    { !it.hasInternet },
                    { it.label.lowercase(Locale.ROOT) }
                )
            )

        val primarySourceRu = sessions.firstOrNull()?.sourceKind?.label(true)
        val primarySourceEn = sessions.firstOrNull()?.sourceKind?.label(false)

        val headlineRu = when {
            micSilencedByOtherApp && primarySourceRu != null ->
                "Микрофон перехвачен другим приложением: $primarySourceRu"
            micSilencedByOtherApp ->
                "Микрофон перехвачен сторонним приложением (Sentinel заглушён ОС)"
            effectiveCount > 0 && primarySourceRu != null ->
                "Микрофон сейчас занят ($effectiveCount): $primarySourceRu"
            effectiveCount > 0 ->
                "Микрофон сейчас занят: активных сессий $effectiveCount"
            activeRecordingCount == null ->
                "Статус занятости микрофона недоступен на Android < 7.0"
            else ->
                "Активных записей микрофона сейчас нет"
        }

        val headlineEn = when {
            micSilencedByOtherApp && primarySourceEn != null ->
                "Microphone claimed by another app: $primarySourceEn"
            micSilencedByOtherApp ->
                "Microphone claimed by another app (Sentinel silenced by OS)"
            effectiveCount > 0 && primarySourceEn != null ->
                "Microphone is busy ($effectiveCount): $primarySourceEn"
            effectiveCount > 0 ->
                "Microphone is busy: $effectiveCount active session(s)"
            activeRecordingCount == null ->
                "Active microphone session status requires Android 7.0+"
            else ->
                "No active microphone recordings reported"
        }

        return MicOccupancyReport(
            isBusy = isBusy,
            activeCount = effectiveCount,
            headlineRu = headlineRu,
            headlineEn = headlineEn,
            sessionLinesRu = sessions.map { it.formatLine(true) },
            sessionLinesEn = sessions.map { it.formatLine(false) },
            candidates = sortedCandidates,
            androidLimitRu = "Без root Android скрывает точное имя пакета чужого записывающего приложения в публичном API. Ниже показан тип аудиосессии и список установленных программ с выданным правом микрофона; точное имя и время смотрите в «Privacy Dashboard Android» (кнопка ниже).",
            androidLimitEn = "Without root, Android hides the third-party recording app's package name from public APIs. Below are the active capture type and installed apps with granted microphone permission; tap Android Privacy Dashboard below for the exact OS-reported app name and timestamp."
        )
    }
}
