package dev.sentinel.android

import android.content.SharedPreferences

/** Restore the previous in-process values if Android reports a failed disk commit. */
internal fun SharedPreferences.commitCredentials(editor: SharedPreferences.Editor, fields: List<String>): Boolean {
    val previous = all
    var saved = false
    try {
        saved = editor.commit()
        return saved
    } finally {
        if (!saved) restoreCredentials(previous, fields)
    }
}

private fun SharedPreferences.restoreCredentials(previous: Map<String, *>, fields: List<String>) {
    val rollback = edit()
    for (name in fields) {
        when (val value = previous[name]) {
            null -> rollback.remove(name)
            is Boolean -> rollback.putBoolean(name, value)
            is Int -> rollback.putInt(name, value)
            is Long -> rollback.putLong(name, value)
            is String -> rollback.putString(name, value)
        }
    }
    rollback.commit()
}
