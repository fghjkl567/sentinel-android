package dev.sentinel.android

import android.content.Context

internal class CardOrderStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): CardOrderConfig {
        val rawOrders = ReorderableTab.entries.associateWith { tab ->
            val raw = prefs.getString(keyFor(tab), null)
            raw?.split(',')?.filter { it.isNotBlank() }
        }
        val orders = CardOrderConfig.normalizeAll(rawOrders)
        val showInline = prefs.getBoolean(KEY_SHOW_INLINE, false)
        val collapsedRaw = prefs.getString(KEY_COLLAPSED_CARDS, "")
            ?.split(',')
            ?.filter { it.isNotBlank() }
            .orEmpty()
        return CardOrderConfig(
            orders = orders,
            showInlineReorderButtons = showInline,
            collapsedCards = CardOrderConfig.normalizeCollapsed(collapsedRaw)
        )
    }

    fun save(config: CardOrderConfig) {
        val editor = prefs.edit()
        for (tab in ReorderableTab.entries) {
            editor.putString(keyFor(tab), config.forTab(tab).joinToString(","))
        }
        editor.putBoolean(KEY_SHOW_INLINE, config.showInlineReorderButtons)
        editor.putString(KEY_COLLAPSED_CARDS, config.collapsedCards.sorted().joinToString(","))
        editor.apply()
    }

    fun resetDefaults(): CardOrderConfig {
        prefs.edit().clear().apply()
        return CardOrderConfig.Defaults
    }

    private fun keyFor(tab: ReorderableTab): String = "order_${tab.prefKey}"

    companion object {
        private const val PREFS_NAME = "sentinel_card_order"
        private const val KEY_SHOW_INLINE = "show_inline_reorder_buttons"
        private const val KEY_COLLAPSED_CARDS = "collapsed_cards"
    }
}
