package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumPeakHoldTest {

    @Test
    fun retainsBandMaximaAndResetsOnSizeChangeOrReset() {
        val hold = SpectrumPeakHold()
        assertEquals(listOf(-60.0, -40.0, -50.0), hold.update(listOf(-60.0, -40.0, -50.0)))
        assertEquals(listOf(-55.0, -40.0, -35.0), hold.update(listOf(-55.0, -70.0, -35.0)))
        assertEquals(listOf(-20.0, -30.0), hold.update(listOf(-20.0, -30.0)))

        hold.reset()
        assertTrue(hold.current().isEmpty())
    }
}
