package dev.sentinel.android

enum class ReorderableTab(val prefKey: String) {
    OVERVIEW("overview"),
    AUDIO("audio"),
    NETWORK("network"),
    SETTINGS("settings");

    fun label(isRussian: Boolean): String = when (this) {
        OVERVIEW -> if (isRussian) "Обзор" else "Overview"
        AUDIO -> if (isRussian) "Звук" else "Audio"
        NETWORK -> if (isRussian) "Сеть" else "Network"
        SETTINGS -> if (isRussian) "Настройки" else "Settings"
    }

    fun defaultCardIds(): List<String> = when (this) {
        OVERVIEW -> listOf("traffic_light", "spectrum", "map", "tiles")
        AUDIO -> listOf("acoustic", "masking", "room_check")
        NETWORK -> listOf("map", "cellular", "nearby_devices", "network", "wireless", "radio")
        SETTINGS -> listOf(
            "app_profiles",
            "appearance",
            "discreet_mode",
            "monitoring",
            "trigger_us",
            "trigger_peak",
            "trigger",
            "api_keys",
            "cell_blacklist",
            "offline_storage",
            "modules",
            "card_order",
            "profile",
            "hygiene",
            "app_audit",
            "journal_prefs",
            "privacy",
            "reset_all"
        )
    }
}

