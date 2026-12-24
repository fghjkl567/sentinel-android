package dev.sentinel.android

data class NoiseFloorState(
    val durationSec: Int = DEFAULT_DURATION_SEC,
    val isCalibrating: Boolean = false,
    val progress: Float = 0f,
    val baselineDbfs: Double? = null,
    val sampleCount: Int = 0
) {
    fun deltaDb(currentDbfs: Double?): Double? {
        val base = baselineDbfs ?: return null
        val cur = currentDbfs ?: return null
        if (!base.isFinite() || !cur.isFinite()) return null
        return cur - base
    }

    companion object {
        const val DEFAULT_DURATION_SEC = 5
        val DURATION_OPTIONS_SEC = listOf(3, 5, 10, 15, 30)
    }
}

class NoiseFloorCalibrator(initialDurationSec: Int = NoiseFloorState.DEFAULT_DURATION_SEC) {
    private var durationSec: Int = initialDurationSec.coerceIn(1, 60)
    private var startedAtMs: Long? = null
    private var baselineDbfs: Double? = null
    private val samples = ArrayList<Double>()

    fun setDurationSec(seconds: Int): NoiseFloorState {
        if (startedAtMs != null) return snapshot(startedAtMs!!)
        durationSec = seconds.coerceIn(1, 60)
        return snapshot(0L)
    }

    fun cycleDuration(): NoiseFloorState {
        val options = NoiseFloorState.DURATION_OPTIONS_SEC
        val idx = options.indexOf(durationSec).let { if (it < 0) 0 else (it + 1) % options.size }
        return setDurationSec(options[idx])
    }

    fun start(nowMs: Long): NoiseFloorState {
        samples.clear()
        startedAtMs = nowMs
        return NoiseFloorState(
            durationSec = durationSec,
            isCalibrating = true,
            progress = 0f,
            baselineDbfs = baselineDbfs,
            sampleCount = 0
        )
    }

    fun observe(dbfs: Double, nowMs: Long): NoiseFloorState {
        val start = startedAtMs ?: return snapshot(nowMs)
        if (dbfs.isFinite() && dbfs in -120.0..0.0 && samples.size < MAX_SAMPLES) {
            samples += dbfs
        }
        val elapsedMs = (nowMs - start).coerceAtLeast(0L)
        val totalMs = durationSec * 1000L
        val progress = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        if (elapsedMs >= totalMs && samples.isNotEmpty()) {
            baselineDbfs = median(samples)
            startedAtMs = null
            return NoiseFloorState(
                durationSec = durationSec,
                isCalibrating = false,
                progress = 1f,
                baselineDbfs = baselineDbfs,
                sampleCount = samples.size
            )
        }
        return NoiseFloorState(
            durationSec = durationSec,
            isCalibrating = true,
            progress = progress,
            baselineDbfs = baselineDbfs,
            sampleCount = samples.size
        )
    }

    fun cancel(): NoiseFloorState {
        startedAtMs = null
        samples.clear()
        return NoiseFloorState(
            durationSec = durationSec,
            isCalibrating = false,
            progress = 0f,
            baselineDbfs = baselineDbfs,
            sampleCount = 0
        )
    }

    fun clearAll(): NoiseFloorState {
        startedAtMs = null
        baselineDbfs = null
        samples.clear()
        return NoiseFloorState(durationSec = durationSec)
    }

    private fun snapshot(nowMs: Long): NoiseFloorState {
        val start = startedAtMs
        val progress = if (start == null) 0f
        else ((nowMs - start).coerceAtLeast(0L).toFloat() / (durationSec * 1000f)).coerceIn(0f, 1f)
        return NoiseFloorState(
            durationSec = durationSec,
            isCalibrating = start != null,
            progress = progress,
            baselineDbfs = baselineDbfs,
            sampleCount = samples.size
        )
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    companion object {
        private const val MAX_SAMPLES = 1024
    }
}
