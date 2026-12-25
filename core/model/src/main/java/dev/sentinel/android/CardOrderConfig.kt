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
        AUDIO -> listOf("acoustic", "masking", "trigger", "room_check")
        NETWORK -> listOf("map", "cellular", "nearby_devices", "network", "wireless", "radio")
        SETTINGS -> listOf(
            "app_profiles",
            "appearance",
            "discreet_mode",
            "monitoring",
            "trigger_us",
            "trigger_peak",
            "api_keys",
            "cell_blacklist",
            "offline_storage",
            "modules",
            "card_order",
            "profile",
            "hygiene",
            "app_audit",
            "privacy",
            "reset_all"
        )
    }
}

data class CardOrderConfig(
    val orders: Map<ReorderableTab, List<String>> = defaultOrders(),
    val showInlineReorderButtons: Boolean = false
) {
    fun forTab(tab: ReorderableTab): List<String> = normalize(tab, orders[tab].orEmpty())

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

    fun resetTab(tab: ReorderableTab): CardOrderConfig =
        copy(orders = orders + (tab to tab.defaultCardIds()))

    fun resetAll(): CardOrderConfig = Defaults

    companion object {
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

        fun cardTitle(tab: ReorderableTab, cardId: String, isRussian: Boolean): String = when (tab to cardId) {
            ReorderableTab.OVERVIEW to "traffic_light" -> if (isRussian) "Светофор приватности" else "Privacy traffic light"
            ReorderableTab.OVERVIEW to "spectrum" -> if (isRussian) "Спектр и микрофон" else "Spectrum & microphone"
            ReorderableTab.OVERVIEW to "map" -> if (isRussian) "Карта и базовые станции" else "Map & base stations"
            ReorderableTab.OVERVIEW to "tiles" -> if (isRussian) "Плитки инструментов" else "Tools & status tiles"

            ReorderableTab.AUDIO to "acoustic" -> if (isRussian) "Спектр и ВЧ/УЗ анализ" else "Spectrum & HF/US analysis"
            ReorderableTab.AUDIO to "masking" -> if (isRussian) "Акустическая маскировка" else "Acoustic masking"
            ReorderableTab.AUDIO to "trigger" -> if (isRussian) "Триггер лая / всплесков" else "Bark / burst trigger"
            ReorderableTab.AUDIO to "room_check" -> if (isRussian) "Проверка комнаты" else "Room check"

            ReorderableTab.NETWORK to "map" -> if (isRussian) "Карта и базовые станции" else "Map & base stations"
            ReorderableTab.NETWORK to "cellular" -> if (isRussian) "Безопасность сотовой сети" else "Cellular security"
            ReorderableTab.NETWORK to "nearby_devices" -> if (isRussian) "Устройства и телефоны рядом" else "Nearby phones & devices"
            ReorderableTab.NETWORK to "network" -> if (isRussian) "Сеть, DNS и VPN-инспектор" else "Network, DNS & VPN inspector"
            ReorderableTab.NETWORK to "wireless" -> if (isRussian) "Аудит Wi-Fi / Bluetooth" else "Wi-Fi / Bluetooth audit"
            ReorderableTab.NETWORK to "radio" -> if (isRussian) "Радио-периметр (встреча)" else "Radio perimeter (meeting)"

            ReorderableTab.SETTINGS to "app_profiles" -> if (isRussian) "Профили среды (Улица / Дом / Офис)" else "Environment profiles (Outdoor / Home / Office)"
            ReorderableTab.SETTINGS to "appearance" -> if (isRussian) "Оформление и темы" else "Appearance & themes"
            ReorderableTab.SETTINGS to "discreet_mode" -> if (isRussian) "Маскировка уведомлений и ярлыка" else "Discreet notifications & app alias"
            ReorderableTab.SETTINGS to "monitoring" -> if (isRussian) "Фоновый мониторинг и уведомления" else "Background monitoring & alerts"
            ReorderableTab.SETTINGS to "trigger_us" -> if (isRussian) "Триггер: прослушка / УЗ-маяк" else "Trigger: surveillance / US beacon"
            ReorderableTab.SETTINGS to "trigger_peak" -> if (isRussian) "Триггер: пик шума / голоса" else "Trigger: noise / voice peak"
            ReorderableTab.SETTINGS to "api_keys" -> if (isRussian) "API-ключи (AES-256-GCM)" else "API keys (AES-256-GCM)"
            ReorderableTab.SETTINGS to "cell_blacklist" -> if (isRussian) "Проверка БС и Чёрный список (ЧС)" else "Cell verification & Blacklist"
            ReorderableTab.SETTINGS to "offline_storage" -> if (isRussian) "Офлайн-карты, базы БС и триангуляция" else "Offline maps, cell DB & triangulation"
            ReorderableTab.SETTINGS to "modules" -> if (isRussian) "Модули и регион радиочастот" else "Modules & radio region"
            ReorderableTab.SETTINGS to "card_order" -> if (isRussian) "Порядок карточек в меню" else "Card order in menus"
            ReorderableTab.SETTINGS to "profile" -> if (isRussian) "Профиль устройства" else "Device profile"
            ReorderableTab.SETTINGS to "hygiene" -> if (isRussian) "Гигиена устройства и камера" else "Device hygiene & camera"
            ReorderableTab.SETTINGS to "app_audit" -> if (isRussian) "Аудит прав приложений" else "App permission audit"
            ReorderableTab.SETTINGS to "privacy" -> if (isRussian) "Приватность, PIN и лимиты" else "Privacy, PIN & quotas"
            ReorderableTab.SETTINGS to "reset_all" -> if (isRussian) "Общий сброс настроек" else "Reset all settings"
            else -> cardId
        }
    }
}
