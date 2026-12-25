package dev.sentinel.android

enum class DiscreetNotificationPreset {
    STANDARD,
    AUDIO_UTILITY,
    SYSTEM_SYNC,
    NOTES_REMINDER,
    CUSTOM;

    fun label(isRussian: Boolean): String = when (this) {
        STANDARD -> if (isRussian) "Обычный (Sentinel)" else "Standard (Sentinel)"
        AUDIO_UTILITY -> if (isRussian) "Эквалайзер / Аудиопрофиль" else "Sound Equalizer / Audio profile"
        SYSTEM_SYNC -> if (isRussian) "Системная синхронизация" else "System sync service"
        NOTES_REMINDER -> if (isRussian) "Заметки / Напоминание" else "Notes / Reminder"
        CUSTOM -> if (isRussian) "Свой текст уведомлений" else "Custom notification text"
    }
}

enum class DiscreetLauncherAlias(val aliasClassName: String) {
    DEFAULT("dev.sentinel.android.MainActivityAliasDefault"),
    SOUND_EQ("dev.sentinel.android.MainActivityAliasEqualizer"),
    NOTES("dev.sentinel.android.MainActivityAliasNotes"),
    CALCULATOR("dev.sentinel.android.MainActivityAliasCalculator");

    fun label(isRussian: Boolean): String = when (this) {
        DEFAULT -> "Sentinel"
        SOUND_EQ -> if (isRussian) "Эквалайзер" else "Equalizer"
        NOTES -> if (isRussian) "Заметки" else "Notes"
        CALCULATOR -> if (isRussian) "Калькулятор" else "Calculator"
    }
}

enum class LockscreenNotificationVisibility {
    PUBLIC,
    PRIVATE,
    SECRET;

    fun label(isRussian: Boolean): String = when (this) {
        PUBLIC -> if (isRussian) "Обычная (видна на экране блокировки)" else "Public (visible on lockscreen)"
        PRIVATE -> if (isRussian) "Скрывать текст на экране блокировки" else "Hide content on lockscreen"
        SECRET -> if (isRussian) "Полностью скрывать на экране блокировки" else "Completely hidden on lockscreen"
    }
}

/**
 * Neutral / Discreet appearance settings so notifications, top header, recents entry,
 * and launcher shortcut do not reveal surveillance/ultrasonic detector wording.
 * Honors Android foreground-service transparency rules (never hides required foreground notifications,
 * only uses neutral user-selected wording and standard Android launcher activity-alias).
 */
