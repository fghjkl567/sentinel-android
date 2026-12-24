package dev.sentinel.android

import android.content.Context

internal class CardOrderStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): CardOrderConfig {
        val orders = ReorderableTab.entries.associateWith { tab ->
            val raw = prefs.getString(keyFor(tab), null)
            val parsed = raw?.split(',')?.filter { it.isNotBlank() }.orEmpty()
            CardOrderConfig.normalize(tab, parsed)
        }
        val showInline = prefs.getBoolean(KEY_SHOW_INLINE, false)
        return CardOrderConfig(
            orders = orders,
            showInlineReorderButtons = showInline
        )
    }

    fun save(config: CardOrderConfig) {
        val editor = prefs.edit()
        for (tab in ReorderableTab.entries) {
            editor.putString(keyFor(tab), config.forTab(tab).joinToString(","))
        }
        editor.putBoolean(KEY_SHOW_INLINE, config.showInlineReorderButtons)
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
    }
}
