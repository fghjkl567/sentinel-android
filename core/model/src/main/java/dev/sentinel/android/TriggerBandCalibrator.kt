package dev.sentinel.android

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Zero-allocation per-band acoustic floor extractor for Sentinel's 3 independent triggers:
 * - Broadband RMS (provided directly from frame dBFS)
 * - Bark band (300..2500 Hz)
 * - Ultrasonic / HF band (17.5..21.5 kHz) median/percentile floor, IQR spread, and top narrowband peak
 */
object BandNoiseExtractor {
    const val BARK_MIN_HZ = 300.0
    const val BARK_MAX_HZ = 2_500.0
    const val HF_MIN_HZ = UltrasonicBeaconDetector.MIN_BEACON_HZ
    const val HF_MAX_HZ = UltrasonicBeaconDetector.MAX_BEACON_HZ
    const val SCRATCH_CAPACITY = 512

    /** Reusable mutable output holder to avoid per-frame allocations inside audio loops. */
    class ReusableBandMetrics {
        var barkBandDbfs: Double = Double.NaN
        var hfFloorDbfs: Double = Double.NaN
        var hfSpreadDb: Double = Double.NaN
        var hfPeakHz: Double = Double.NaN
        var hfPeakDbfs: Double = Double.NaN
        var hfPeakSnrDb: Double = Double.NaN

        fun reset() {
            barkBandDbfs = Double.NaN
            hfFloorDbfs = Double.NaN
            hfSpreadDb = Double.NaN
            hfPeakHz = Double.NaN
            hfPeakDbfs = Double.NaN
            hfPeakSnrDb = Double.NaN
        }
    }

    /**
     * Populates [out] using [hfScratch] without heap allocations.
     */
    fun extractInto(
        spectrum: NormalizedSpectrum?,
        hfScratch: DoubleArray,
        out: ReusableBandMetrics
    ) {
        out.reset()
        if (spectrum == null || spectrum.binCount <= 2) return

        // 1. Bark band (300..2500 Hz) integrated power -> dBFS
        var barkPower = 0.0
        var barkBins = 0
        for (bin in 1 until spectrum.binCount) {
            val hz = spectrum.frequencyHz(bin)
            if (hz > BARK_MAX_HZ) break
            if (hz >= BARK_MIN_HZ) {
                barkPower += spectrum.binPower(bin)
                barkBins += 1
            }
        }
        if (barkBins > 0) {
            out.barkBandDbfs = powerToDbfs(barkPower)
        }

        // 2. Ultrasonic / HF band (17.5..21.5 kHz) floor, spread, and peak (requires >= 44.1 kHz)
        if (spectrum.sampleRate < UltrasonicBeaconDetector.MIN_SAMPLE_RATE_HZ) return
        val upperHz = minOf(HF_MAX_HZ, spectrum.nyquistHz - 250.0)
        if (upperHz <= HF_MIN_HZ) return

        var hfCount = 0
        var bestPeakDbfs = -140.0
        var bestPeakHz = Double.NaN
        for (bin in 1 until spectrum.binCount) {
            val hz = spectrum.frequencyHz(bin)
            if (hz < HF_MIN_HZ) continue
            if (hz > upperHz) break
            val binDbfs = powerToDbfs(spectrum.binPower(bin))
            if (binDbfs > bestPeakDbfs) {
                bestPeakDbfs = binDbfs
                bestPeakHz = hz
            }
            if (hfCount < hfScratch.size) {
                hfScratch[hfCount] = binDbfs
                hfCount += 1
            }
        }
        if (hfCount < 6) return

        // In-place insertion sort on hfScratch[0 until hfCount] (zero allocations; ~170 bins at 48 kHz)
        for (i in 1 until hfCount) {
            val key = hfScratch[i]
            var j = i - 1
            while (j >= 0 && hfScratch[j] > key) {
                hfScratch[j + 1] = hfScratch[j]
                j -= 1
            }
            hfScratch[j + 1] = key
        }

        // Exclude top 3 narrowband bins so a steady PSU hum or beacon doesn't bias the HF noise floor
        val usable = (hfCount - 3).coerceAtLeast(3)
        val p25Idx = ((usable - 1) * 0.25).roundToInt().coerceIn(0, usable - 1)
        val p40Idx = ((usable - 1) * 0.40).roundToInt().coerceIn(0, usable - 1)
        val p75Idx = ((usable - 1) * 0.75).roundToInt().coerceIn(0, usable - 1)

        val floor = hfScratch[p40Idx]
        val spread = (hfScratch[p75Idx] - hfScratch[p25Idx]).coerceAtLeast(0.0)
        out.hfFloorDbfs = floor
        out.hfSpreadDb = spread
        if (bestPeakHz.isFinite()) {
            out.hfPeakHz = bestPeakHz
            out.hfPeakDbfs = bestPeakDbfs
            out.hfPeakSnrDb = bestPeakDbfs - floor
        }
    }