data class DiscreetModeConfig(
    val enabled: Boolean = false,
    val notificationPreset: DiscreetNotificationPreset = DiscreetNotificationPreset.AUDIO_UTILITY,
    val customOngoingTitle: String = "",
    val customOngoingText: String = "",
    val customAlertTitle: String = "",
    val customAlertText: String = "",
    val hideActionLabels: Boolean = false,
    val lockscreenVisibility: LockscreenNotificationVisibility = LockscreenNotificationVisibility.PRIVATE,
    val launcherAlias: DiscreetLauncherAlias = DiscreetLauncherAlias.DEFAULT,
    val disguiseAppHeader: Boolean = true
) {
    fun resolveOngoingTitle(defaultTitle: String, isRussian: Boolean): String {
        if (!enabled || notificationPreset == DiscreetNotificationPreset.STANDARD) return defaultTitle
        return when (notificationPreset) {
            DiscreetNotificationPreset.STANDARD -> defaultTitle
            DiscreetNotificationPreset.AUDIO_UTILITY -> if (isRussian) "Аудиопрофиль активен" else "Audio profile active"
            DiscreetNotificationPreset.SYSTEM_SYNC -> if (isRussian) "Синхронизация конфигурации" else "Configuration sync"
            DiscreetNotificationPreset.NOTES_REMINDER -> if (isRussian) "Заметки · черновик" else "Notes · draft"
            DiscreetNotificationPreset.CUSTOM -> customOngoingTitle.trim().ifEmpty {
                if (isRussian) "Фоновая служба" else "Background service"
            }
        }
    }

    fun resolveOngoingText(defaultText: String, isRussian: Boolean): String {
        if (!enabled || notificationPreset == DiscreetNotificationPreset.STANDARD) return defaultText
        return when (notificationPreset) {
            DiscreetNotificationPreset.STANDARD -> defaultText
            DiscreetNotificationPreset.AUDIO_UTILITY -> if (isRussian) "Оптимизация громкости и частот" else "Volume & frequency balance running"
            DiscreetNotificationPreset.SYSTEM_SYNC -> if (isRussian) "Проверка локальных параметров" else "Local parameters up to date"
            DiscreetNotificationPreset.NOTES_REMINDER -> if (isRussian) "Нажмите, чтобы открыть список" else "Tap to open list"
            DiscreetNotificationPreset.CUSTOM -> customOngoingText.trim().ifEmpty {
                if (isRussian) "Активно" else "Active"
            }
        }
    }

    fun resolveAlertTitle(defaultTitle: String, isRussian: Boolean): String {
        if (!enabled || notificationPreset == DiscreetNotificationPreset.STANDARD) return defaultTitle
        return when (notificationPreset) {
            DiscreetNotificationPreset.STANDARD -> defaultTitle
            DiscreetNotificationPreset.AUDIO_UTILITY -> if (isRussian) "Изменение аудиопрофиля" else "Audio profile updated"
            DiscreetNotificationPreset.SYSTEM_SYNC -> if (isRussian) "Синхронизация завершена" else "Sync completed"
            DiscreetNotificationPreset.NOTES_REMINDER -> if (isRussian) "Новое напоминание" else "New reminder"
            DiscreetNotificationPreset.CUSTOM -> customAlertTitle.trim().ifEmpty {
                if (isRussian) "Обновление статуса" else "Status update"
            }
        }
    }

    fun resolveAlertText(defaultText: String, isRussian: Boolean): String {
        if (!enabled || notificationPreset == DiscreetNotificationPreset.STANDARD) return defaultText
        return when (notificationPreset) {
            DiscreetNotificationPreset.STANDARD -> defaultText
            DiscreetNotificationPreset.AUDIO_UTILITY -> if (isRussian) "Нажмите для просмотра параметров звука" else "Tap to review audio settings"
            DiscreetNotificationPreset.SYSTEM_SYNC -> if (isRussian) "Доступно новое состояние (откройте приложение)" else "New status available (open app)"
            DiscreetNotificationPreset.NOTES_REMINDER -> if (isRussian) "Откройте заметку для просмотра деталей" else "Open note to view details"
            DiscreetNotificationPreset.CUSTOM -> customAlertText.trim().ifEmpty {
                if (isRussian) "Откройте для подробностей" else "Open for details"
            }
        }
    }

    fun resolveHeaderTitle(isRussian: Boolean): String {
        if (!enabled || !disguiseAppHeader) return "SENTINEL"
        return when {
            launcherAlias != DiscreetLauncherAlias.DEFAULT -> launcherAlias.label(isRussian)
            notificationPreset == DiscreetNotificationPreset.AUDIO_UTILITY -> if (isRussian) "Эквалайзер" else "Equalizer"
            notificationPreset == DiscreetNotificationPreset.SYSTEM_SYNC -> if (isRussian) "Параметры" else "System Tools"
            notificationPreset == DiscreetNotificationPreset.NOTES_REMINDER -> if (isRussian) "Заметки" else "Notes"
            notificationPreset == DiscreetNotificationPreset.CUSTOM -> customOngoingTitle.trim().ifEmpty {
                if (isRussian) "Утилита" else "Utility"
            }
            else -> "SENTINEL"
        }
    }

    companion object {
        val Defaults = DiscreetModeConfig()
    }
}
