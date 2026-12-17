package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

object SpectrumAnalyzer {
    private val bands = listOf(
        80.0..160.0, 160.0..315.0, 315.0..630.0, 630.0..1_250.0,
        1_250.0..2_500.0, 2_500.0..5_000.0, 5_000.0..7_000.0,
        7_000.0..10_000.0, 10_000.0..14_000.0, 14_000.0..20_000.0
    )
    private val labels = listOf(
        "80–160", "160–315", "315–630", "630–1.25k", "1.25–2.5k",
        "2.5–5k", "5–7k", "7–10k", "10–14k", "14–20k"
    )

    private fun activeBandIndices(sampleRate: Int): List<Int> {
        require(sampleRate > 0)
        val nyquist = sampleRate / 2.0
        return bands.indices.filter { bands[it].endInclusive <= nyquist }
    }

    fun analyze(samples: ShortArray, count: Int, sampleRate: Int): List<Double> {
        require(count > 0 && count <= samples.size)
        require(sampleRate > 0)
        // A single PCM sample has no resolvable frequency content.
        if (count == 1) return activeBandIndices(sampleRate).map { -120.0 }
        val fftSize = Integer.highestOneBit(count)
        require(fftSize >= 2)
        val real = DoubleArray(fftSize)
        val imag = DoubleArray(fftSize)
        for (i in 0 until fftSize) {
            val window = 0.5 - 0.5 * cos(2.0 * PI * i / (fftSize - 1))
            real[i] = samples[i].toDouble() / 32768.0 * window
        }

        var j = 0
        for (i in 1 until fftSize) {
            var bit = fftSize shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val temp = real[i]; real[i] = real[j]; real[j] = temp
            }
        }

        var length = 2
        while (length <= fftSize) {
            val angle = -2.0 * PI / length
            val stepReal = cos(angle)
            val stepImag = sin(angle)
            for (start in 0 until fftSize step length) {
                var twiddleReal = 1.0
                var twiddleImag = 0.0
                for (offset in 0 until length / 2) {
                    val even = start + offset
                    val odd = even + length / 2
                    val oddReal = real[odd] * twiddleReal - imag[odd] * twiddleImag
                    val oddImag = real[odd] * twiddleImag + imag[odd] * twiddleReal
                    real[odd] = real[even] - oddReal
                    imag[odd] = imag[even] - oddImag
                    real[even] += oddReal
                    imag[even] += oddImag
                    val nextReal = twiddleReal * stepReal - twiddleImag * stepImag
                    twiddleImag = twiddleReal * stepImag + twiddleImag * stepReal
                    twiddleReal = nextReal
                }
            }
            length = length shl 1
        }

        return activeBandIndices(sampleRate).map { bandIndex ->
            val range = bands[bandIndex]
            val first = (range.start * fftSize / sampleRate).toInt().coerceAtLeast(1)
            val last = (range.endInclusive * fftSize / sampleRate).toInt().coerceAtMost(fftSize / 2)
            if (last < first) return@map -120.0
            var power = 0.0
            var bins = 0
            for (bin in first..last) {
                power += real[bin] * real[bin] + imag[bin] * imag[bin]
                bins++
            }
            val magnitude = if (bins == 0) 0.0 else sqrt(power / bins) / fftSize
            if (magnitude <= 1e-6) -120.0 else (20.0 * log10(magnitude)).coerceIn(-120.0, 0.0)
        }
    }

    fun bandLabels(sampleRate: Int = 16_000): List<String> =
        activeBandIndices(sampleRate).map { labels[it] }

    fun maxFrequency(sampleRate: Int = 16_000): Int =
        activeBandIndices(sampleRate).lastOrNull()?.let { bands[it].endInclusive.toInt() } ?: 0
}
