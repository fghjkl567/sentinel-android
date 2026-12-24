package dev.sentinel.android

import kotlin.math.roundToInt
import kotlin.random.Random

enum class TimingMode(val code: String) {
    FIXED("F"),
    RANDOM_RANGE("R"),
    SPECIAL_ZERO("Z");

    companion object {
        fun fromCode(code: String?): TimingMode =
            entries.firstOrNull { it.code == code } ?: FIXED
    }
}

enum class TimingUnit(val code: String, val secondsPerUnit: Int) {
    SECONDS("S", 1),
    MINUTES("M", 60);

    fun shortLabel(isRussian: Boolean): String = when (this) {
        SECONDS -> if (isRussian) "сек" else "s"
        MINUTES -> if (isRussian) "мин" else "min"
    }

    companion object {
        fun fromCode(code: String?): TimingUnit =
            entries.firstOrNull { it.code == code } ?: SECONDS
    }
}

/**
 * Flexible timing value supporting:
 * - exact fixed seconds or minutes (1..60s or 1..60m, e.g. 3s, 5s, 7s, 8s, 15m);
 * - randomized range [min..max] in seconds or minutes (fresh random sample per trigger/cycle);
 * - special zero mode (∞ Continuous for durations, No pause for cooldowns, Immediate for startup).
 */
data class FlexibleTimingSpec(
    val mode: TimingMode = TimingMode.FIXED,
    val unit: TimingUnit = TimingUnit.SECONDS,
    val fixedValue: Int = 10,
    val minValue: Int = 3,
    val maxValue: Int = 10
) {
    val safeFixed: Int get() = fixedValue.coerceIn(MIN_UNIT_VALUE, MAX_UNIT_VALUE)
    val safeMin: Int get() = minOf(minValue, maxValue).coerceIn(MIN_UNIT_VALUE, MAX_UNIT_VALUE)
    val safeMax: Int get() = maxOf(minValue, maxValue).coerceIn(MIN_UNIT_VALUE, MAX_UNIT_VALUE)

    val isSpecialZero: Boolean get() = mode == TimingMode.SPECIAL_ZERO

    val canonicalSeconds: Int
        get() = when (mode) {
            TimingMode.SPECIAL_ZERO -> 0
            TimingMode.FIXED -> safeFixed * unit.secondsPerUnit
            TimingMode.RANDOM_RANGE -> safeMin * unit.secondsPerUnit
        }

    fun normalized(): FlexibleTimingSpec = copy(
        fixedValue = safeFixed,
        minValue = safeMin,
        maxValue = safeMax
    )

    fun resolveSeconds(
        randomInt: (Int, Int) -> Int = { lo, hi ->
            if (lo >= hi) lo else Random.nextInt(lo, hi + 1)
        }
    ): Int = when (mode) {
        TimingMode.SPECIAL_ZERO -> 0
        TimingMode.FIXED -> safeFixed * unit.secondsPerUnit
        TimingMode.RANDOM_RANGE -> {
            val lo = safeMin
            val hi = safeMax
            randomInt(lo, hi).coerceIn(lo, hi) * unit.secondsPerUnit
        }
    }

    fun resolveMillis(
        randomInt: (Int, Int) -> Int = { lo, hi ->
            if (lo >= hi) lo else Random.nextInt(lo, hi + 1)
        }
    ): Long = resolveSeconds(randomInt) * 1_000L

    fun formatSummary(
        isRussian: Boolean,
        zeroLabelRu: String,
        zeroLabelEn: String
    ): String {
        val unitText = unit.shortLabel(isRussian)
        return when (mode) {
            TimingMode.SPECIAL_ZERO -> if (isRussian) zeroLabelRu else zeroLabelEn
            TimingMode.FIXED -> "$safeFixed $unitText"
            TimingMode.RANDOM_RANGE -> {
                if (safeMin == safeMax) {
                    "$safeMin $unitText"
                } else if (isRussian) {
                    "Случайно: $safeMin–$safeMax $unitText"
                } else {
                    "Random: $safeMin–$safeMax $unitText"
                }
            }
        }
    }

    fun serialize(): String = "${mode.code}:${unit.code}:$safeFixed:$safeMin:$safeMax"

    companion object {
        const val MIN_UNIT_VALUE = 1
        const val MAX_UNIT_VALUE = 60

        fun fromSeconds(seconds: Int): FlexibleTimingSpec {
            if (seconds <= 0) {
                return FlexibleTimingSpec(
                    mode = TimingMode.SPECIAL_ZERO,
                    unit = TimingUnit.SECONDS,
                    fixedValue = 10,
                    minValue = 3,
                    maxValue = 10
                )
            }
            return if (seconds >= 60 && seconds % 60 == 0) {
                val mins = (seconds / 60).coerceIn(MIN_UNIT_VALUE, MAX_UNIT_VALUE)
                FlexibleTimingSpec(
                    mode = TimingMode.FIXED,
                    unit = TimingUnit.MINUTES,
                    fixedValue = mins,
                    minValue = (mins - 2).coerceAtLeast(MIN_UNIT_VALUE),
                    maxValue = (mins + 3).coerceAtMost(MAX_UNIT_VALUE)
                )
            } else if (seconds > MAX_UNIT_VALUE) {
                val mins = (seconds / 60.0).roundToInt().coerceIn(MIN_UNIT_VALUE, MAX_UNIT_VALUE)
                FlexibleTimingSpec(
                    mode = TimingMode.FIXED,
                    unit = TimingUnit.MINUTES,
                    fixedValue = mins,
                    minValue = (mins - 1).coerceAtLeast(MIN_UNIT_VALUE),
                    maxValue = (mins + 2).coerceAtMost(MAX_UNIT_VALUE)
                )
            } else {
                val secs = seconds.coerceIn(MIN_UNIT_VALUE, MAX_UNIT_VALUE)
                FlexibleTimingSpec(
                    mode = TimingMode.FIXED,
                    unit = TimingUnit.SECONDS,
                    fixedValue = secs,
                    minValue = (secs - 2).coerceAtLeast(MIN_UNIT_VALUE),
                    maxValue = (secs + 5).coerceAtMost(MAX_UNIT_VALUE)
                )
            }
        }

        fun deserialize(raw: String?, fallbackSeconds: Int): FlexibleTimingSpec {
            if (raw.isNullOrBlank()) return fromSeconds(fallbackSeconds)
            val parts = raw.split(':')
            if (parts.size != 5) return fromSeconds(fallbackSeconds)
            val mode = TimingMode.fromCode(parts[0])
            val unit = TimingUnit.fromCode(parts[1])
            val fixed = parts[2].toIntOrNull() ?: return fromSeconds(fallbackSeconds)
            val min = parts[3].toIntOrNull() ?: return fromSeconds(fallbackSeconds)
            val max = parts[4].toIntOrNull() ?: return fromSeconds(fallbackSeconds)
            return FlexibleTimingSpec(
                mode = mode,
                unit = unit,
                fixedValue = fixed,
                minValue = min,
                maxValue = max
            ).normalized()
        }
    }
}
