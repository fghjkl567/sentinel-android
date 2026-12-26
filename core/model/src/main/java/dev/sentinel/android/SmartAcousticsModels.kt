package dev.sentinel.android

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ===================== 3.1 3-SECOND ROOM NOISE-FLOOR AUTO-CALIBRATOR =====================

enum class RoomNoiseCategory {
    QUIET,
    MODERATE,
    NOISY;

    fun label(isRussian: Boolean): String = when (this) {
        QUIET -> if (isRussian) "Тихое помещение" else "Quiet room"
        MODERATE -> if (isRussian) "Умеренный фон" else "Moderate ambient"
        NOISY -> if (isRussian) "Шумное помещение" else "Noisy environment"
    }
}

data class AcousticCalibrationResult(
    val sampleCount: Int,
    val medianFloorDbfs: Double,
    val p95FloorDbfs: Double,
    val recommendedAcousticThresholdDbfs: Float,
    val recommendedTriggerThresholdDbfs: Double,
    val roomCategory: RoomNoiseCategory
)

object AcousticAutoCalibrator {
    fun analyze(samplesDbfs: List<Double>): AcousticCalibrationResult? {
        val valid = samplesDbfs.filter { it.isFinite() && it in -100.0..0.0 }.sorted()
        if (valid.isEmpty()) return null

        val median = valid[valid.size / 2]
        val p95Idx = ((valid.size - 1) * 0.95).roundToInt().coerceIn(0, valid.lastIndex)
        val p95 = valid[p95Idx]

        // Recommend acoustic threshold ~10 dB above p95 ambient floor, snapped to 5 dB slider step [-60..-10]
        val rawAcoustic = (p95 + 10.0).coerceIn(-60.0, -10.0)
        val snappedAcoustic = ((rawAcoustic / 5.0).roundToInt() * 5).coerceIn(-60, -10).toFloat()

        // Recommend bark/peak trigger threshold ~12 dB above p95 ambient floor
        val triggerThreshold = (p95 + 12.0).coerceIn(-55.0, -10.0)

        val category = when {
            median <= -52.0 -> RoomNoiseCategory.QUIET
            median <= -38.0 -> RoomNoiseCategory.MODERATE
            else -> RoomNoiseCategory.NOISY
        }
        return AcousticCalibrationResult(
            sampleCount = valid.size,
            medianFloorDbfs = median,
            p95FloorDbfs = p95,
            recommendedAcousticThresholdDbfs = snappedAcoustic,
            recommendedTriggerThresholdDbfs = triggerThreshold,
            roomCategory = category
        )
    }
}

// ===================== 3.2 ADAPTIVE SPEECH-REACTIVE MASKING GAIN =====================

data class AdaptiveMaskingConfig(
    val enabled: Boolean = false,
    val minGain: Float = 0.22f,
    val maxGain: Float = 0.78f,
    val speechLowDbfs: Double = -55.0,
    val speechHighDbfs: Double = -22.0,
    val attackAlpha: Float = 0.35f,
    val releaseAlpha: Float = 0.12f
) {
    val safeMinGain: Float get() = minGain.coerceIn(0.10f, NoiseGenerator.MAX_SAFE_GAIN)
    val safeMaxGain: Float get() = maxGain.coerceIn(safeMinGain, NoiseGenerator.MAX_SAFE_GAIN)
}

object AdaptiveMaskingController {
    /**
     * Zero-allocation smooth envelope follower for masking gain.
     * Fast attack when ambient speech rises, gentle release during pauses.
     */
    fun nextGain(
        currentGain: Float,
        ambientDbfs: Double?,
        config: AdaptiveMaskingConfig
    ): Float {
        if (!config.enabled || ambientDbfs == null || !ambientDbfs.isFinite()) {
            return currentGain.coerceIn(0.10f, NoiseGenerator.MAX_SAFE_GAIN)
        }
        val minG = config.safeMinGain
        val maxG = config.safeMaxGain
        val span = (config.speechHighDbfs - config.speechLowDbfs).coerceAtLeast(1.0)
        val normalized = ((ambientDbfs - config.speechLowDbfs) / span).coerceIn(0.0, 1.0).toFloat()
        val target = minG + (maxG - minG) * normalized
        val alpha = if (target > currentGain) config.attackAlpha else config.releaseAlpha
        val smoothed = currentGain + (target - currentGain) * alpha.coerceIn(0.05f, 1.0f)
        return smoothed.coerceIn(minG, maxG)
    }
}

