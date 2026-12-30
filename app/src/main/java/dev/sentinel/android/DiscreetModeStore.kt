package dev.sentinel.android

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

internal class DiscreetModeStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): DiscreetModeConfig {
        val preset = DiscreetNotificationPreset.entries.firstOrNull {
            it.name == prefs.getString(KEY_PRESET, DiscreetNotificationPreset.AUDIO_UTILITY.name)
        } ?: DiscreetNotificationPreset.AUDIO_UTILITY
        val vis = LockscreenNotificationVisibility.entries.firstOrNull {
            it.name == prefs.getString(KEY_VISIBILITY, LockscreenNotificationVisibility.PRIVATE.name)
        } ?: LockscreenNotificationVisibility.PRIVATE
        val alias = DiscreetLauncherAlias.entries.firstOrNull {
            it.name == prefs.getString(KEY_ALIAS, DiscreetLauncherAlias.DEFAULT.name)
        } ?: DiscreetLauncherAlias.DEFAULT
        return DiscreetModeConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            notificationPreset = preset,
            customOngoingTitle = prefs.getString(KEY_CUSTOM_ONGOING_TITLE, "") ?: "",
            customOngoingText = prefs.getString(KEY_CUSTOM_ONGOING_TEXT, "") ?: "",
            customAlertTitle = prefs.getString(KEY_CUSTOM_ALERT_TITLE, "") ?: "",
            customAlertText = prefs.getString(KEY_CUSTOM_ALERT_TEXT, "") ?: "",
            hideActionLabels = prefs.getBoolean(KEY_HIDE_ACTIONS, false),
            lockscreenVisibility = vis,
            launcherAlias = alias,
            disguiseAppHeader = prefs.getBoolean(KEY_DISGUISE_HEADER, true)
        )
    }

    fun save(config: DiscreetModeConfig) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putString(KEY_PRESET, config.notificationPreset.name)
            .putString(KEY_CUSTOM_ONGOING_TITLE, config.customOngoingTitle.take(80))
            .putString(KEY_CUSTOM_ONGOING_TEXT, config.customOngoingText.take(140))
            .putString(KEY_CUSTOM_ALERT_TITLE, config.customAlertTitle.take(80))
            .putString(KEY_CUSTOM_ALERT_TEXT, config.customAlertText.take(140))
            .putBoolean(KEY_HIDE_ACTIONS, config.hideActionLabels)
            .putString(KEY_VISIBILITY, config.lockscreenVisibility.name)
            .putString(KEY_ALIAS, config.launcherAlias.name)
            .putBoolean(KEY_DISGUISE_HEADER, config.disguiseAppHeader)
            .apply()
        val effectiveAlias = if (config.enabled) config.launcherAlias else DiscreetLauncherAlias.DEFAULT
        applyLauncherAlias(appContext, effectiveAlias)
        SentinelMonitorService.refreshNotification(appContext)
    }

    fun resetDefaults(): DiscreetModeConfig {
        save(DiscreetModeConfig.Defaults)
        return DiscreetModeConfig.Defaults
    }

    companion object {
        internal const val FILE = "sentinel_discreet_mode"
        private const val KEY_ENABLED = "discreet_enabled"
        private const val KEY_PRESET = "discreet_preset"
        private const val KEY_CUSTOM_ONGOING_TITLE = "custom_ongoing_title"
        private const val KEY_CUSTOM_ONGOING_TEXT = "custom_ongoing_text"
        private const val KEY_CUSTOM_ALERT_TITLE = "custom_alert_title"
        private const val KEY_CUSTOM_ALERT_TEXT = "custom_alert_text"
        private const val KEY_HIDE_ACTIONS = "hide_action_labels"
        private const val KEY_VISIBILITY = "lockscreen_visibility"
        private const val KEY_ALIAS = "launcher_alias"
        private const val KEY_DISGUISE_HEADER = "disguise_app_header"

        fun androidNotificationVisibility(vis: LockscreenNotificationVisibility): Int = when (vis) {
            LockscreenNotificationVisibility.PUBLIC -> Notification.VISIBILITY_PUBLIC
            LockscreenNotificationVisibility.PRIVATE -> Notification.VISIBILITY_PRIVATE
            LockscreenNotificationVisibility.SECRET -> Notification.VISIBILITY_SECRET
        }

        fun applyLauncherAlias(context: Context, target: DiscreetLauncherAlias) {
            val pm = context.packageManager ?: return
            val pkg = context.packageName
            // Only invoke PackageManager when an alias state actually differs; redundant
            // setComponentEnabledSetting calls disrupt active UI/notification toggles.
            val targetComp = ComponentName(pkg, target.aliasClassName)
            val targetCurrent = runCatching { pm.getComponentEnabledSetting(targetComp) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val targetAlreadyEnabled = targetCurrent == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (target == DiscreetLauncherAlias.DEFAULT && targetCurrent == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (!targetAlreadyEnabled) {
                runCatching {
                    pm.setComponentEnabledSetting(
                        targetComp,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
            for (alias in DiscreetLauncherAlias.entries) {
                if (alias == target) continue
                val comp = ComponentName(pkg, alias.aliasClassName)
                val current = runCatching { pm.getComponentEnabledSetting(comp) }
                    .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                val alreadyDisabled = current == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    (alias != DiscreetLauncherAlias.DEFAULT && current == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                if (!alreadyDisabled) {
                    runCatching {
                        pm.setComponentEnabledSetting(
                            comp,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            }
        }
    }
}
