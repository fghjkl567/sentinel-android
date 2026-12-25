package dev.sentinel.android

/**
 * Clean 2-group, 6-category Material 3 Settings information architecture + pure-Kotlin search.
 * Eliminates flat clutter while ensuring every Settings card belongs to exactly one logical section.
 */
enum class SettingsGroup {
    PROTECTION,
    INTERFACE_AND_SYSTEM;

    fun label(isRussian: Boolean): String = when (this) {
        PROTECTION -> if (isRussian) "ЗАЩИТА И МОНИТОРИНГ" else "PROTECTION & MONITORING"
        INTERFACE_AND_SYSTEM -> if (isRussian) "ИНТЕРФЕЙС И СИСТЕМА" else "INTERFACE & SYSTEM"
    }
}

enum class SettingsCategory(
    val group: SettingsGroup,
    val cardIds: List<String>
) {
    PROFILES_AND_AUTO(
        group = SettingsGroup.PROTECTION,
        cardIds = listOf("app_profiles")
    ),
    MONITORING_AND_TRIGGERS(
        group = SettingsGroup.PROTECTION,
        cardIds = listOf("monitoring", "trigger_us", "trigger_peak", "trigger")
    ),
    CELL_MAPS_AND_KEYS(
        group = SettingsGroup.PROTECTION,
        cardIds = listOf("cell_blacklist", "offline_storage", "api_keys")
    ),
    SECURITY_AND_ACCESS(
        group = SettingsGroup.PROTECTION,
        cardIds = listOf("privacy", "discreet_mode", "hygiene", "app_audit")
    ),
    APPEARANCE_AND_LAYOUT(
        group = SettingsGroup.INTERFACE_AND_SYSTEM,
        cardIds = listOf("appearance", "card_order", "journal_prefs")
    ),
    MODULES_AND_SYSTEM(
        group = SettingsGroup.INTERFACE_AND_SYSTEM,
        cardIds = listOf("modules", "profile", "reset_all")
    );

    fun title(isRussian: Boolean): String = when (this) {
        PROFILES_AND_AUTO -> if (isRussian) "Профили и автозащита" else "Profiles & auto-defense"
        MONITORING_AND_TRIGGERS -> if (isRussian) "Мониторинг и триггеры" else "Monitoring & triggers"
        CELL_MAPS_AND_KEYS -> if (isRussian) "Сотовая сеть, карты и ключи" else "Cellular, maps & API keys"
        SECURITY_AND_ACCESS -> if (isRussian) "Безопасность, доступ и датчики" else "Security, access & sensors"
        APPEARANCE_AND_LAYOUT -> if (isRussian) "Оформление, раскладка и журнал" else "Appearance, layout & journal"
        MODULES_AND_SYSTEM -> if (isRussian) "Модули, устройство и сброс" else "Modules, device & reset"
    }

    fun subtitle(isRussian: Boolean): String = when (this) {
        PROFILES_AND_AUTO -> if (isRussian) "Авто-профиль, калибровка фона среды, готовые и свои пресеты" else "Auto profile, ambient calibration, built-in & custom presets"
        MONITORING_AND_TRIGGERS -> if (isRussian) "Фон, фильтр уведомлений, УЗ-маяк, пик шума и лай собак" else "Background monitor, OS filter, US, peak & dog bark triggers"
        CELL_MAPS_AND_KEYS -> if (isRussian) "Проверка БС и ЧС, фокус карты, офлайн-базы, ключи и .skeys" else "BS verification & blacklist, map focus, offline cache, keys & .skeys"
        SECURITY_AND_ACCESS -> if (isRussian) "PIN / Duress / Guest, маскировка, USB / Anti-Tamper, аудит прав" else "PIN / Duress / Guest, discreet mode, USB / Anti-Tamper, app audit"
        APPEARANCE_AND_LAYOUT -> if (isRussian) "Темы и палитры, стиль шапки «Обзора», порядок ⇄, фильтры журнала" else "Themes, Overview header style, cross-tab card order, journal filters"
        MODULES_AND_SYSTEM -> if (isRussian) "Включение модулей, регион частот, профиль железа, общий сброс" else "Module toggles, radio region, device profile, factory reset"
    }

    companion object {
        fun forCardId(cardId: String?): SettingsCategory? =
            if (cardId == null) null else entries.firstOrNull { cardId in it.cardIds }

        fun inGroup(group: SettingsGroup): List<SettingsCategory> =
            entries.filter { it.group == group }
    }
}