// ===================== 3.3 ULTRASONIC SIGNAL CLASSIFIER (PSU/DISPLAY vs FSK BEACON) =====================

enum class UltrasonicClassification {
    PSU_OR_DISPLAY_INTERFERENCE,
    MODULATED_FSK_BEACON,
    IMPULSIVE_TRANSIENT,
    UNDETERMINED
}

data class UltrasonicPeakSample(
    val frequencyHz: Double,
    val snrDb: Double,
    val timestampMs: Long
)

data class UltrasonicClassificationReport(
    val classification: UltrasonicClassification,
    val confidencePercent: Int,
    val frequencyDriftHz: Double,
    val snrStdDb: Double,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String
)

object UltrasonicSignalClassifier {
    /**
     * Zero-allocation hot-path classifier for fixed ring buffers inside background monitoring.
     * Classifies [count] samples stored in chronological order in [frequenciesHz] and [snrsDb].
     */
    fun classifyArrays(
        frequenciesHz: DoubleArray,
        snrsDb: DoubleArray,
        count: Int,
        signalKindHint: BeaconSignalKind? = null
    ): UltrasonicClassification {
        val n = count.coerceAtMost(minOf(frequenciesHz.size, snrsDb.size))
        if (n < 3) return UltrasonicClassification.IMPULSIVE_TRANSIENT

        var minF = Double.POSITIVE_INFINITY
        var maxF = Double.NEGATIVE_INFINITY
        var sumSnr = 0.0
        var hopCount = 0
        for (i in 0 until n) {
            val f = frequenciesHz[i]
            if (f < minF) minF = f
            if (f > maxF) maxF = f
            sumSnr += snrsDb[i]
            if (i > 0 && abs(f - frequenciesHz[i - 1]) >= 55.0) {
                hopCount++
            }
        }
        val driftHz = (maxF - minF).coerceAtLeast(0.0)
        val meanSnr = sumSnr / n
        var varSum = 0.0
        for (i in 0 until n) {
            val d = snrsDb[i] - meanSnr
            varSum += d * d
        }
        val snrStd = sqrt(varSum / n)

        // Check whether the most recent tail (last 3+ frames) settled onto a steady carrier (<= 2 FFT bins @ 48k/2048 = 47 Hz)
        var tailMin = Double.POSITIVE_INFINITY
        var tailMax = Double.NEGATIVE_INFINITY
        val tailStart = (n - 3).coerceAtLeast(0)
        for (i in tailStart until n) {
            val f = frequenciesHz[i]
            if (f < tailMin) tailMin = f
            if (f > tailMax) tailMax = f
        }
        val tailDriftHz = (tailMax - tailMin).coerceAtLeast(0.0)

        return when {
            (driftHz >= 120.0 && hopCount >= 2) || (driftHz >= 65.0 && hopCount >= 2 && tailDriftHz > 50.0) ->
                UltrasonicClassification.MODULATED_FSK_BEACON
            signalKindHint == BeaconSignalKind.MODULATED_BEACON && driftHz >= 120.0 && tailDriftHz > 50.0 ->
                UltrasonicClassification.MODULATED_FSK_BEACON
            n >= 4 && ((driftHz <= 55.0 && snrStd <= 6.5) || (tailDriftHz <= 50.0 && hopCount <= 1)) ->
                UltrasonicClassification.PSU_OR_DISPLAY_INTERFERENCE
            else -> UltrasonicClassification.UNDETERMINED
        }
    }

