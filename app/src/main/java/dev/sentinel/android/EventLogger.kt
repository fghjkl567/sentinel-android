package dev.sentinel.android

import android.content.Context
import java.io.File

/**
 * Minimal append-only local event log.
 * Never pass raw audio, credentials, or other sensitive payloads to this logger.
 */
class EventLogger(context: Context) {
    private val logFile: File = File(context.filesDir, "sentinel-events.log")

    @Synchronized
    fun append(category: String, message: String) {
        val safeCategory = category.replace(Regex("[\\r\\n\\t]"), " ").take(48)
        val safeMessage = message.replace(Regex("[\\r\\n\\t]"), " ").take(500)
        logFile.appendText("${System.currentTimeMillis()} [$safeCategory] $safeMessage\n", Charsets.UTF_8)
    }

    fun file(): File = logFile
}
