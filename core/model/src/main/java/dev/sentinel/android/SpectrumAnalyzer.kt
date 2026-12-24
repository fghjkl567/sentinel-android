package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

enum class FftWindowFunction {
    HANN,
    HAMMING,
    BLACKMAN,
    RECTANGULAR;

    fun next(): FftWindowFunction = when (this) {
        HANN -> HAMMING
        HAMMING -> BLACKMAN
        BLACKMAN -> RECTANGULAR
        RECTANGULAR -> HANN
    }

    fun weight(index: Int, size: Int): Double {
        if (size <= 1) return 1.0
        val ratio = 2.0 * PI * index / (size - 1)
        return when (this) {
            HANN -> 0.5 - 0.5 * cos(ratio)
            HAMMING -> 0.54 - 0.46 * cos(ratio)
            BLACKMAN -> (0.42 - 0.5 * cos(ratio) + 0.08 * cos(2.0 * ratio)).coerceAtLeast(0.0)
            RECTANGULAR -> 1.0
        }
    }
}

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

    fun analyze(
        samples: ShortArray,
        count: Int,
        sampleRate: Int,
        window: FftWindowFunction = FftWindowFunction.HANN
    ): List<Double> {
        require(count > 0 && count <= samples.size)
        require(sampleRate > 0)
        if (count == 1) return activeBandIndices(sampleRate).map { -120.0 }
        val fftSize = Integer.highestOneBit(count)
        require(fftSize >= 2)
        return withTransform(samples, fftSize, window) { real, imag, _, windowEnergy ->
            legacyBands(real, imag, sampleRate, windowEnergy)
        }
    }

    /**
     * Strict, bounded frame API. Returns both the historical UI values and the
     * calibrated-in-digital-units spectrum from one transform. Not dB SPL.
     * Callers must provide a complete contiguous frame, not a partial read.
     */
    fun analyzeFrame(
        samples: ShortArray,
        sampleRate: Int,
        window: FftWindowFunction = FftWindowFunction.HANN
    ): SpectrumFrame {
        require(sampleRate > 0)
        val n = samples.size
        require(n in 4..8192 && n and (n - 1) == 0) {
            "Expected a complete power-of-two frame of 4..8192 samples"
        }
        return withTransform(samples, n, window) { real, imag, windowSum, windowEnergy ->
            val power = DoubleArray(n / 2 + 1)
            val peak = DoubleArray(power.size)
            for (k in power.indices) {
                val squared = real[k] * real[k] + imag[k] * imag[k]
                val factor = if (k == 0 || k == n / 2) 1.0 else 2.0
                // One-sided periodogram integrated over a single bin:
                // PSD[k] * Fs/N = factor * |X[k]|^2 / (N * sum(w^2)).
                power[k] = factor * squared / (n * windowEnergy)
                // Coherent-gain compensated magnitude for a bin-centered tone.
                peak[k] = factor * sqrt(squared) / windowSum
            }
            SpectrumFrame(
                legacyBands(real, imag, sampleRate, windowEnergy),
                NormalizedSpectrum(sampleRate, n, power, peak)
            )
        }
    }

    private inline fun <T> withTransform(
        samples: ShortArray,
        fftSize: Int,
        windowFunction: FftWindowFunction,
        result: (DoubleArray, DoubleArray, Double, Double) -> T
    ): T {
        val real = DoubleArray(fftSize)
        val imag = DoubleArray(fftSize)
        try {
            var windowSum = 0.0
            var windowEnergy = 0.0
            for (i in 0 until fftSize) {
                val window = windowFunction.weight(i, fftSize)
                windowSum += window
                windowEnergy += window * window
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
            return result(real, imag, windowSum, windowEnergy)
        } finally {
            // No raw PCM/complex coefficients are retained by the transform.
            real.fill(0.0)
            imag.fill(0.0)
        }
    }

    private fun legacyBands(
        real: DoubleArray,
        imag: DoubleArray,
        sampleRate: Int,
        windowEnergy: Double
    ): List<Double> {
        val fftSize = real.size
        val active = activeBandIndices(sampleRate)
        return active.map { bandIndex ->
            val range = bands[bandIndex]
            // Adjacent bands are half-open. Include the final displayed upper endpoint once.
            val first = ceil(range.start * fftSize / sampleRate).toInt().coerceAtLeast(1)
            val upper = range.endInclusive * fftSize / sampleRate
            val last = if (bandIndex == active.last()) upper.toInt() else ceil(upper).toInt() - 1
            if (last < first || windowEnergy == 0.0) return@map -120.0
            var power = 0.0
            for (bin in first..last) {
                val weight = if (bin == fftSize / 2) 1.0 else 2.0
                power += weight * (real[bin] * real[bin] + imag[bin] * imag[bin])
            }
            // Parseval normalization compensates the Hann window, independent of band width.
            val magnitude = sqrt(power / (fftSize * windowEnergy))
            if (magnitude <= 1e-6) -120.0 else (20.0 * log10(magnitude)).coerceIn(-120.0, 0.0)
        }
    }

    fun bandLabels(sampleRate: Int = 16_000): List<String> =
        activeBandIndices(sampleRate).map { labels[it] }

    fun maxFrequency(sampleRate: Int = 16_000): Int =
        activeBandIndices(sampleRate).lastOrNull()?.let { bands[it].endInclusive.toInt() } ?: 0
}
