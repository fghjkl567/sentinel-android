package dev.sentinel.android

import java.util.Locale

internal object DiagnosticsDisplay {
    fun rate(hz: Int, russian: Boolean): String {
        val locale = if (russian) Locale("ru") else Locale.US
        val khz = if (hz % 1000 == 0) (hz / 1000).toString()
            else "%.1f".format(locale, hz / 1000.0)
        return khz + if (russian) " кГц" else " kHz"
    }

    fun signal(dbm: Int) = if (dbm == Int.MAX_VALUE) "—" else "$dbm dBm"
    fun field(value: Int) = if (value == Int.MAX_VALUE || value < 0) "?" else value.toString()
    fun field(value: Long) = if (value == Long.MAX_VALUE || value < 0) "?" else value.toString()
}
