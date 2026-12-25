package dev.sentinel.android

/**
 * Two-level Material 3 Settings hierarchy (Categories -> Category Detail) to keep
 * Settings clean and scannable while preserving card order customization and optional flat mode.
 */
enum class SettingsCategory(val cardIds: List<String>) {
    APPEARANCE_AND_DISCREET(listOf("app_profiles", "appearance", "discreet_mode", "card_order")),
    MONITORING_AND_TRIGGERS(listOf("monitoring", "trigger_us", "trigger_peak")),
    CELL_MAPS_AND_OFFLINE(listOf("cell_blacklist", "offline_storage", "api_keys")),
    MODULES_AND_DEVICE(listOf("modules", "profile", "hygiene", "app_audit")),
    PRIVACY_AND_RESET(listOf("privacy", "reset_all"));

    fun title(isRussian: Boolean): String = when (this) {
        APPEARANCE_AND_DISCREET -> if (isRussian) "Оформление, маскировка и порядок" else "Appearance, discreet mode & layout"
        MONITORING_AND_TRIGGERS -> if (isRussian) "Фоновый мониторинг и триггеры" else "Background monitor & triggers"
        CELL_MAPS_AND_OFFLINE -> if (isRussian) "Сотовая сеть, ЧС БС, карты и офлайн-базы" else "Cellular, Blacklist, offline maps & keys"
        MODULES_AND_DEVICE -> if (isRussian) "Модули, датчики и гигиена устройства" else "Modules, sensors & device hygiene"
        PRIVACY_AND_RESET -> if (isRussian) "Приватность, PIN, Duress и сброс" else "Privacy, PIN, Duress & reset"
    }

    fun subtitle(isRussian: Boolean): String = when (this) {
        APPEARANCE_AND_DISCREET -> if (isRussian) "Темы, палитры, скрытые уведомления и ярлык, порядок карточек" else "Themes, palettes, discreet notifications/icon, card order"
        MONITORING_AND_TRIGGERS -> if (isRussian) "Старт, шторка, триггеры УЗ/шума, реакции и паузы" else "Startup, shade shortcuts, US/peak triggers & reactions"
        CELL_MAPS_AND_OFFLINE -> if (isRussian) "Автопроверка БС, правила ЧС, офлайн-карты, триангуляция, API-ключи" else "Per-BS checks, Blacklist rules, offline maps, triangulation, API keys"
        MODULES_AND_DEVICE -> if (isRussian) "Включение модулей, регион, профиль, камера, магнитометр, аудит прав" else "Module toggles, region, profile, camera, magnetometer, app audit"
        PRIVACY_AND_RESET -> if (isRussian) "PIN/Duress/Guest, лимиты кэша, журнал, экспорт, общий сброс" else "PIN/Duress/Guest, storage limits, journal, export, full reset"
    }

    companion object {
        fun forCardId(cardId: String?): SettingsCategory? =
            if (cardId == null) null else entries.firstOrNull { cardId in it.cardIds }
    }
}
