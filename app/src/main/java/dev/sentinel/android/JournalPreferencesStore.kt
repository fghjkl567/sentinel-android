package dev.sentinel.android

import android.content.Context

internal class JournalPreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): JournalPreferencesConfig {
        val cat = JournalCategoryFilter.entries.firstOrNull {
            it.name == prefs.getString(KEY_SELECTED_CATEGORY, JournalCategoryFilter.ALL.name)
        } ?: JournalCategoryFilter.ALL
        val window = JournalRetentionWindow.entries.firstOrNull {
            it.name == prefs.getString(KEY_RETENTION_WINDOW, JournalRetentionWindow.ALL.name)
        } ?: JournalRetentionWindow.ALL
        val hidden = JournalPreferencesConfig.deserializeHiddenCategories(
            prefs.getString(KEY_HIDDEN_CATEGORIES, null)
        )
        val maxVisible = prefs.getInt(KEY_MAX_VISIBLE, JournalPreferencesConfig.DEFAULT_MAX_VISIBLE)
            .coerceIn(JournalPreferencesConfig.MIN_MAX_VISIBLE, JournalPreferencesConfig.MAX_MAX_VISIBLE)
        val showChips = prefs.getBoolean(KEY_SHOW_CHIPS, true)
        return JournalPreferencesConfig(
            selectedCategory = if (cat in hidden) JournalCategoryFilter.ALL else cat,
            retentionWindow = window,
            hiddenCategories = hidden,
            maxVisibleEntries = maxVisible,
            showFilterChipsInJournal = showChips
        )
    }

    fun save(config: JournalPreferencesConfig) {
        prefs.edit()
            .putString(KEY_SELECTED_CATEGORY, config.safeSelectedCategory.name)
            .putString(KEY_RETENTION_WINDOW, config.retentionWindow.name)
            .putString(KEY_HIDDEN_CATEGORIES, config.serializeHiddenCategories())
            .putInt(KEY_MAX_VISIBLE, config.safeMaxVisibleEntries)
            .putBoolean(KEY_SHOW_CHIPS, config.showFilterChipsInJournal)
            .apply()
    }

    fun resetDefaults(): JournalPreferencesConfig {
        save(JournalPreferencesConfig.Defaults)
        return JournalPreferencesConfig.Defaults
    }

    companion object {
        private const val FILE = "sentinel_journal_prefs"
        private const val KEY_SELECTED_CATEGORY = "selected_category"
        private const val KEY_RETENTION_WINDOW = "retention_window"
        private const val KEY_HIDDEN_CATEGORIES = "hidden_categories"
        private const val KEY_MAX_VISIBLE = "max_visible_entries"
        private const val KEY_SHOW_CHIPS = "show_filter_chips"
    }
}
