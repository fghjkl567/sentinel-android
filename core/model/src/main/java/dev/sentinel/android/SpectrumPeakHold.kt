package dev.sentinel.android

import kotlin.math.max

class SpectrumPeakHold {
    private var peaks: DoubleArray = DoubleArray(0)

    fun update(bands: List<Double>): List<Double> {
        if (bands.isEmpty()) return emptyList()
        if (peaks.size != bands.size) {
            peaks = DoubleArray(bands.size) { bands[it] }
        } else {
            for (i in bands.indices) {
                peaks[i] = max(peaks[i], bands[i])
            }
        }
        return peaks.toList()
    }

    fun current(): List<Double> = peaks.toList()

    fun reset() {
        peaks = DoubleArray(0)
    }
}