data class SettingsSearchEntry(
    val cardId: String,
    val category: SettingsCategory,
    val keywords: String
) {
    fun title(isRussian: Boolean): String =
        CardOrderConfig.cardTitle(ReorderableTab.SETTINGS, cardId, isRussian)
}

object SettingsSearchCatalog {
    val entries: List<SettingsSearchEntry> = listOf(
        SettingsSearchEntry("app_profiles", SettingsCategory.PROFILES_AND_AUTO, "автопрофиль авто профиль калибровка фон среда улица дом офис щит auto profile ambient calibration shield"),
        SettingsSearchEntry("monitoring", SettingsCategory.MONITORING_AND_TRIGGERS, "мониторинг фон уведомления шторка фильтр эхо тайлы старт background monitor notification filter grace"),
        SettingsSearchEntry("trigger_us", SettingsCategory.MONITORING_AND_TRIGGERS, "триггер прослушка ультразвук маяк шум музыка авиарежим ultrasonic beacon trigger masking"),
        SettingsSearchEntry("trigger_peak", SettingsCategory.MONITORING_AND_TRIGGERS, "триггер пик шум голос порог dbfs spectrum peak threshold"),
        SettingsSearchEntry("trigger", SettingsCategory.MONITORING_AND_TRIGGERS, "триггер лай собака всплеск отпугиватель вч свип импульс trigger bark dog burst deterrent hf sweep"),
        SettingsSearchEntry("cell_blacklist", SettingsCategory.CELL_MAPS_AND_KEYS, "соты бс вышка чс черный список opencellid beacondb cell tower blacklist"),
        SettingsSearchEntry("offline_storage", SettingsCategory.CELL_MAPS_AND_KEYS, "карта фокус последняя бс офлайн тайлы mbtiles gps триангуляция map focus offline cache"),
        SettingsSearchEntry("api_keys", SettingsCategory.CELL_MAPS_AND_KEYS, "ключи api opencellid unwired skeys бэкап резервная копия backup"),
        SettingsSearchEntry("privacy", SettingsCategory.SECURITY_AND_ACCESS, "приватность пин pin duress guest гостевой квоты лимиты автоблокировка экстренный"),
        SettingsSearchEntry("discreet_mode", SettingsCategory.SECURITY_AND_ACCESS, "маскировка скрытный ярлык иконка уведомления экран блокировки discreet stealth icon"),
        SettingsSearchEntry("hygiene", SettingsCategory.SECURITY_AND_ACCESS, "гигиена usb juice jacking стол anti-tamper камера микрофон bluetooth"),
        SettingsSearchEntry("app_audit", SettingsCategory.SECURITY_AND_ACCESS, "аудит права разрешения шпион приложения доверенные app permission audit"),
        SettingsSearchEntry("appearance", SettingsCategory.APPEARANCE_AND_LAYOUT, "оформление тема палитра амолед кобальт шапка обзор спойлер подробный theme palette header"),
        SettingsSearchEntry("card_order", SettingsCategory.APPEARANCE_AND_LAYOUT, "порядок карточки плитки перенос вкладки меню layout reorder move tab"),
        SettingsSearchEntry("journal_prefs", SettingsCategory.APPEARANCE_AND_LAYOUT, "журнал фильтры тип период скрыть очистить лимит записей journal filter window"),
        SettingsSearchEntry("modules", SettingsCategory.MODULES_AND_SYSTEM, "модули включить отключить регион частот modules toggle region"),
        SettingsSearchEntry("profile", SettingsCategory.MODULES_AND_SYSTEM, "профиль устройство железо микрофон android sdk device profile"),
        SettingsSearchEntry("reset_all", SettingsCategory.MODULES_AND_SYSTEM, "сброс сбросить все настройки default reset")
    )

    fun search(query: String, isRussian: Boolean, allowedCardIds: Set<String>? = null): List<SettingsSearchEntry> {
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        return entries.filter { item ->
            if (allowedCardIds != null && item.cardId !in allowedCardIds) return@filter false
            val helpRu = SentinelHelpCatalog.get(item.cardId, isRussian = true)
            val helpEn = SentinelHelpCatalog.get(item.cardId, isRussian = false)
            val hay = buildString {
                append(item.title(true)).append(' ')
                append(item.title(false)).append(' ')
                append(item.category.title(true)).append(' ')
                append(item.category.title(false)).append(' ')
                append(item.keywords).append(' ')
                append(helpRu.whatItIs).append(' ')
                append(helpRu.whyNeeded).append(' ')
                append(helpEn.whatItIs)
            }.lowercase()
            terms.all { hay.contains(it) }
        }
    }
}
