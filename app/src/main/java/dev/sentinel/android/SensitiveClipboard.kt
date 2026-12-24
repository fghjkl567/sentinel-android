package dev.sentinel.android

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

internal object SensitiveClipboard {
    const val EXTRA_IS_SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"

    fun copySensitive(
        context: Context,
        label: String,
        text: String
    ): Boolean {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val extras = PersistableBundle().apply {
                val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ClipDescription.EXTRA_IS_SENSITIVE
                } else {
                    EXTRA_IS_SENSITIVE_KEY
                }
                putBoolean(key, true)
            }
            clip.description.extras = extras
        }
        manager.setPrimaryClip(clip)
        return true
    }
}
