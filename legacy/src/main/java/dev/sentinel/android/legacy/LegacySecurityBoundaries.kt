package dev.sentinel.android.legacy

/**
 * Pure-Kotlin security & compatibility boundary summary for the isolated legacy Android client.
 * Keeps every API < 23 limitation explicit instead of weakening :app's security model.
 */
object LegacySecurityBoundaries {
    val PREFERRED_SAMPLE_RATES = intArrayOf(48_000, 44_100, 32_000, 16_000, 8_000)

    fun describe(apiLevel: Int, isRussian: Boolean): String = if (isRussian) {
        buildString {
            append("Sentinel Legacy · Android API $apiLevel · Строго офлайн (без INTERNET)\n")
            if (apiLevel < 23) {
                append("• Нет аппаратного AndroidKeyStore AES-256-GCM (появился с API 23) — чувствительные данные и журнал на диск не сохраняются.\n")
                append("• Разрешения выдаются при установке (до Android 6.0).\n")
            }
            if (apiLevel < 21) {
                append("• Нет noBackupFilesDir (API 21+) — работа строго в ОЗУ.\n")
            }
            append("• Включён FLAG_SECURE, чистый DSP из :core:model (RMS/FFT/УЗ), локальная маскировка шумом, сотовый инспектор и магнитометр.")
        }
    } else {
        buildString {
            append("Sentinel Legacy · Android API $apiLevel · Strictly offline (no INTERNET)\n")
            if (apiLevel < 23) {
                append("• No hardware AndroidKeyStore AES-256-GCM (introduced in API 23) — no sensitive data or journal is written to disk.\n")
                append("• Permissions are install-time on Android < 6.0.\n")
            }
            if (apiLevel < 21) {
                append("• No noBackupFilesDir (API 21+) — strictly in-RAM operation.\n")
            }
            append("• FLAG_SECURE enabled, shared :core:model DSP (RMS/FFT/HF), local noise masking, legacy cellular snapshot & magnetometer.")
        }
    }
}
