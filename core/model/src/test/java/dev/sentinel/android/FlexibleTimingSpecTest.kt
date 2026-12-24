package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlexibleTimingSpecTest {

    @Test
    fun fixedSecondsAndMinutesResolveExactArbitraryValues() {
        val sevenSec = FlexibleTimingSpec(TimingMode.FIXED, TimingUnit.SECONDS, fixedValue = 7)
        assertEquals(7, sevenSec.resolveSeconds())
        assertEquals(7_000L, sevenSec.resolveMillis())
        assertEquals("7 сек", sevenSec.formatSummary(true, "∞", "∞"))

        val eightMin = FlexibleTimingSpec(TimingMode.FIXED, TimingUnit.MINUTES, fixedValue = 8)
        assertEquals(480, eightMin.resolveSeconds())
        assertEquals("8 min", eightMin.formatSummary(false, "∞", "∞"))

        val infinite = FlexibleTimingSpec(TimingMode.SPECIAL_ZERO)
        assertTrue(infinite.isSpecialZero)
        assertEquals(0, infinite.resolveSeconds())
        assertEquals("Бесконечно (∞)", infinite.formatSummary(true, "Бесконечно (∞)", "Continuous (∞)"))
    }

    @Test
    fun randomRangeDrawsWithinBoundsAndSupportsMinutes() {
        val rangeSec = FlexibleTimingSpec(TimingMode.RANDOM_RANGE, TimingUnit.SECONDS, minValue = 3, maxValue = 10)
        assertEquals("Случайно: 3–10 сек", rangeSec.formatSummary(true, "0", "0"))
        assertEquals(3, rangeSec.resolveSeconds { lo, _ -> lo })
        assertEquals(10, rangeSec.resolveSeconds { _, hi -> hi })
        repeat(50) {
            val sample = rangeSec.resolveSeconds()
            assertTrue("Expected $sample in 3..10", sample in 3..10)
        }

        val rangeMin = FlexibleTimingSpec(TimingMode.RANDOM_RANGE, TimingUnit.MINUTES, minValue = 5, maxValue = 2)
        // Reversed bounds auto-normalize to 2..5
        assertEquals(2, rangeMin.safeMin)
        assertEquals(5, rangeMin.safeMax)
        assertEquals(120, rangeMin.resolveSeconds { lo, _ -> lo })
        assertEquals(300, rangeMin.resolveSeconds { _, hi -> hi })
    }

    @Test
    fun serializationAndCooldownGateWorkForRandomizedRanges() {
        val original = FlexibleTimingSpec(TimingMode.RANDOM_RANGE, TimingUnit.MINUTES, fixedValue = 7, minValue = 3, maxValue = 12)
        val roundTripped = FlexibleTimingSpec.deserialize(original.serialize(), fallbackSeconds = 10)
        assertEquals(original, roundTripped)

        assertEquals(FlexibleTimingSpec.fromSeconds(0), FlexibleTimingSpec.deserialize("broken", 0))
        assertEquals(TimingUnit.MINUTES, FlexibleTimingSpec.fromSeconds(300).unit)
        assertEquals(5, FlexibleTimingSpec.fromSeconds(300).safeFixed)

        val gate = TriggerCooldownGate()
        val randomCooldown = FlexibleTimingSpec(TimingMode.RANDOM_RANGE, TimingUnit.SECONDS, minValue = 4, maxValue = 9)
        var nextRoll = 8
        // First trigger fires immediately and locks in rolled cooldown = 8s
        assertTrue(gate.evaluateWithSpec(true, 1_000L, randomCooldown, false, false, false) { _, _ -> nextRoll })
        // At +5s (5_000 ms < 8_000 ms) must stay blocked even if next roll would be 4s
        nextRoll = 4
        assertFalse(gate.evaluateWithSpec(true, 6_000L, randomCooldown, false, false, false) { _, _ -> nextRoll })
        // At +8s (9_000 ms) fires again and rolls new cooldown = 4s
        assertTrue(gate.evaluateWithSpec(true, 9_000L, randomCooldown, false, false, false) { _, _ -> nextRoll })
        // At +4s (13_000 ms) fires again
        assertTrue(gate.evaluateWithSpec(true, 13_000L, randomCooldown, false, false, false) { _, _ -> nextRoll })
    }
}
