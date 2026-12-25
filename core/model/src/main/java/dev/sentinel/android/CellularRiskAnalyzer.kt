package dev.sentinel.android

object CellularRiskAnalyzer {
    const val STALE_AGE_SECONDS = 60L

    data class CellSample(
        val technology: String,
        val registered: Boolean,
        val identity: String,
        val signalDbm: Int,
        val mcc: String? = null,
        val mnc: String? = null,
        val areaCode: Long? = null,
        val cellId: Long? = null,
        val ageSeconds: Long? = null,
        val channelNumber: Int? = null
    )

    enum class Severity { INFO, LOW, MODERATE }

    data class Finding(
        val code: String,
        val title: String,
        val explanation: String,
        val severity: Severity
    )

    private fun text(isRussian: Boolean, ru: String, en: String): String =
        if (isRussian) ru else en

    private fun ratRank(technology: String): Int = when {
        technology.startsWith("NR", ignoreCase = true) || technology.contains("5G", ignoreCase = true) -> 5
        technology.equals("LTE", ignoreCase = true) -> 4
        technology.equals("WCDMA", ignoreCase = true) ||
            technology.equals("UMTS", ignoreCase = true) ||
            technology.equals("TD-SCDMA", ignoreCase = true) ||
            technology.equals("CDMA", ignoreCase = true) -> 3
        technology.equals("GSM", ignoreCase = true) -> 2
        else -> 0
    }

