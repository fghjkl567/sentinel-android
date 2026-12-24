package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellularDiagnosticsAgeTest {
    @Test
    fun observationAgeSecondsHandlesMissingSkewedAndValidTimestamps() {
        assertNull(CellularDiagnostics.observationAgeSeconds(0L, 5_000_000_000L))
        assertNull(CellularDiagnostics.observationAgeSeconds(6_000_000_000L, 5_000_000_000L))
        assertEquals(4L, CellularDiagnostics.observationAgeSeconds(1_000_000_000L, 5_500_000_000L))
    }
}
