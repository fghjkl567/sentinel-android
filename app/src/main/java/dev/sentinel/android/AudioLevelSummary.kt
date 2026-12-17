package dev.sentinel.android

/** Session-only RMS summary. A 3 dB hysteresis avoids counting threshold chatter. */
internal data class AudioLevelSummary(
    val peakDbfs: Double? = null,
    val crossings: Int = 0,
    private val aboveThreshold: Boolean = false
) {
    fun observe(dbfs: Double, threshold: Double): AudioLevelSummary {
        require(dbfs.isFinite() && dbfs in -120.0..0.0)
        require(threshold.isFinite() && threshold in -60.0..-10.0)
        val crossed = !aboveThreshold && dbfs >= threshold
        val active = if (aboveThreshold) dbfs > threshold - 3.0 else crossed
        return AudioLevelSummary(
            peakDbfs = maxOf(peakDbfs ?: dbfs, dbfs),
            crossings = if (crossed && crossings < Int.MAX_VALUE) crossings + 1 else crossings,
            aboveThreshold = active
        )
    }
}
