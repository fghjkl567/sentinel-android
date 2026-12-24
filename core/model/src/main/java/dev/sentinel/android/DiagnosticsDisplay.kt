package dev.sentinel.android

import java.util.Locale

object DiagnosticsDisplay {
    fun rate(hz: Int, russian: Boolean): String {
        val locale = if (russian) Locale("ru") else Locale.US
        val khz = if (hz % 1000 == 0) (hz / 1000).toString()
            else "%.1f".format(locale, hz / 1000.0)
        return khz + if (russian) " кГц" else " kHz"
    }

    fun unavailable(russian: Boolean): String = if (russian) "недоступно" else "unavailable"
    fun signal(dbm: Int) = if (dbm == Int.MAX_VALUE) "—" else "$dbm dBm"
    fun signalLabel(dbm: Int, russian: Boolean): String =
        if (dbm == Int.MAX_VALUE) unavailable(russian) else "$dbm dBm"
    fun field(value: Int) = if (value == Int.MAX_VALUE || value < 0) "?" else value.toString()
    fun field(value: Long) = if (value == Long.MAX_VALUE || value < 0) "?" else value.toString()
    fun optionalValue(value: String?, russian: Boolean): String =
        value?.takeIf { it.isNotBlank() } ?: unavailable(russian)
    fun optionalCount(value: Int?, russian: Boolean): String =
        value?.toString() ?: unavailable(russian)
    fun optionalMeters(value: Int?, russian: Boolean): String =
        if (value == null) unavailable(russian) else "$value " + if (russian) "м" else "m"
    fun observationTime(timestampNanos: Long, russian: Boolean): String =
        if (timestampNanos <= 0L) unavailable(russian) else "$timestampNanos ns"
    fun observationAge(ageSeconds: Long?, russian: Boolean): String {
        if (ageSeconds == null || ageSeconds < 0L) return unavailable(russian)
        return when {
            ageSeconds < CellularRiskAnalyzer.STALE_AGE_SECONDS ->
                if (russian) "$ageSeconds с назад" else "$ageSeconds s ago"
            ageSeconds < 3600L -> {
                val mins = ageSeconds / 60L
                if (russian) "$mins мин назад (устаревший кэш)" else "$mins min ago (stale cache)"
            }
            else -> {
                val hours = ageSeconds / 3600L
                if (russian) "$hours ч назад (устаревший кэш)" else "$hours h ago (stale cache)"
            }
        }
    }
    fun preferredOutput(sampleRateHz: Int?, framesPerBuffer: Int?, russian: Boolean): String {
        val rate = sampleRateHz?.let { "$it " + if (russian) "Гц" else "Hz" } ?: unavailable(russian)
        val frames = framesPerBuffer?.let { "$it " + if (russian) "кадров/буфер" else "frames/buffer" } ?: unavailable(russian)
        return "$rate · $frames"
    }
    fun frequencyMhz(mhz: Double, russian: Boolean): String {
        val locale = if (russian) Locale("ru") else Locale.US
        val formatted = "%.1f".format(locale, mhz)
        return formatted + if (russian) " МГц" else " MHz"
    }

    fun decodedChannel(decoded: DecodedChannel, russian: Boolean): String =
        "${decoded.band} · ${frequencyMhz(decoded.downlinkMhz, russian)} (ch ${decoded.channelNumber})"

    fun hasUnavailableField(identity: String): Boolean =
        identity.contains('?') || identity.contains("N/A")
}
