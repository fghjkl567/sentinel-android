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

    @Test
    fun deduplicateObservationsPrefersRegisteredAndStrongestSignalAcrossDualSimSlots() {
        val dupNeighbor = CellularDiagnostics.CellObservation(
            technology = "LTE",
            registered = false,
            identity = "250/01 CI=100",
            signalDbm = -95,
            timestampNanos = 1L,
            mcc = "250",
            mnc = "01",
            areaCode = 10L,
            cellId = 100L
        )
        val registeredStrong = dupNeighbor.copy(registered = true, signalDbm = -72)
        val otherNeighbor = CellularDiagnostics.CellObservation(
            technology = "LTE",
            registered = false,
            identity = "250/01 CI=200",
            signalDbm = -88,
            timestampNanos = 1L,
            mcc = "250",
            mnc = "01",
            areaCode = 10L,
            cellId = 200L
        )

        val result = CellularDiagnostics.deduplicateObservations(listOf(dupNeighbor, otherNeighbor, registeredStrong))
        assertEquals(2, result.size)
        assertEquals(100L, result[0].cellId)
        assertEquals(true, result[0].registered)
        assertEquals(-72, result[0].signalDbm)
        assertEquals(200L, result[1].cellId)
    }
}
