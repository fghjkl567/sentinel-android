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
        assertEquals("?", DiagnosticsDisplay.field(Int.MAX_VALUE))
        assertEquals("?", DiagnosticsDisplay.field(Long.MAX_VALUE))
        assertEquals("0", DiagnosticsDisplay.field(0))
    }
}
