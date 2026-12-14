package dev.sentinel.android

import android.content.Context
import android.os.Build

object UiText {
    fun get(context: Context, russian: String, english: String): String {
        val language = if (Build.VERSION.SDK_INT >= 24) {
            context.resources.configuration.locales[0]?.language
        } else {
            @Suppress("DEPRECATION")
            context.resources.configuration.locale?.language
        }
        return if (language == "ru") russian else english
    }
}
