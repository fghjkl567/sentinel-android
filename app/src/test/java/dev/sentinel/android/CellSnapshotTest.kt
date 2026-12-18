package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class CellSnapshotTest {

    private val answer = OpenCellIdLookup.Result(51.0, 3.0, 200, 1, "GSM", "found", false)
    private fun cell(id: Long) =
        CellularDiagnostics.CellObservation("GSM", true, "cell", -70, 0, "001", "01", 1, id, "GSM")

    @Test
    fun refreshingClearsCoordinatesAndIgnoresLateResults() {
        val first = CellSnapshot(listOf(cell(1)))
        val located = first.complete(first, answer)
        assertEquals(answer, located.result)
        val second = CellSnapshot(listOf(cell(2)))
        assertNull(second.result)
        assertSame(second, second.complete(first, answer))
        assertNull(CellSnapshot(emptyList()).serving)
    }

    @Test
    fun sameCellInANewSnapshotStillRequiresAnExplicitLookup() {
        val first = CellSnapshot(listOf(cell(1)))
        val next = CellSnapshot(first.cells)
        assertEquals(1L, next.serving?.cellId)
        assertNull(next.complete(first, answer).result)
    }
}
