package dev.sentinel.android

/**
 * Pure-Kotlin case-insensitive text search across all Sentinel menus (Overview, Audio, Network,
 * Journal, Settings). Matches card titles, localized plain-language help descriptions, domain
 * keywords, and optional live card text (such as tile summaries or journal entries).
 */
data class CrossTabSearchHit(
    val tab: ReorderableTab,
    val cardId: String
)

object TabSearchEngine {
    private val extraCardKeywords: Map<String, String> = mapOf(
        "traffic_light" to "светофор приватность статус риск внимание спокойно обзор traffic light risk calm",
        "spectrum" to "спектр микрофон водопад спектрограмма эквалайзер ультразвук вч 17.5 dbfs spectrum mic waterfall equalizer ultrasonic",
        "acoustic" to "спектр микрофон водопад спектрограмма эквалайзер ультразвук вч 17.5 dbfs маскировка acoustic waterfall equalizer ultrasonic",
        "masking" to "маскировка белый шум розовый шум динамик заглушка музыка перебивать masking white pink noise jammer",
        "trigger" to "триггер лай собака всплеск пик порог автозапуск trigger bark burst peak threshold",
        "room_check" to "проверка комнаты тест эхо калибровка фон микрофон room check acoustic calibration",
        "map" to "карта бс вышки соты фокус последняя чс тайлы gps триангуляция map towers cell focus tiles",
        "tiles" to "плитки инструменты статусы аудит гигиена камера датчики tiles status tools",
        "cellular" to "сотовая сеть бс вышка симка sim lte 5g 2g imsi шифрование opencellid beacondb чс cellular tower cipher",
        "nearby_devices" to "устройства рядом телефоны смартфоны роутер wifi bluetooth ble уязвимость nearby phones routers exposure",
        "network" to "сеть dns vpn ip шлюз утечка трафик инспектор network dns vpn leak",
        "wireless" to "wifi вайфай bluetooth блютуз аудит точки доступа трекеры airtag wireless audit",
        "radio" to "радио периметр встреча эфир магнитометр мктл радар датчик radio perimeter meeting magnetometer"
    )

    fun tokenize(query: String): List<String> =
        query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

    fun searchableTextForCard(
        tab: ReorderableTab,
        cardId: String,
        extraText: String = ""
    ): String {
        val helpRu = SentinelHelpCatalog.get(cardId, isRussian = true)
        val helpEn = SentinelHelpCatalog.get(cardId, isRussian = false)
        val settingsKeywords = SettingsSearchCatalog.entries
            .firstOrNull { it.cardId == cardId }
            ?.keywords
            .orEmpty()
        val tabKeywords = extraCardKeywords[cardId].orEmpty()
        return buildString {
            append(CardOrderConfig.cardTitle(tab, cardId, true)).append(' ')
            append(CardOrderConfig.cardTitle(tab, cardId, false)).append(' ')
            append(helpRu.title).append(' ')
            append(helpRu.whatItIs).append(' ')
            append(helpRu.whyNeeded).append(' ')
            append(helpRu.howToUse).append(' ')
            append(helpEn.title).append(' ')
            append(helpEn.whatItIs).append(' ')
            append(settingsKeywords).append(' ')
            append(tabKeywords).append(' ')
            if (extraText.isNotBlank()) {
                append(extraText)
            }
        }.lowercase()
    }

    fun matchesCard(
        tab: ReorderableTab,
        cardId: String,
        query: String,
        extraText: String = ""
    ): Boolean {
        val terms = tokenize(query)
        if (terms.isEmpty()) return true
        val hay = searchableTextForCard(tab, cardId, extraText)
        return terms.all { hay.contains(it) }
    }

    fun matchesText(query: String, vararg fields: String?): Boolean {
        val terms = tokenize(query)
        if (terms.isEmpty()) return true
        val hay = buildString {
            for (field in fields) {
                if (!field.isNullOrBlank()) {
                    append(field).append(' ')
                }
            }
        }.lowercase()
        return terms.all { hay.contains(it) }
    }

    fun matchesJournalEvent(
        category: String,
        message: String,
        query: String
    ): Boolean {
        val terms = tokenize(query)
        if (terms.isEmpty()) return true
        val categoryLabels = JournalCategoryFilter.entries
            .filter { it != JournalCategoryFilter.ALL && it.matchesCategory(category) }
            .joinToString(" ") { "${it.label(true)} ${it.label(false)}" }
        return matchesText(query, category, categoryLabels, message)
    }

    fun searchOtherTabs(
        query: String,
        currentTab: ReorderableTab,
        config: CardOrderConfig,
        visibleByTab: Map<ReorderableTab, Collection<String>>,
        maxResults: Int = 6
    ): List<CrossTabSearchHit> {
        val terms = tokenize(query)
        if (terms.isEmpty()) return emptyList()
        val hits = ArrayList<CrossTabSearchHit>(maxResults)
        for (tab in ReorderableTab.entries) {
            if (tab == currentTab) continue
            val visible = visibleByTab[tab] ?: config.forTab(tab)
            for (cardId in visible) {
                if (matchesCard(tab, cardId, query)) {
                    hits += CrossTabSearchHit(tab, cardId)
                    if (hits.size >= maxResults) return hits
                }
            }
        }
        return hits
    }
}
