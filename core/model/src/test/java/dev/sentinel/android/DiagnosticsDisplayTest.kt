package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class DiagnosticsDisplayTest {

    @Test
    fun ratesDoNotRoundAwayHundredsOfHertz() {
        assertEquals("44.1 kHz", DiagnosticsDisplay.rate(44100, false))
        assertEquals("44,1 кГц", DiagnosticsDisplay.rate(44100, true))
        assertEquals("48 kHz", DiagnosticsDisplay.rate(48000, false))
    }

    @Test
    fun androidMissingValuesAreNeverPresentedAsMeasurements() {
        assertEquals("—", DiagnosticsDisplay.signal(Int.MAX_VALUE))
        assertEquals("-93 dBm", DiagnosticsDisplay.signal(-93))
        assertEquals("недоступно", DiagnosticsDisplay.signalLabel(Int.MAX_VALUE, true))
        assertEquals("unavailable", DiagnosticsDisplay.signalLabel(Int.MAX_VALUE, false))
        assertEquals("-93 dBm", DiagnosticsDisplay.signalLabel(-93, false))
        assertEquals("?", DiagnosticsDisplay.field(Int.MAX_VALUE))
        assertEquals("?", DiagnosticsDisplay.field(Long.MAX_VALUE))
        assertEquals("0", DiagnosticsDisplay.field(0))
        assertEquals("недоступно", DiagnosticsDisplay.optionalValue(null, true))
        assertEquals("unavailable", DiagnosticsDisplay.optionalValue("   ", false))
        assertEquals("LTE", DiagnosticsDisplay.optionalValue("LTE", false))
        assertEquals("недоступно", DiagnosticsDisplay.optionalCount(null, true))
        assertEquals("12", DiagnosticsDisplay.optionalCount(12, false))
        assertEquals("unavailable", DiagnosticsDisplay.optionalMeters(null, false))
        assertEquals("250 м", DiagnosticsDisplay.optionalMeters(250, true))
        assertEquals("250 m", DiagnosticsDisplay.optionalMeters(250, false))
        assertEquals("недоступно", DiagnosticsDisplay.observationTime(0L, true))
        assertEquals("unavailable", DiagnosticsDisplay.observationTime(-1L, false))
        assertEquals("12345 ns", DiagnosticsDisplay.observationTime(12345L, false))
        assertEquals("48000 Гц · 1088 кадров/буфер", DiagnosticsDisplay.preferredOutput(48000, 1088, true))
        assertEquals("48000 Hz · unavailable", DiagnosticsDisplay.preferredOutput(48000, null, false))
        assertEquals("недоступно · недоступно", DiagnosticsDisplay.preferredOutput(null, null, true))
        assertEquals("недоступно", DiagnosticsDisplay.observationAge(null, true))
        assertEquals("unavailable", DiagnosticsDisplay.observationAge(-5L, false))
        assertEquals("12 с назад", DiagnosticsDisplay.observationAge(12L, true))
        assertEquals("59 s ago", DiagnosticsDisplay.observationAge(59L, false))
        assertEquals("2 мин назад (устаревший кэш)", DiagnosticsDisplay.observationAge(125L, true))
        assertEquals("2 h ago (stale cache)", DiagnosticsDisplay.observationAge(7200L, false))
        assertTrue(DiagnosticsDisplay.hasUnavailableField("250/?, CI=?, TAC=1"))
        assertTrue(DiagnosticsDisplay.hasUnavailableField("250/01, ARFCN=N/A (API 23)"))
        assertFalse(DiagnosticsDisplay.hasUnavailableField("250/01, CI=10, TAC=1"))
        assertEquals("1815,0 МГц", DiagnosticsDisplay.frequencyMhz(1815.0, true))
        assertEquals("1815.0 MHz", DiagnosticsDisplay.frequencyMhz(1815.0, false))
        val lteB3 = RadioChannelDecoder.decode("LTE", 1300)!!
        assertEquals("B3 · 1815.0 MHz (ch 1300)", DiagnosticsDisplay.decodedChannel(lteB3, false))
    }
}