    fun classify(
        history: List<UltrasonicPeakSample>,
        signalKindHint: BeaconSignalKind? = null
    ): UltrasonicClassificationReport {
        if (history.size < 3) {
            return UltrasonicClassificationReport(
                classification = UltrasonicClassification.IMPULSIVE_TRANSIENT,
                confidencePercent = 55,
                frequencyDriftHz = 0.0,
                snrStdDb = 0.0,
                titleRu = "Кратковременный импульс / сбор данных",
                titleEn = "Brief transient / collecting frames",
                detailRu = "Пока зафиксировано мало кадров (${history.size}). Подождите 2–3 секунды, чтобы отличить наводку электроники от модулированного УЗ-маяка.",
                detailEn = "Too few frames (${history.size}) yet. Wait 2–3 seconds to distinguish electronics hum from a modulated ultrasonic beacon."
            )
        }

        var minF = Double.POSITIVE_INFINITY
        var maxF = Double.NEGATIVE_INFINITY
        var sumSnr = 0.0
        for (sample in history) {
            if (sample.frequencyHz < minF) minF = sample.frequencyHz
            if (sample.frequencyHz > maxF) maxF = sample.frequencyHz
            sumSnr += sample.snrDb
        }
        val driftHz = (maxF - minF).coerceAtLeast(0.0)
        val meanSnr = sumSnr / history.size
        var varSum = 0.0
        for (sample in history) {
            val d = sample.snrDb - meanSnr
            varSum += d * d
        }
        val snrStd = sqrt(varSum / history.size)

        // Check for distinct frequency hops (FSK-like shifts)
        var hopCount = 0
        for (i in 1 until history.size) {
            if (abs(history[i].frequencyHz - history[i - 1].frequencyHz) >= 35.0) {
                hopCount++
            }
        }

        return when {
            signalKindHint == BeaconSignalKind.MODULATED_BEACON || (driftHz >= 45.0 && hopCount >= 2) -> {
                val conf = (72 + (hopCount * 5).coerceAtMost(23)).coerceAtMost(95)
                UltrasonicClassificationReport(
                    classification = UltrasonicClassification.MODULATED_FSK_BEACON,
                    confidencePercent = conf,
                    frequencyDriftHz = driftHz,
                    snrStdDb = snrStd,
                    titleRu = "Похоже на модулированный УЗ-пакет (FSK/маяк)",
                    titleEn = "Likely modulated ultrasonic packet (FSK/beacon)",
                    detailRu = "Частота пика скачкообразно смещается (Δf ≈ ${driftHz.roundToInt()} Гц, переходов: $hopCount). Такой профиль характерен для УЗ-маяков передачи данных (а не ровной наводки блока питания).",
                    detailEn = "Peak frequency hops across tones (Δf ≈ ${driftHz.roundToInt()} Hz, shifts: $hopCount). This profile matches ultrasonic data beacons rather than steady power-supply hum."
                )
            }
            driftHz <= 20.0 && snrStd <= 2.8 && history.size >= 4 -> {
                val conf = (78 + ((20.0 - driftHz) * 0.7).roundToInt()).coerceIn(75, 94)
                UltrasonicClassificationReport(
                    classification = UltrasonicClassification.PSU_OR_DISPLAY_INTERFERENCE,
                    confidencePercent = conf,
                    frequencyDriftHz = driftHz,
                    snrStdDb = snrStd,
                    titleRu = "Похоже на наводку БП / экрана (ровная несущая)",
                    titleEn = "Likely PSU / display interference (steady carrier)",
                    detailRu = "Устойчивая монотонная частота без модуляции (Δf ≈ ${driftHz.roundToInt()} Гц, σ ≈ ${"%.1f".format(java.util.Locale.US, snrStd)} dB). Обычно это блок питания, LED-лампа, монитор или инвертор.",
                    detailEn = "Steady unmodulated carrier (Δf ≈ ${driftHz.roundToInt()} Hz, σ ≈ ${"%.1f".format(java.util.Locale.US, snrStd)} dB). Commonly caused by power adapters, LED drivers, displays or inverters."
                )
            }
            else -> UltrasonicClassificationReport(
                classification = UltrasonicClassification.UNDETERMINED,
                confidencePercent = 60,
                frequencyDriftHz = driftHz,
                snrStdDb = snrStd,
                titleRu = "Смешанный / нестабильный ВЧ-сигнал",
                titleEn = "Mixed / unstable HF signal",
                detailRu = "Разброс частоты Δf ≈ ${driftHz.roundToInt()} Гц, σ ≈ ${"%.1f".format(java.util.Locale.US, snrStd)} dB. Переместитесь по комнате и сравните уровень в другой точке.",
                detailEn = "Frequency spread Δf ≈ ${driftHz.roundToInt()} Hz, σ ≈ ${"%.1f".format(java.util.Locale.US, snrStd)} dB. Move to another spot in the room to verify directionality."
            )
        }
    }
}