    private fun powerToDbfs(power: Double): Double =
        if (power <= 1e-12) -120.0 else 10.0 * log10(power)
}

/**
 * Pure-Kotlin anti-spam lift tracker using fixed-size ring buffers (zero allocations in hot path).
 * When a non-security ambient trigger (broadband peak or bark) fires >= [BURST_TRIGGER_COUNT]
 * times inside [WINDOW_MS], gently lifts its threshold by +2 dB per burst step (up to +8 dB),
 * and decays smoothly back to 0 dB after [QUIET_DECAY_MS] of calm.
 */
class TriggerAntiSpamTracker(
    private val windowMs: Long = WINDOW_MS,
    private val quietDecayMs: Long = QUIET_DECAY_MS
) {
    private val firingTimes = LongArray(RING_SIZE)
    private var count = 0
    private var head = 0
    private var lastFiringMs = Long.MIN_VALUE
    private var lastDecayMs = Long.MIN_VALUE
    private var currentLiftDb = 0.0

    fun reset() {
        count = 0
        head = 0
        lastFiringMs = Long.MIN_VALUE
        lastDecayMs = Long.MIN_VALUE
        currentLiftDb = 0.0
    }

    fun recordFiring(nowMs: Long): Double {
        firingTimes[head] = nowMs
        head = (head + 1) % RING_SIZE
        if (count < RING_SIZE) count += 1
        lastFiringMs = nowMs
        lastDecayMs = nowMs

        val cutoff = nowMs - windowMs
        var recentCount = 0
        for (i in 0 until count) {
            if (firingTimes[i] >= cutoff) recentCount += 1
        }
        if (recentCount >= BURST_TRIGGER_COUNT) {
            currentLiftDb = (currentLiftDb + LIFT_STEP_DB).coerceAtMost(MAX_LIFT_DB)
            // Clear ring so the next step requires another burst series
            count = 0
            head = 0
        }
        return currentLiftDb
    }

    fun evaluateLiftDb(nowMs: Long): Double {
        if (currentLiftDb <= 0.0) return 0.0
        val refMs = if (lastDecayMs != Long.MIN_VALUE) lastDecayMs else lastFiringMs
        if (refMs != Long.MIN_VALUE && nowMs > refMs) {
            val elapsed = nowMs - refMs
            if (elapsed >= quietDecayMs) {
                val steps = (elapsed / quietDecayMs).toInt().coerceAtLeast(1)
                currentLiftDb = (currentLiftDb - steps * LIFT_STEP_DB).coerceAtLeast(0.0)
                lastDecayMs = nowMs
            }
        }
        return currentLiftDb
    }

    companion object {
        private const val RING_SIZE = 8
        const val BURST_TRIGGER_COUNT = 3
        const val WINDOW_MS = 5 * 60_000L
        const val QUIET_DECAY_MS = 10 * 60_000L
        const val LIFT_STEP_DB = 2.0
        const val MAX_LIFT_DB = 8.0
    }
}

data class TriggerBandCalibrationResult(
    val sampleCount: Int,
    val broadbandFloorDbfs: Double?,
    val barkBandFloorDbfs: Double?,
    val hfFloorDbfs: Double?,
    val hfSpreadDb: Double?,
    val recommendedPeakThresholdDbfs: Double,
    val recommendedBarkThresholdDbfs: Double,
    val recommendedUsMinPeakDbfs: Double,
    val recommendedUsMinSnrDb: Double,
    val detectedSteadyHumFrequenciesHz: List<Double>
)

