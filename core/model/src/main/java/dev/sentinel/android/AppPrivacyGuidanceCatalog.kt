package dev.sentinel.android

enum class JournalRetentionWindow(
    val maxAgeMs: Long?,
    val labelRu: String,
    val labelEn: String
) {
    ALL(null, "Все записи", "All entries"),
    LAST_24H(24L * 60L * 60L * 1000L, "Последние 24 ч", "Last 24 h"),
    LAST_7D(7L * 24L * 60L * 60L * 1000L, "Последние 7 дн.", "Last 7 d"),
    LAST_30D(30L * 24L * 60L * 60L * 1000L, "Последние 30 дн.", "Last 30 d");

    fun next(): JournalRetentionWindow = when (this) {
        ALL -> LAST_24H
        LAST_24H -> LAST_7D
        LAST_7D -> LAST_30D
        LAST_30D -> ALL
    }

    fun label(isRussian: Boolean): String = if (isRussian) labelRu else labelEn

    fun includes(timestampMs: Long, nowMs: Long): Boolean {
        val window = maxAgeMs ?: return true
        val age = nowMs - timestampMs
        return age in 0L..window
    }
}

data class PrivacyGuidanceTip(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String
) {
    fun format(isRussian: Boolean): String = if (isRussian) "$titleRu: $detailRu" else "$titleEn: $detailEn"
}

object AppPrivacyGuidanceCatalog {
    fun tips(sdkInt: Int): List<PrivacyGuidanceTip> {
        val list = mutableListOf<PrivacyGuidanceTip>()
        if (sdkInt >= 31) {
            list += PrivacyGuidanceTip(
                id = "privacy_dashboard",
                titleRu = "Панель конфиденциальности (Android 12+)",
                titleEn = "Privacy Dashboard (Android 12+)",
                detailRu = "Показывает хронологию обращений всех приложений к микрофону, камере и геолокации за 24 часа или 7 дней.",
                detailEn = "Shows a 24-hour or 7-day timeline of every app's microphone, camera, and location access."
            )
            list += PrivacyGuidanceTip(
                id = "os_mic_switch",
                titleRu = "Системный рубильник микрофона",
                titleEn = "OS microphone toggle",
                detailRu = "Переключатель в шторке быстрых настроек отключает микрофон на уровне ОС для всех приложений.",
                detailEn = "The Quick Settings toggle cuts off microphone access at the OS level across all apps."
            )
        } else {
            list += PrivacyGuidanceTip(
                id = "legacy_app_permissions",
                titleRu = "Диспетчер разрешений (Android < 12)",
                titleEn = "Permission Manager (Android < 12)",
                detailRu = "Проверяйте список приложений с доступом к микрофону и геолокации в системных настройках приватности.",
                detailEn = "Review apps granted microphone and location permissions in Android privacy settings."
            )
        }
        if (sdkInt >= 30) {
            list += PrivacyGuidanceTip(
                id = "auto_revoke",
                titleRu = "Автоотзыв и разовый доступ (Android 11+)",
                titleEn = "Auto-revoke & one-time access (Android 11+)",
                detailRu = "Выдавайте чувствительные права в режиме «Только в этот раз» и не отключайте автоотзыв неиспользуемых прав.",
                detailEn = "Prefer 'Only this time' for sensitive permissions and keep unused-app permission auto-revoke enabled."
            )
        }
        list += PrivacyGuidanceTip(
            id = "public_api_boundary",
            titleRu = "Граница публичных API",
            titleEn = "Public API boundary",
            detailRu = "Обычное приложение без root и QUERY_ALL_PACKAGES не видит скрытые app-ops сторонних программ — используйте системную панель Android.",
            detailEn = "An ordinary app without root or QUERY_ALL_PACKAGES cannot read other apps' hidden app-ops; rely on Android's system dashboard."
        )
        return list
    }
}
