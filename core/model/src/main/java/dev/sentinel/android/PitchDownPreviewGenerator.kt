package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Generates a short, quiet audible pitch-down preview of an ultrasonic peak (>= 17.5 kHz)
 * shifted into comfortable audible range (400..2000 Hz) with Hanning fade-in/fade-out.
 */
object PitchDownPreviewGenerator {
    const val SHIFT_OFFSET_HZ = 16_500.0
    const val MIN_AUDIBLE_HZ = 400.0
    const val MAX_AUDIBLE_HZ = 2_000.0
    const val SAFE_PREVIEW_GAIN = 0.22

    fun mappedAudibleFrequencyHz(ultrasonicFrequencyHz: Double): Double =
        (ultrasonicFrequencyHz - SHIFT_OFFSET_HZ).coerceIn(MIN_AUDIBLE_HZ, MAX_AUDIBLE_HZ)

    fun fillPreviewPcm16(
        out: ShortArray,
        sampleRateHz: Int,
        ultrasonicFrequencyHz: Double,
        modulated: Boolean
    ) {
        val n = out.size
        if (n == 0 || sampleRateHz <= 0) return
        val audibleHz = mappedAudibleFrequencyHz(ultrasonicFrequencyHz)
        val fadeSamples = (sampleRateHz * 0.03).roundToInt().coerceAtMost(n / 4).coerceAtLeast(1)
        val scale = SAFE_PREVIEW_GAIN * 32767.0
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRateHz
            val env = when {
                i < fadeSamples -> 0.5 * (1.0 - cos(PI * i / fadeSamples))
                i >= n - fadeSamples -> 0.5 * (1.0 - cos(PI * (n - 1 - i) / fadeSamples))
                else -> 1.0
            }
            val mod = if (modulated) 0.55 + 0.45 * sin(2.0 * PI * 8.0 * t) else 1.0
            val sample = sin(2.0 * PI * audibleHz * t) * env * mod
            out[i] = (sample * scale).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}