/**
 * 10-second Room Trigger Calibration session that measures all 3 trigger bands simultaneously
 * (broadband, 300–2500 Hz bark band, 17.5–21.5 kHz HF band) and clusters persistent steady
 * PSU/display HF tones so the user can add them to IGNORE beacon_rules in one tap.
 */
class TriggerBandCalibrationSession(
    private val defenseLevel: AutoTriggerDefenseLevel = AutoTriggerDefenseLevel.BALANCED_MASKING
) {
    private val broadbandSamples = ArrayList<Double>(128)
    private val barkSamples = ArrayList<Double>(128)
    private val hfFloorSamples = ArrayList<Double>(128)
    private val hfSpreadSamples = ArrayList<Double>(128)
    private val hfPeakSamplesHz = ArrayList<Double>(128)
    private val scratch = DoubleArray(BandNoiseExtractor.SCRATCH_CAPACITY)
    private val metrics = BandNoiseExtractor.ReusableBandMetrics()

    val sampleCount: Int get() = broadbandSamples.size

    fun addSample(dbfs: Double, spectrum: NormalizedSpectrum?) {
        if (dbfs.isFinite() && dbfs in -100.0..0.0) {
            broadbandSamples += dbfs
        }
        BandNoiseExtractor.extractInto(spectrum, scratch, metrics)
        if (metrics.barkBandDbfs.isFinite() && metrics.barkBandDbfs in -120.0..0.0) {
            barkSamples += metrics.barkBandDbfs
        }
        if (metrics.hfFloorDbfs.isFinite() && metrics.hfFloorDbfs in -120.0..0.0) {
            hfFloorSamples += metrics.hfFloorDbfs
        }
        if (metrics.hfSpreadDb.isFinite() && metrics.hfSpreadDb >= 0.0) {
            hfSpreadSamples += metrics.hfSpreadDb
        }
        if (metrics.hfPeakHz.isFinite() &&
            metrics.hfPeakSnrDb.isFinite() &&
            metrics.hfPeakSnrDb >= STEADY_HUM_MIN_SNR_DB &&
            metrics.hfPeakDbfs >= STEADY_HUM_MIN_PEAK_DBFS
        ) {
            hfPeakSamplesHz += metrics.hfPeakHz
        }
    }

    fun finish(): TriggerBandCalibrationResult {
        val bbFloor = percentile(broadbandSamples, 0.40)
        val barkFloor = percentile(barkSamples, 0.40)
        val hfFloor = percentile(hfFloorSamples, 0.40)
        val hfSpread = percentile(hfSpreadSamples, 0.50)

        val peakMargin = when (defenseLevel) {
            AutoTriggerDefenseLevel.MAX_SHIELD -> 10.0
            AutoTriggerDefenseLevel.BALANCED_MASKING -> 12.0
            AutoTriggerDefenseLevel.SILENT_NOTIFY -> 14.0
        }
        val recPeak = if (bbFloor != null) {
            (bbFloor + peakMargin).coerceIn(-45.0, -10.0).roundToInt().toDouble()
        } else -25.0

        val barkRef = barkFloor ?: bbFloor
        val barkMargin = when (defenseLevel) {
            AutoTriggerDefenseLevel.MAX_SHIELD -> 12.0
            AutoTriggerDefenseLevel.BALANCED_MASKING -> 14.0
            AutoTriggerDefenseLevel.SILENT_NOTIFY -> 16.0
        }
        val recBark = if (barkRef != null) {
            (barkRef + barkMargin).coerceIn(-32.0, -8.0).roundToInt().toDouble()
        } else -16.0

        val (recUsPeak, recUsSnr) = computeUltrasonicThresholds(
            hfFloorDbfs = hfFloor,
            hfSpreadDb = hfSpread,
            defenseLevel = defenseLevel
        )

        val humFreqs = detectSteadyHumClusters(
            peakSamplesHz = hfPeakSamplesHz,
            totalFrames = maxOf(hfFloorSamples.size, broadbandSamples.size)
        )

        return TriggerBandCalibrationResult(
            sampleCount = broadbandSamples.size,
            broadbandFloorDbfs = bbFloor,
            barkBandFloorDbfs = barkFloor,
            hfFloorDbfs = hfFloor,
            hfSpreadDb = hfSpread,
            recommendedPeakThresholdDbfs = recPeak,
            recommendedBarkThresholdDbfs = recBark,
            recommendedUsMinPeakDbfs = recUsPeak,
            recommendedUsMinSnrDb = recUsSnr,
            detectedSteadyHumFrequenciesHz = humFreqs
        )
    }

    companion object {
        private const val STEADY_HUM_MIN_SNR_DB = 10.0
        private const val STEADY_HUM_MIN_PEAK_DBFS = -85.0
        private const val HUM_CLUSTER_TOLERANCE_HZ = 120.0
        private const val HUM_MIN_PERSISTENCE_RATIO = 0.55

        fun computeUltrasonicThresholds(
            hfFloorDbfs: Double?,
            hfSpreadDb: Double?,
            defenseLevel: AutoTriggerDefenseLevel,
            noisyEnvironment: Boolean = false
        ): Pair<Double, Double> {
            val peakMargin = when (defenseLevel) {
                AutoTriggerDefenseLevel.MAX_SHIELD -> 10.0
                AutoTriggerDefenseLevel.BALANCED_MASKING -> 12.0
                AutoTriggerDefenseLevel.SILENT_NOTIFY -> 14.0
            }
            val minPeak = if (hfFloorDbfs != null && hfFloorDbfs.isFinite()) {
                (hfFloorDbfs + peakMargin)
                    .coerceIn(UltrasonicTriggerConfig.MIN_PEAK_DBFS + 5.0, -45.0)
                    .roundToInt()
                    .toDouble()
            } else {
                when {
                    defenseLevel == AutoTriggerDefenseLevel.MAX_SHIELD -> -82.0
                    noisyEnvironment -> -70.0
                    else -> -76.0
                }
            }

            val baseSnr = when (defenseLevel) {
                AutoTriggerDefenseLevel.MAX_SHIELD -> 12.0
                AutoTriggerDefenseLevel.BALANCED_MASKING -> if (noisyEnvironment) 15.0 else 13.0
                AutoTriggerDefenseLevel.SILENT_NOTIFY -> 15.0
            }
            val spreadBoost = if (hfSpreadDb != null && hfSpreadDb.isFinite()) {
                ((hfSpreadDb - 4.0) * 0.5).coerceIn(0.0, 6.0)
            } else 0.0
            val minSnr = (baseSnr + spreadBoost)
                .coerceIn(UltrasonicTriggerConfig.MIN_SNR_DB + 2.0, 24.0)
                .roundToInt()
                .toDouble()

            return minPeak to minSnr
        }

        private fun percentile(values: List<Double>, ratio: Double): Double? {
            if (values.isEmpty()) return null
            val sorted = values.sorted()
            val idx = ((sorted.size - 1) * ratio).roundToInt().coerceIn(0, sorted.lastIndex)
            return sorted[idx]
        }

        private fun detectSteadyHumClusters(
            peakSamplesHz: List<Double>,
            totalFrames: Int
        ): List<Double> {
            if (peakSamplesHz.size < 4 || totalFrames < 4) return emptyList()
            val minHits = (totalFrames * HUM_MIN_PERSISTENCE_RATIO).roundToInt().coerceAtLeast(3)
            val clusters = ArrayList<MutableList<Double>>()
            for (hz in peakSamplesHz) {
                val match = clusters.firstOrNull { cluster ->
                    val avg = cluster.sum() / cluster.size
                    abs(avg - hz) <= HUM_CLUSTER_TOLERANCE_HZ
                }
                if (match != null) {
                    match += hz
                } else {
                    clusters += mutableListOf(hz)
                }
            }
            return clusters
                .filter { it.size >= minHits }
                .map { c -> (c.sum() / c.size).roundToInt().toDouble() }
                .sorted()
                .take(4)
        }
    }
}
