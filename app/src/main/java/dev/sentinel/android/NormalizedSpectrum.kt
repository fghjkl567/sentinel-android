package dev.sentinel.android

import kotlin.math.log10

internal data class SpectrumFrame(
    val legacyBandsDbfs: List<Double>,
    val normalized: NormalizedSpectrum
)

/**
 * One-sided digital power and coherent-gain compensated peak estimates.
 * Power is relative to full-scale sample amplitude = 1 (not acoustic SPL).
 * Owns derived magnitude data only; no raw PCM or phase is exposed.
 */
internal class NormalizedSpectrum(
    val sampleRate: Int,
    val fftSize: Int,
    private val powers: DoubleArray,
    private val peaks: DoubleArray
) {
    val binCount: Int get() = powers.size
    val binWidthHz: Double get() = sampleRate.toDouble() / fftSize
    val nyquistHz: Double get() = sampleRate / 2.0

    fun frequencyHz(bin: Int): Double {
        require(bin in powers.indices)
        return bin.toDouble() * sampleRate / fftSize
    }

    fun binPower(bin: Int): Double = powers[bin]
    fun powerSpectralDensity(bin: Int): Double = powers[bin] / binWidthHz

    /** Estimate for a bin-centered tone, not an off-bin amplitude estimator. */
    fun binPeakAmplitude(bin: Int): Double = peaks[bin]

    /** Half-open [low, high), without sharing edge bins between adjacent bands. */
    fun bandPower(lowHz: Double, highHz: Double): Double {
        require(lowHz.isFinite() && highHz.isFinite())
        require(lowHz >= 0.0 && lowHz < highHz && highHz <= nyquistHz)
        var result = 0.0
        for (bin in powers.indices) {
            val frequency = frequencyHz(bin)
            if (frequency >= lowHz && frequency < highHz) result += powers[bin]
        }
        return result
    }

    /** Includes both DC and the Nyquist endpoint exactly once. */
    fun fullBandPower(): Double = powers.sum()

    fun bandRmsDbfs(lowHz: Double, highHz: Double): Double =
        powerToDbfs(bandPower(lowHz, highHz))

    fun fullBandRmsDbfs(): Double = powerToDbfs(fullBandPower())

    private fun powerToDbfs(power: Double): Double =
        if (power <= 1e-12) -120.0 else 10.0 * log10(power)
}
