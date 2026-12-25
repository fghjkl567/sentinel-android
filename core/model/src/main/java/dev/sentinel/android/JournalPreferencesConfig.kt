package dev.sentinel.android

/**
 * Persistent user preferences for the encrypted Journal feed and its filters.
 * Remembered across app restarts and configurable from Settings → Privacy, PIN & Journal.
 */
data class JournalPreferencesConfig(
    val selectedCategory: JournalCategoryFilter = JournalCategoryFilter.ALL,
    val retentionWindow: JournalRetentionWindow = JournalRetentionWindow.ALL,
    val hiddenCategories: Set<JournalCategoryFilter> = emptySet(),
    val maxVisibleEntries: Int = DEFAULT_MAX_VISIBLE,
    val showFilterChipsInJournal: Boolean = true
) {
    val safeHiddenCategories: Set<JournalCategoryFilter>
        get() = hiddenCategories.filter { it != JournalCategoryFilter.ALL }.toSet()

    val safeSelectedCategory: JournalCategoryFilter
        get() = if (selectedCategory in safeHiddenCategories) JournalCategoryFilter.ALL else selectedCategory

    val safeMaxVisibleEntries: Int
        get() = maxVisibleEntries.coerceIn(MIN_MAX_VISIBLE, MAX_MAX_VISIBLE)

    fun visibleCategories(): List<JournalCategoryFilter> =
        JournalCategoryFilter.entries.filter { it == JournalCategoryFilter.ALL || it !in safeHiddenCategories }

    fun toggleCategoryHidden(category: JournalCategoryFilter, hide: Boolean): JournalPreferencesConfig {
        if (category == JournalCategoryFilter.ALL) return this
        val nextHidden = if (hide) safeHiddenCategories + category else safeHiddenCategories - category
        val nextSelected = if (selectedCategory in nextHidden) JournalCategoryFilter.ALL else selectedCategory
        return copy(selectedCategory = nextSelected, hiddenCategories = nextHidden)
    }

    fun isCategoryVisible(categoryName: String): Boolean {
        val mapped = JournalCategoryFilter.fromCategory(categoryName) ?: return true
        return mapped !in safeHiddenCategories
    }

    fun matchesEvent(categoryName: String, timestampMs: Long, nowMs: Long): Boolean {
        if (!retentionWindow.includes(timestampMs, nowMs)) return false
        if (!isCategoryVisible(categoryName)) return false
        return safeSelectedCategory.matchesCategory(categoryName)
    }

    fun serializeHiddenCategories(): String =
        safeHiddenCategories.map { it.name }.sorted().joinToString(",")

    companion object {
        const val MIN_MAX_VISIBLE = 20
        const val MAX_MAX_VISIBLE = 500
        const val DEFAULT_MAX_VISIBLE = 80
        val Defaults = JournalPreferencesConfig()

        fun deserializeHiddenCategories(raw: String?): Set<JournalCategoryFilter> {
            if (raw.isNullOrBlank()) return emptySet()
            return raw.split(",")
                .mapNotNull { token ->
                    val clean = token.trim()
                    JournalCategoryFilter.entries.firstOrNull {
                        it != JournalCategoryFilter.ALL && it.name == clean
                    }
                }
                .toSet()
        }
    }
}