    fun evaluate(
        current: List<CellSample>,
        previous: List<CellSample> = emptyList(),
        isRussian: Boolean = true,
        regionProfile: CountryRadioProfile? = null,
        openCellIdNotFound: Boolean = false,
        hybridUnknownSuspicious: Boolean = false,
        blacklistedServingCell: Boolean = false,
        blacklistedNeighborCount: Int = 0,
        unverifiedNeighborCount: Int = 0
    ): List<Finding> {
        val findings = mutableListOf<Finding>()
        val servingCells = current.filter { it.registered }
        val serving = servingCells.firstOrNull()
        val previousServing = previous.firstOrNull { it.registered }

        if (serving == null) {
            findings += Finding(
                code = "NO_SERVING_CELL_DATA",
                title = text(isRussian, "Нет данных о serving cell", "No serving-cell data"),
                explanation = text(isRussian, "Android не предоставил зарегистрированную соту. Это ограничение наблюдения, а не признак атаки.", "Android did not provide a registered cell. This is an observation limitation, not an attack indicator."),
                severity = Severity.INFO
            )
            return findings
        }

        if (servingCells.size > 1) {
            findings += Finding(
                code = "MULTIPLE_SERVING_CELLS",
                title = text(isRussian, "Обнаружено несколько зарегистрированных сот", "Multiple registered cells reported"),
                explanation = text(isRussian, "Устройство может использовать две SIM-карты или агрегацию несущих. Изменения между снимками могут относиться к разным подпискам.", "The device may have dual SIM or carrier aggregation active. Changes between snapshots may come from different subscriptions."),
                severity = Severity.INFO
            )
        }

        if (serving.ageSeconds != null && serving.ageSeconds >= STALE_AGE_SECONDS) {
            findings += Finding(
                code = "STALE_CELL_CACHE",
                title = text(isRussian, "Данные обслуживающей соты устарели", "Serving-cell snapshot is stale"),
                explanation = text(isRussian, "Android вернул кэшированные сведения старше минуты. Они могут не отражать текущее состояние радиосети.", "Android returned cached cell metadata older than one minute. It may not reflect the live radio state."),
                severity = Severity.INFO
            )
        }

        if (serving.technology.equals("GSM", ignoreCase = true)) {
            findings += Finding(
                code = "LEGACY_2G",
                title = text(isRussian, "Устройство зарегистрировано в 2G", "Device is registered on 2G"),
                explanation = text(isRussian, "Сети 2G имеют более слабые механизмы защиты. Причиной может быть покрытие, настройки оператора или устройства; само по себе это не доказывает IMSI-catcher.", "2G networks have weaker security mechanisms. Coverage or carrier/device settings may explain this; by itself, this does not prove an IMSI catcher."),
                severity = Severity.LOW
            )
        }

        val previousRank = previousServing?.let { ratRank(it.technology) } ?: 0
        val currentRank = ratRank(serving.technology)
        if (previousServing != null && previousRank >= 4 && currentRank == 2) {
            findings += Finding(
                code = "RAT_DOWNGRADE_TO_2G",
                title = text(isRussian, "Понижение поколения сети до 2G", "Radio technology dropped to 2G"),
                explanation = text(isRussian, "Переход с LTE/5G на GSM снижает защиту радиоканала. Причиной могут быть покрытие, голосовой вызов (CSFB) или настройки оператора; единичный переход не доказывает IMSI-catcher.", "Dropping from LTE/5G to GSM reduces air-interface protection. Coverage, voice fallback (CSFB) or carrier settings can explain this; a single drop does not prove an IMSI catcher."),
                severity = Severity.MODERATE
            )
        } else if (previousServing != null && previousRank >= 4 && currentRank == 3) {
            val sunset3g = regionProfile?.status3g == RadioStatus.SUNSET
            findings += Finding(
                code = "RAT_DOWNGRADE_TO_3G",
                title = text(isRussian, "Понижение поколения сети до 3G", "Radio technology dropped to 3G"),
                explanation = text(
                    isRussian,
                    "Переход с ${previousServing.technology} на ${serving.technology}. Часто бывает при CSFB-звонке или слабом покрытии LTE/5G; в регионах с отключённым 3G требует повышенного внимания.",
                    "Dropped from ${previousServing.technology} to ${serving.technology}. Common during CSFB voice fallback or weak LTE/5G coverage; warrants closer review where 3G is sunset."
                ),
                severity = if (sunset3g) Severity.MODERATE else Severity.LOW
            )
        } else if (previousServing != null && !previousServing.technology.equals(serving.technology, ignoreCase = true)) {
            findings += Finding(
                code = "RAT_CHANGED",
                title = text(isRussian, "Изменилась технология сети", "Radio technology changed"),
                explanation = text(isRussian, "Переключение с ${previousServing.technology} на ${serving.technology} обычно происходит при перемещении или изменении покрытия.", "Switching from ${previousServing.technology} to ${serving.technology} is common during movement or coverage changes."),
                severity = Severity.INFO
            )
        }

        if (currentRank == 2 && serving.signalDbm in -52..-10) {
            findings += Finding(
                code = "UNUSUALLY_STRONG_2G_SIGNAL",
                title = text(
                    isRussian,
                    "Необычно сильный сигнал 2G (${serving.signalDbm} dBm)",
                    "Unusually strong 2G signal (${serving.signalDbm} dBm)"
                ),
                explanation = text(
                    isRussian,
                    "Очень высокий уровень сигнала GSM может встречаться прямо под базовой станцией оператора, но в сочетании с новым Cell ID или сбросом с 4G/5G требует сверки по карте и базе БС.",
                    "Very strong GSM RSSI can occur directly beneath a carrier mast, but combined with a new Cell ID or 4G/5G drop it warrants cross-checking on the tower map."
                ),
                severity = Severity.LOW
            )
        }

        val operatorChanged = previousServing != null &&
            previousServing.mcc != null && previousServing.mnc != null &&
            serving.mcc != null && serving.mnc != null &&
            (previousServing.mcc != serving.mcc || previousServing.mnc != serving.mnc)
        if (operatorChanged) {
            findings += Finding(
                code = "OPERATOR_CHANGED",
                title = text(isRussian, "Изменились коды оператора (MCC/MNC)", "Operator codes (MCC/MNC) changed"),
                explanation = text(isRussian, "Смена MCC/MNC возможна при роуминге, переключении SIM или совместном использовании сетей и сама по себе не доказывает подмену станции.", "MCC/MNC changes can occur during roaming, dual-SIM switching or network sharing and do not by themselves prove spoofing."),
                severity = Severity.LOW
            )
        }

        if (previousServing != null &&
            !operatorChanged &&
            previousServing.technology.equals(serving.technology, ignoreCase = true) &&
            previousServing.areaCode != null && serving.areaCode != null &&
            previousServing.areaCode != serving.areaCode
        ) {
            findings += Finding(
                code = "AREA_CODE_CHANGED",
                title = text(isRussian, "Изменился код зоны (TAC/LAC)", "Tracking/location area (TAC/LAC) changed"),
                explanation = text(isRussian, "Смена TAC/LAC происходит при пересечении границ зоны сети или перенастройке оператора и требует сопоставления с перемещением.", "TAC/LAC changes happen when crossing network area boundaries or during carrier reconfiguration; interpret alongside movement."),
                severity = Severity.INFO
            )
        }

        if (previousServing != null &&
            (previousServing.technology != serving.technology ||
                previousServing.identity != serving.identity)
        ) {
            findings += Finding(
                code = "SERVING_CELL_CHANGED",
                title = text(isRussian, "Изменилась обслуживающая сота", "Serving cell changed"),
                explanation = text(isRussian, "Смена соты или технологии обычна при перемещении и handover. Сопоставьте время, место и последующие наблюдения; единичная смена не доказывает перехват.", "Cell or technology changes are normal during movement and handover. Compare timing, location and later observations; a single change does not prove interception."),
                severity = Severity.INFO
            )
        }

        // Compare signal steps only within the same RAT so LTE RSRP and GSM RSSI are not mixed.
        if (previousServing != null &&
            previousServing.technology.equals(serving.technology, ignoreCase = true) &&
            previousServing.signalDbm != Int.MAX_VALUE &&
            serving.signalDbm != Int.MAX_VALUE &&
            kotlin.math.abs(previousServing.signalDbm - serving.signalDbm) >= 20
        ) {
            findings += Finding(
                code = "SIGNAL_STEP",
                title = text(isRussian, "Резко изменился уровень сигнала", "Signal level changed sharply"),
                explanation = text(isRussian, "Изменение уровня на 20 dB и более в рамках одной технологии может быть связано с движением, препятствиями, handover или радиосредой. Это слабый контекстный индикатор, не доказательство подмены базовой станции.", "A change of 20 dB or more within the same radio technology may result from movement, obstacles, handover or radio conditions. This is a weak contextual indicator, not proof of a rogue base station."),
                severity = Severity.LOW
            )
        }

        if (previous.any { !it.registered } && current.none { !it.registered }) {
            findings += Finding(
                code = "NEIGHBOR_LIST_DROPPED",
                title = text(isRussian, "Список соседних сот стал недоступен", "Neighbor cell list disappeared"),
                explanation = text(isRussian, "В предыдущем снимке были соседние соты, а в текущем Android их не предоставил. Это часто связано с энергосбережением модема или прошивкой и не доказывает атаку.", "Neighbor cells were present in the previous snapshot but omitted in the current one. Modem power saving or firmware behavior commonly causes this and does not prove an attack."),
                severity = Severity.INFO
            )
        }

        // Combined behavioral anomaly (sharp positive signal jump + serving/LAC switch, or multi-neighbor wipeout on switch/2G)
        val servingSwitched = previousServing != null &&
            (previousServing.identity != serving.identity ||
                (previousServing.areaCode != null && serving.areaCode != null && previousServing.areaCode != serving.areaCode))
        val prevNeighbors = previous.count { !it.registered }
        val curNeighbors = current.count { !it.registered }
        val signalJumpDb = if (previousServing != null &&
            previousServing.technology.equals(serving.technology, ignoreCase = true) &&
            previousServing.signalDbm in -140..-30 &&
            serving.signalDbm in -140..-30
        ) serving.signalDbm - previousServing.signalDbm else 0

        if (servingSwitched && signalJumpDb >= 22) {
            findings += Finding(
                code = "SIGNAL_SPIKE_ON_SWITCH",
                title = text(
                    isRussian,
                    "Резкий скачок сигнала (+${signalJumpDb} dB) при смене БС",
                    "Sharp signal jump (+${signalJumpDb} dB) on cell switch"
                ),
                explanation = text(
                    isRussian,
                    "Обслуживающая сота сменилась с одновременным ростом уровня на +${signalJumpDb} dB. Возможен выход из экранированного помещения или близкая переносная базовая станция — сопоставьте с перемещением и картой БС.",
                    "Serving cell switched with a +${signalJumpDb} dB jump. This can happen when leaving shielded indoor areas or near a portable cell — cross-check with movement and the tower map."
                ),
                severity = Severity.MODERATE
            )
        }
        if (prevNeighbors >= 2 && curNeighbors == 0 && (servingSwitched || currentRank == 2)) {
            findings += Finding(
                code = "NEIGHBOR_ISOLATION_ANOMALY",
                title = text(
                    isRussian,
                    "Пропали все соседние соты (было $prevNeighbors → 0) при смене БС",
                    "All neighbor cells vanished ($prevNeighbors → 0) on cell change"
                ),
                explanation = text(
                    isRussian,
                    "Одновременное исчезновение списка соседних сот и смена обслуживающей станции / 2G бывает при потере покрытия или попытке удержать телефон на одной БС.",
                    "Losing all reported neighbors simultaneously with a serving-cell switch or 2G registration can occur during coverage loss or single-tower pinning."
                ),
                severity = Severity.MODERATE
            )
        }

        if (regionProfile != null) {
            val regionName = regionProfile.displayName(isRussian)
            if (currentRank == 2 && regionProfile.status2g == RadioStatus.SUNSET) {
                findings += Finding(
                    code = "UNEXPECTED_2G_IN_REGION",
                    title = text(isRussian, "2G нетипично для региона: $regionName", "2G is unexpected for region: $regionName"),
                    explanation = text(
                        isRussian,
                        "В офлайн-справочнике (${RegionRadioCatalog.CATALOG_VERSION}) сети 2G в регионе «$regionName» помечены как отключённые. Возможны роуминг, приграничная базовая станция, частная сеть или устаревший справочник; это не доказывает IMSI-catcher.",
                        "Offline catalog (${RegionRadioCatalog.CATALOG_VERSION}) marks 2G networks as sunset in $regionName. Roaming, border coverage, private networks or catalog lag can explain this; it does not prove an IMSI catcher."
                    ),
                    severity = Severity.MODERATE
                )
            }
            if (currentRank == 3 && regionProfile.status3g == RadioStatus.SUNSET) {
                findings += Finding(
                    code = "UNEXPECTED_3G_IN_REGION",
                    title = text(isRussian, "3G нетипично для региона: $regionName", "3G is unexpected for region: $regionName"),
                    explanation = text(
                        isRussian,
                        "В офлайн-справочнике (${RegionRadioCatalog.CATALOG_VERSION}) сети 3G в регионе «$regionName» помечены как отключённые. Возможны роуминг, приграничная вышка или устаревшие данные справочника.",
                        "Offline catalog (${RegionRadioCatalog.CATALOG_VERSION}) marks 3G networks as sunset in $regionName. Roaming, border coverage or catalog lag may explain this."
                    ),
                    severity = Severity.LOW
                )
            }
            val decoded = RadioChannelDecoder.decode(serving.technology, serving.channelNumber, regionProfile.ituRegion)
            if (decoded != null && decoded.band != "NR" && decoded.band !in regionProfile.commonBands) {
                findings += Finding(
                    code = "UNUSUAL_BAND_FOR_REGION",
                    title = text(
                        isRussian,
                        "Нетипичный диапазон ${decoded.band} для региона: $regionName",
                        "Unusual band ${decoded.band} for region: $regionName"
                    ),
                    explanation = text(
                        isRussian,
                        "Канал ${decoded.channelNumber} (${DiagnosticsDisplay.frequencyMhz(decoded.downlinkMhz, true)}) относится к ${decoded.band}, который редко используется в регионе «$regionName» (ITU-${regionProfile.ituRegion.number}). Учитывайте роуминг, приграничье и рефарминг частот.",
                        "Channel ${decoded.channelNumber} (${DiagnosticsDisplay.frequencyMhz(decoded.downlinkMhz, false)}) maps to ${decoded.band}, which is uncommon in $regionName (ITU-${regionProfile.ituRegion.number}). Consider roaming, border cells and spectrum refarming."
                    ),
                    severity = Severity.LOW
                )
            }
        }

        if (openCellIdNotFound) {
            findings += Finding(
                code = "OPEN_CELL_ID_NOT_FOUND",
                title = text(
                    isRussian,
                    "Сота не найдена в базе OpenCellID (сомнительная БС)",
                    "Cell not found in OpenCellID database (suspicious BS)"
                ),
                explanation = text(
                    isRussian,
                    "Обслуживающая базовая станция отсутствует в базе OpenCellID. Это фактор риска сомнительной или неподтверждённой БС — сопоставьте с 2G/скачком сигнала/картой (учитывайте также, что новые или сельские вышки оператора могут отсутствовать в краудсорсинговой базе; само по себе это не доказывает IMSI-catcher).",
                    "The serving base station was not found in OpenCellID. This is a suspicious or unverified tower risk factor — cross-check with 2G, signal jumps and the map (newly deployed or rural carrier towers can also be absent from crowdsourced databases; by itself this does not prove an IMSI catcher)."
                ),
                severity = Severity.MODERATE
            )
        }

        if (hybridUnknownSuspicious) {
            findings += Finding(
                code = "HYBRID_TOWER_UNVERIFIED",
                title = text(
                    isRussian,
                    "Сота не подтверждена в гибридной базе (Room/BeaconDB/Unwired)",
                    "Cell unverified in hybrid database (Room/BeaconDB/Unwired)"
                ),
                explanation = text(
                    isRussian,
                    "Базовая станция не найдена в локальном дампе Room и международных источниках. Это фактор сомнительной БС, требующий сопоставления с уровнем сигнала и перемещением (новые вышки оператора также могут отсутствовать).",
                    "The base station was not found in the local Room dump or international lookup sources. This is a suspicious tower factor to cross-check with signal and movement (newly deployed carrier towers can also be absent)."
                ),
                severity = Severity.MODERATE
            )
        }

        if (blacklistedServingCell) {
            findings += Finding(
                code = "BLACKLISTED_SERVING_CELL",
                title = text(
                    isRussian,
                    "Обслуживающая БС находится в чёрном списке (ЧС)",
                    "Serving cell is in the Blacklist"
                ),
                explanation = text(
                    isRussian,
                    "Текущая обслуживающая базовая станция ранее была добавлена в локальный чёрный список по правилам аномалий или вручную. Android не позволяет приложению разорвать радиоканал модема — при необходимости включите Авиарежим или переместитесь; если это легитимная вышка оператора, отметьте её как «Доверенная».",
                    "Your current serving tower is in the local Blacklist (added by anomaly rules or manually). Android does not allow an app to drop modem RF attachment — switch to Airplane mode or move if needed, or mark it Trusted if it is a legitimate carrier mast."
                ),
                severity = Severity.MODERATE
            )
        }

        if (blacklistedNeighborCount > 0) {
            findings += Finding(
                code = "BLACKLISTED_NEIGHBOR_CELLS",
                title = text(
                    isRussian,
                    "Среди соседних сот есть БС из чёрного списка ($blacklistedNeighborCount)",
                    "Blacklisted tower(s) detected among neighbors ($blacklistedNeighborCount)"
                ),
                explanation = text(
                    isRussian,
                    "В окружении обнаружено $blacklistedNeighborCount соседних базовых станций из вашего ЧС. Проверьте список сот и карту БС.",
                    "$blacklistedNeighborCount neighbor base station(s) match your local Blacklist. Review the cell list and tower map."
                ),
                severity = Severity.MODERATE
            )
        }

        if (unverifiedNeighborCount > 0) {
            findings += Finding(
                code = "UNVERIFIED_NEIGHBOR_CELLS",
                title = text(
                    isRussian,
                    "Соседние БС не найдены в базах провайдеров ($unverifiedNeighborCount)",
                    "Neighbor towers not found in provider databases ($unverifiedNeighborCount)"
                ),
                explanation = text(
                    isRussian,
                    "Автоматическая проверка не нашла $unverifiedNeighborCount соседних сот в выбранных базах (Room / BeaconDB / OpenCellID / Unwired Labs). Это контекстный фактор риска; новые вышки оператора также могут отсутствовать.",
                    "Automatic verification did not find $unverifiedNeighborCount neighbor tower(s) in the enabled databases (Room / BeaconDB / OpenCellID / Unwired Labs). Treat as a contextual risk factor; new carrier towers can also be absent."
                ),
                severity = Severity.LOW
            )
        }

        if (findings.isEmpty()) {
            findings += Finding(
                code = "NO_SIMPLE_ANOMALY",
                title = text(isRussian, "Простые индикаторы не сработали", "No basic indicators triggered"),
                explanation = text(isRussian, "Это не подтверждает безопасность сети: обычное приложение не имеет полного доступа к диагностике модема и не может гарантированно обнаруживать IMSI-catcher.", "This does not establish that the network is safe: an ordinary app lacks full modem diagnostics and cannot guarantee IMSI-catcher detection."),
                severity = Severity.INFO
            )
        }
        return findings
    }
}