data class CardOrderConfig(
    val orders: Map<ReorderableTab, List<String>> = defaultOrders(),
    val showInlineReorderButtons: Boolean = false,
    val collapsedCards: Set<String> = emptySet()
) {
    fun isCollapsed(tab: ReorderableTab, cardId: String): Boolean =
        collapseKey(tab, cardId) in collapsedCards

    fun toggleCollapsed(tab: ReorderableTab, cardId: String): CardOrderConfig {
        val key = collapseKey(tab, cardId)
        val next = if (key in collapsedCards) collapsedCards - key else collapsedCards + key
        return copy(collapsedCards = next)
    }

    fun setCollapsed(tab: ReorderableTab, cardId: String, collapsed: Boolean): CardOrderConfig {
        val key = collapseKey(tab, cardId)
        val currentlyCollapsed = key in collapsedCards
        if (currentlyCollapsed == collapsed) return this
        val next = if (collapsed) collapsedCards + key else collapsedCards - key
        return copy(collapsedCards = next)
    }

    fun collapseAll(tab: ReorderableTab, cardIds: Collection<String> = forTab(tab)): CardOrderConfig {
        if (cardIds.isEmpty()) return this
        val additions = cardIds.map { collapseKey(tab, it) }
        return copy(collapsedCards = collapsedCards + additions)
    }

    fun expandAll(tab: ReorderableTab): CardOrderConfig {
        val prefix = "${tab.prefKey}:"
        val next = collapsedCards.filterNot { it.startsWith(prefix) }.toSet()
        return if (next.size == collapsedCards.size) this else copy(collapsedCards = next)
    }

    fun expandAllTabs(): CardOrderConfig =
        if (collapsedCards.isEmpty()) this else copy(collapsedCards = emptySet())

    fun forTab(tab: ReorderableTab): List<String> {
        val raw = orders[tab]
        if (raw == null) return tab.defaultCardIds()
        return if (tab == ReorderableTab.SETTINGS) {
            normalize(tab, raw)
        } else {
            val allowed = tab.defaultCardIds().toSet() + CROSS_TAB_MOVABLE_IDS
            raw.asSequence().map { it.trim() }.filter { it in allowed }.distinct().toList()
        }
    }

    fun moveUp(tab: ReorderableTab, cardId: String): CardOrderConfig {
        val list = forTab(tab).toMutableList()
        val idx = list.indexOf(cardId)
        if (idx <= 0) return this
        val tmp = list[idx - 1]
        list[idx - 1] = list[idx]
        list[idx] = tmp
        return copy(orders = orders + (tab to list))
    }

    fun moveDown(tab: ReorderableTab, cardId: String): CardOrderConfig {
        val list = forTab(tab).toMutableList()
        val idx = list.indexOf(cardId)
        if (idx < 0 || idx >= list.lastIndex) return this
        val tmp = list[idx + 1]
        list[idx + 1] = list[idx]
        list[idx] = tmp
        return copy(orders = orders + (tab to list))
    }

    fun movableTargetsFor(fromTab: ReorderableTab, cardId: String): List<ReorderableTab> {
        if (fromTab !in CROSS_TAB_POOL || cardId !in CROSS_TAB_MOVABLE_IDS) return emptyList()
        return CROSS_TAB_POOL.filter { dest ->
            dest != fromTab && cardId !in forTab(dest)
        }
    }

    fun moveToTab(fromTab: ReorderableTab, toTab: ReorderableTab, cardId: String): CardOrderConfig {
        if (fromTab == toTab || fromTab !in CROSS_TAB_POOL || toTab !in CROSS_TAB_POOL) return this
        if (cardId !in CROSS_TAB_MOVABLE_IDS) return this
        val src = forTab(fromTab).toMutableList()
        if (!src.remove(cardId)) return this
        val dst = forTab(toTab).toMutableList()
        if (cardId !in dst) dst.add(cardId)
        val fromKey = collapseKey(fromTab, cardId)
        val nextCollapsed = if (fromKey in collapsedCards) {
            collapsedCards - fromKey + collapseKey(toTab, cardId)
        } else {
            collapsedCards
        }
        return copy(
            orders = orders + (fromTab to src) + (toTab to dst),
            collapsedCards = nextCollapsed
        )
    }

    fun resetTab(tab: ReorderableTab): CardOrderConfig {
        val prefix = "${tab.prefKey}:"
        val nextCollapsed = collapsedCards.filterNot { it.startsWith(prefix) }.toSet()
        if (tab !in CROSS_TAB_POOL) {
            return copy(
                orders = orders + (tab to tab.defaultCardIds()),
                collapsedCards = nextCollapsed
            )
        }
        val restored = tab.defaultCardIds()
        val restoredSet = restored.toSet()
        val nextOrders = orders.toMutableMap()
        for (other in CROSS_TAB_POOL) {
            if (other == tab) continue
            val otherDefaults = other.defaultCardIds().toSet()
            nextOrders[other] = forTab(other).filter { id -> id !in restoredSet || id in otherDefaults }
        }
        nextOrders[tab] = restored
        return copy(
            orders = normalizeAll(nextOrders),
            collapsedCards = nextCollapsed
        )
    }

    fun resetAll(): CardOrderConfig = Defaults

    companion object {
        fun collapseKey(tab: ReorderableTab, cardId: String): String = "${tab.prefKey}:$cardId"

        fun normalizeCollapsed(raw: Iterable<String>): Set<String> {
            val validTabs = ReorderableTab.entries.map { it.prefKey }.toSet()
            return raw.asSequence()
                .map { it.trim() }
                .filter { entry ->
                    val sep = entry.indexOf(':')
                    sep > 0 && sep < entry.lastIndex && entry.substring(0, sep) in validTabs
                }
                .toSet()
        }

        val CROSS_TAB_POOL: List<ReorderableTab> = listOf(
            ReorderableTab.OVERVIEW,
            ReorderableTab.AUDIO,
            ReorderableTab.NETWORK
        )

        val CROSS_TAB_MOVABLE_IDS: Set<String> = setOf(
            "acoustic",
            "masking",
            "room_check",
            "map",
            "cellular",
            "nearby_devices",
            "network",
            "wireless",
            "radio"
        )

        fun defaultOrders(): Map<ReorderableTab, List<String>> =
            ReorderableTab.entries.associateWith { it.defaultCardIds() }

        val Defaults = CardOrderConfig(
            orders = defaultOrders(),
            showInlineReorderButtons = false
        )

        fun normalize(tab: ReorderableTab, saved: List<String>): List<String> {
            val defaults = tab.defaultCardIds()
            val allowed = defaults.toSet()
            val out = LinkedHashSet<String>(defaults.size)
            for (raw in saved) {
                val id = raw.trim()
                if (id in allowed) out.add(id)
            }
            for (id in defaults) {
                out.add(id)
            }
            return out.toList()
        }

        fun normalizeAll(rawOrders: Map<ReorderableTab, List<String>?>): Map<ReorderableTab, List<String>> {
            val out = LinkedHashMap<ReorderableTab, MutableList<String>>()
            for (tab in ReorderableTab.entries) {
                if (tab == ReorderableTab.SETTINGS) {
                    out[tab] = normalize(tab, rawOrders[tab].orEmpty()).toMutableList()
                } else {
                    val allowed = tab.defaultCardIds().toSet() + CROSS_TAB_MOVABLE_IDS
                    val raw = rawOrders[tab]
                    val cleaned = if (raw == null) {
                        tab.defaultCardIds().toMutableList()
                    } else {
                        raw.asSequence().map { it.trim() }.filter { it in allowed }.distinct().toMutableList()
                    }
                    out[tab] = cleaned
                }
            }
            // Guarantee every default card across OVERVIEW/AUDIO/NETWORK is present in at least one tab
            val presentInPool = CROSS_TAB_POOL.flatMap { out[it].orEmpty() }.toSet()
            for (tab in CROSS_TAB_POOL) {
                val list = out.getValue(tab)
                for (defaultId in tab.defaultCardIds()) {
                    val mustExistInHome = defaultId !in CROSS_TAB_MOVABLE_IDS
                    if (mustExistInHome && defaultId !in list) {
                        list.add(defaultId)
                    } else if (!mustExistInHome && defaultId !in presentInPool && defaultId !in list) {
                        list.add(defaultId)
                    }
                }
            }
            return out.mapValues { it.value.toList() }
        }

        fun cardTitle(tab: ReorderableTab, cardId: String, isRussian: Boolean): String = when (tab to cardId) {
            ReorderableTab.OVERVIEW to "traffic_light" -> if (isRussian) "Светофор приватности" else "Privacy traffic light"
            ReorderableTab.OVERVIEW to "spectrum" -> if (isRussian) "Спектр и микрофон" else "Spectrum & microphone"
            ReorderableTab.OVERVIEW to "map" -> if (isRussian) "Карта и базовые станции" else "Map & base stations"
            ReorderableTab.OVERVIEW to "tiles" -> if (isRussian) "Плитки инструментов" else "Tools & status tiles"
            else -> cardTitleById(cardId, isRussian)
        }

        private fun cardTitleById(cardId: String, isRussian: Boolean): String = when (cardId) {
            "traffic_light" -> if (isRussian) "Светофор приватности" else "Privacy traffic light"
            "spectrum" -> if (isRussian) "Спектр и микрофон" else "Spectrum & microphone"
            "tiles" -> if (isRussian) "Плитки инструментов" else "Tools & status tiles"

            "acoustic" -> if (isRussian) "Спектр и ВЧ/УЗ анализ" else "Spectrum & HF/US analysis"
            "masking" -> if (isRussian) "Акустическая маскировка" else "Acoustic masking"
            "trigger" -> if (isRussian) "Триггер: лай собаки / всплески" else "Trigger: dog bark / bursts"
            "room_check" -> if (isRussian) "Проверка комнаты" else "Room check"

            "map" -> if (isRussian) "Карта и базовые станции" else "Map & base stations"
            "cellular" -> if (isRussian) "Безопасность сотовой сети" else "Cellular security"
            "nearby_devices" -> if (isRussian) "Устройства и телефоны рядом" else "Nearby phones & devices"
            "network" -> if (isRussian) "Сеть, DNS и VPN-инспектор" else "Network, DNS & VPN inspector"
            "wireless" -> if (isRussian) "Аудит Wi-Fi / Bluetooth" else "Wi-Fi / Bluetooth audit"
            "radio" -> if (isRussian) "Радио-периметр (встреча)" else "Radio perimeter (meeting)"

            "app_profiles" -> if (isRussian) "Профили среды (Улица / Дом / Офис)" else "Environment profiles (Outdoor / Home / Office)"
            "appearance" -> if (isRussian) "Оформление и темы" else "Appearance & themes"
            "discreet_mode" -> if (isRussian) "Маскировка уведомлений и ярлыка" else "Discreet notifications & app alias"
            "monitoring" -> if (isRussian) "Фоновый мониторинг и уведомления" else "Background monitoring & alerts"
            "trigger_us" -> if (isRussian) "Триггер: прослушка / УЗ-маяк" else "Trigger: surveillance / US beacon"
            "trigger_peak" -> if (isRussian) "Триггер: пик шума / голоса" else "Trigger: noise / voice peak"
            "api_keys" -> if (isRussian) "API-ключи (AES-256-GCM)" else "API keys (AES-256-GCM)"
            "cell_blacklist" -> if (isRussian) "Проверка БС и Чёрный список (ЧС)" else "Cell verification & Blacklist"
            "offline_storage" -> if (isRussian) "Офлайн-карты, базы БС и триангуляция" else "Offline maps, cell DB & triangulation"
            "modules" -> if (isRussian) "Модули и регион радиочастот" else "Modules & radio region"
            "card_order" -> if (isRussian) "Порядок карточек в меню" else "Card order in menus"
            "profile" -> if (isRussian) "Профиль устройства" else "Device profile"
            "hygiene" -> if (isRussian) "Гигиена устройства и камера" else "Device hygiene & camera"
            "app_audit" -> if (isRussian) "Аудит прав приложений" else "App permission audit"
            "journal_prefs" -> if (isRussian) "Настройки журнала и фильтров" else "Journal & filter settings"
            "privacy" -> if (isRussian) "Приватность, PIN и лимиты" else "Privacy, PIN & quotas"
            "reset_all" -> if (isRussian) "Общий сброс настроек" else "Reset all settings"
            else -> cardId
        }
    }
}
