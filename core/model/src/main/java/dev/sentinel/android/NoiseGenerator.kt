package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class MaskingNoiseProfile {
    WHITE,
    PINK,
    SPEECH_SHAPED
}

/**
 * Pure-Kotlin zero-allocation PCM-16 noise generator for audible acoustic masking.
 * Never generates near-ultrasonic or ultrasonic carriers (ADR-04).
 */
class NoiseGenerator(
    private val sampleRateHz: Int = 44_100,
    seed: Long = 0x5E47_14E1_9B3A_21C5L
) {
    private var prngState: Long = if (seed == 0L) 0x1E37_79B9_7F4A_7C15L else seed
    private var b0 = 0.0f
    private var b1 = 0.0f
    private var b2 = 0.0f
    private var b3 = 0.0f
    private var b4 = 0.0f
    private var b5 = 0.0f
    private var b6 = 0.0f

    // Biquad bandpass centered at ~1100 Hz (Q = 0.7) for gentle speech-shaped masking.
    private val bpB0: Float
    private val bpB1: Float
    private val bpB2: Float
    private val bpA1: Float
    private val bpA2: Float
    private var bpZ1 = 0.0f
    private var bpZ2 = 0.0f

    init {
        val sr = sampleRateHz.coerceAtLeast(8_000).toDouble()
        val centerHz = 1_100.0.coerceAtMost(sr * 0.4)
        val q = 0.7
        val w0 = 2.0 * PI * centerHz / sr
        val alpha = sin(w0) / (2.0 * q)
        val cosW0 = cos(w0)
        val a0 = 1.0 + alpha
        bpB0 = (alpha / a0).toFloat()
        bpB1 = 0.0f
        bpB2 = (-alpha / a0).toFloat()
        bpA1 = ((-2.0 * cosW0) / a0).toFloat()
        bpA2 = ((1.0 - alpha) / a0).toFloat()
    }

    fun reset() {
        b0 = 0f; b1 = 0f; b2 = 0f; b3 = 0f; b4 = 0f; b5 = 0f; b6 = 0f
        bpZ1 = 0f; bpZ2 = 0f
    }

    fun fillPcm16(
        out: ShortArray,
        count: Int,
        profile: MaskingNoiseProfile,
        gain: Float
    ) {
        val limit = count.coerceIn(0, out.size)
        val clampedGain = gain.coerceIn(0.0f, MAX_SAFE_GAIN)
        if (clampedGain == 0.0f) {
            for (i in 0 until limit) out[i] = 0
            return
        }
        val scale = clampedGain * 32767.0f
        for (i in 0 until limit) {
            val white = nextUnitFloat()
            val sample = when (profile) {
                MaskingNoiseProfile.WHITE -> white * 0.45f
                MaskingNoiseProfile.PINK -> nextPink(white)
                MaskingNoiseProfile.SPEECH_SHAPED -> nextBandpass(nextPink(white)) * 1.9f
            }
            val clamped = sample.coerceIn(-1.0f, 1.0f)
            out[i] = (clamped * scale).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun nextUnitFloat(): Float {
        var x = prngState
        x = x xor (x ushr 12)
        x = x xor (x shl 25)
        x = x xor (x ushr 27)
        prngState = x
        val bits = ((x * 0x2545_F491_4F6C_DD1DL) ushr 40).toInt()
        return (bits / 8_388_608.0f) - 1.0f
    }

    private fun nextPink(white: Float): Float {
        b0 = 0.99886f * b0 + white * 0.0555179f
        b1 = 0.99332f * b1 + white * 0.0750759f
        b2 = 0.96900f * b2 + white * 0.1538520f
        b3 = 0.86650f * b3 + white * 0.3104856f
        b4 = 0.55000f * b4 + white * 0.5329522f
        b5 = -0.7616f * b5 - white * 0.0168980f
        val pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362f) * 0.11f
        b6 = white * 0.115926f
        return pink
    }

    private fun nextBandpass(input: Float): Float {
        val output = bpB0 * input + bpZ1
        bpZ1 = bpB1 * input - bpA1 * output + bpZ2
        bpZ2 = bpB2 * input - bpA2 * output
        return output
    }

    companion object {
        const val MAX_SAFE_GAIN = 0.85f
    }
}
