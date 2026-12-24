package dev.sentinel.android

import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class UltrasonicBandPreset(
    val minHz: Double,
    val maxHz: Double,
    val labelRu: String,
    val labelEn: String
) {
    STANDARD_17_5_20_0(17_500.0, 20_000.0, "17,5–20,0 кГц", "17.5–20.0 kHz"),
    TRACKER_17_8_20_0(17_800.0, 20_000.0, "17,8–20,0 кГц", "17.8–20.0 kHz"),
    UPPER_18_0_20_5(18_000.0, 20_500.0, "18,0–20,5 кГц", "18.0–20.5 kHz"),
    WIDE_17_5_21_5(17_500.0, 21_500.0, "17,5–21,5 кГц", "17.5–21.5 kHz");

    fun next(): UltrasonicBandPreset = when (this) {
        STANDARD_17_5_20_0 -> TRACKER_17_8_20_0
        TRACKER_17_8_20_0 -> UPPER_18_0_20_5
        UPPER_18_0_20_5 -> WIDE_17_5_21_5
        WIDE_17_5_21_5 -> STANDARD_17_5_20_0
    }

    fun label(isRussian: Boolean): String = if (isRussian) labelRu else labelEn
}

enum class CalibrationTonePreset(val frequencyHz: Double, val label: String) {
    TONE_440_HZ(440.0, "440 Hz"),
    TONE_1000_HZ(1_000.0, "1 kHz"),
    TONE_4000_HZ(4_000.0, "4 kHz"),
    TONE_8000_HZ(8_000.0, "8 kHz"),
    TONE_12000_HZ(12_000.0, "12 kHz");

    fun next(): CalibrationTonePreset = when (this) {
        TONE_440_HZ -> TONE_1000_HZ
        TONE_1000_HZ -> TONE_4000_HZ
        TONE_4000_HZ -> TONE_8000_HZ
        TONE_8000_HZ -> TONE_12000_HZ
        TONE_12000_HZ -> TONE_440_HZ
    }
}

object CalibrationToneGenerator {
    const val MIN_AUDIBLE_TEST_HZ = 200.0
    const val MAX_AUDIBLE_TEST_HZ = 14_000.0
    const val MAX_SAFE_TONE_AMPLITUDE = 0.30f

    /**
     * Fills [out] in place with a smooth, safe, strictly audible calibration sine tone (no allocations).
     * Never emits ultrasonic frequencies (ADR-04).
     */
    fun fillPcm16(
        out: ShortArray,
        sampleRateHz: Int,
        frequencyHz: Double,
        amplitude: Float = 0.25f
    ) {
        require(sampleRateHz >= 16_000) { "Sample rate must be >= 16 kHz" }
        require(frequencyHz in MIN_AUDIBLE_TEST_HZ..MAX_AUDIBLE_TEST_HZ) {
            "Calibration tone must stay strictly within audible band $MIN_AUDIBLE_TEST_HZ..$MAX_AUDIBLE_TEST_HZ Hz"
        }
        val safeAmp = amplitude.coerceIn(0.02f, MAX_SAFE_TONE_AMPLITUDE).toDouble()
        val fadeSamples = minOf((sampleRateHz * 0.015).toInt().coerceAtLeast(1), out.size / 4)
        val step = 2.0 * PI * frequencyHz / sampleRateHz
        for (i in out.indices) {
            val env = when {
                i < fadeSamples -> 0.5 - 0.5 * cos(PI * i / fadeSamples)
                i >= out.size - fadeSamples -> 0.5 - 0.5 * cos(PI * (out.size - 1 - i) / fadeSamples)
                else -> 1.0
            }
            val sample = (sin(step * i) * safeAmp * env * 32767.0).roundToInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}

data class AudioInputResponseReport(
    val sampleRateHz: Int,
    val nyquistHz: Int,
    val maxBandHz: Int,
    val ultrasonicBandReachable: Boolean,
    val sourceLabel: String,
    val hardwareNearUltrasoundSupported: Boolean? = null
) {
    val ultrasonicAnalysisPermitted: Boolean
        get() = ultrasonicBandReachable && hardwareNearUltrasoundSupported != false

    fun summary(isRussian: Boolean): String = if (isRussian) {
        val hwNote = when (hardwareNearUltrasoundSupported) {
            true -> "Система заявляет поддержку near-ultrasound на микрофоне, но фактическая АЧХ >16–18 кГц зависит от капсулы и тракта."
            false -> "Аппаратная поддержка near-ultrasound не заявлена — анализ УЗ-маяков автоматически отключён."
            null -> "Частота позволяет анализ УЗ-бинов, но высокая частота дискретизации не гарантирует чувствительности >16–18 кГц."
        }
        "Аудиовход: $sampleRateHz Гц (Найквист $nyquistHz Гц, полосы до $maxBandHz Гц, источник $sourceLabel). " +
            (if (ultrasonicBandReachable) hwNote
            else "Текущая частота ниже порога анализа УЗ-маяков (нужно >= 44,1 кГц).")
    } else {
        val hwNote = when (hardwareNearUltrasoundSupported) {
            true -> "The device reports near-ultrasound microphone support, though real >16–18 kHz sensitivity still depends on hardware."
            false -> "Hardware near-ultrasound support is reported unavailable — ultrasonic beacon analysis is disabled."
            null -> "Sample rate covers ultrasonic bins, but high sample rate does not guarantee real >16–18 kHz sensitivity."
        }
        "Audio input: $sampleRateHz Hz (Nyquist $nyquistHz Hz, bands up to $maxBandHz Hz, source $sourceLabel). " +
            (if (ultrasonicBandReachable) hwNote
            else "Sample rate is below ultrasonic beacon threshold (>= 44.1 kHz required).")
    }

    fun lowFrequencySummary(isRussian: Boolean): String = if (isRussian) {
        "Низкие частоты и инфразвук: встроенные MEMS-микрофоны и голосовой тракт Android применяют фильтр верхних частот (ФВЧ ~50–120 Гц). " +
            "Полосы < 80 Гц сильно ослаблены, а инфразвук (< 20 Гц) находится вне рабочего диапазона датчика и не оценивается."
    } else {
        "Low frequencies & infrasound: built-in MEMS microphones and Android's audio path apply a high-pass filter (HPF ~50–120 Hz). " +
            "Energy below 80 Hz is attenuated and infrasound (< 20 Hz) lies outside the sensor's reliable range and is not claimed."
    }

    companion object {
        fun build(
            sampleRateHz: Int,
            sourceLabel: String,
            band: UltrasonicBandPreset,
            hardwareNearUltrasoundSupported: Boolean? = null
        ): AudioInputResponseReport {
            val nyquist = sampleRateHz / 2
            return AudioInputResponseReport(
                sampleRateHz = sampleRateHz,
                nyquistHz = nyquist,
                maxBandHz = SpectrumAnalyzer.maxFrequency(sampleRateHz),
                ultrasonicBandReachable = sampleRateHz >= UltrasonicBeaconDetector.MIN_SAMPLE_RATE_HZ && nyquist > band.minHz + 250.0,
                sourceLabel = sourceLabel,
                hardwareNearUltrasoundSupported = hardwareNearUltrasoundSupported
            )
        }
    }
}

data class MicrophoneResponseAssessment(
    val lowBandDbfs: Double?,
    val midReferenceDbfs: Double?,
    val highBandDbfs: Double?,
    val ultrasonicBandDbfs: Double?,
    val highPassRollOffDb: Double?,
    val highFreqRollOffDb: Double?,
    val ultrasonicVerifiable: Boolean
) {
    fun summary(isRussian: Boolean): String {
        val locale = Locale.US
        val hpfText = highPassRollOffDb?.let { "%.1f dB".format(locale, it) }
            ?: if (isRussian) "н/д" else "n/a"
        val hfText = highFreqRollOffDb?.let { "%.1f dB".format(locale, it) }
            ?: if (isRussian) "н/д" else "n/a"
        return if (isRussian) {
            "Оценка АЧХ тракта (относительно СЧ): спад НЧ/ФВЧ $hpfText · спад ВЧ $hfText. " +
                (if (ultrasonicVerifiable) "Для проверки реальной чувствительности >17,5 кГц нужен внешний эталонный генератор — динамик телефона сам режет УЗ."
                else "УЗ-диапазон вне подтверждённого рабочего диапазона микрофона/частоты дискретизации.")
        } else {
            "Path response estimate (vs mid-band): LF/HPF roll-off $hpfText · HF roll-off $hfText. " +
                (if (ultrasonicVerifiable) "Verifying true >17.5 kHz sensitivity requires an external reference source; phone speakers attenuate ultrasound."
                else "Ultrasonic band is outside the supported microphone/sample-rate range.")
        }
    }
}

object MicrophoneResponseEvaluator {
    /**
     * Derives a non-destructive relative response estimate from observed spectrum bands (Pure Kotlin).
     * Never claims calibrated SPL or ultrasonic capability from sample rate alone.
     */
    fun evaluate(
        sampleRateHz: Int,
        bandLabels: List<String>,
        spectrumDbfs: List<Double>,
        hardwareNearUltrasoundSupported: Boolean?
    ): MicrophoneResponseAssessment {
        val pairs = bandLabels.zip(spectrumDbfs)
        val low = pairs.firstOrNull { it.first.startsWith("80") || it.first.startsWith("100") }?.second
            ?: pairs.firstOrNull()?.second
        val mid = pairs.firstOrNull { it.first.contains("1k") || it.first.contains("1000") || it.first.contains("500") }?.second
            ?: pairs.getOrNull(pairs.size / 2)?.second
        val high = pairs.lastOrNull { it.first.contains("8k") || it.first.contains("10k") || it.first.contains("12k") || it.first.contains("14k") }?.second
            ?: pairs.getOrNull((pairs.size - 2).coerceAtLeast(0))?.second
        val ultra = pairs.lastOrNull { it.first.contains("17") || it.first.contains("18") || it.first.contains("20k") }?.second

        val hpfRollOff = if (low != null && mid != null) low - mid else null
        val hfRollOff = if (high != null && mid != null) high - mid else null
        val ultrasonicVerifiable = sampleRateHz >= UltrasonicBeaconDetector.MIN_SAMPLE_RATE_HZ &&
            hardwareNearUltrasoundSupported != false &&
            ultra != null
        return MicrophoneResponseAssessment(
            lowBandDbfs = low,
            midReferenceDbfs = mid,
            highBandDbfs = high,
            ultrasonicBandDbfs = if (ultrasonicVerifiable) ultra else null,
            highPassRollOffDb = hpfRollOff,
            highFreqRollOffDb = hfRollOff,
            ultrasonicVerifiable = ultrasonicVerifiable
        )
    }
}

data class SpectrogramSnapshotData(
    val generatedAtIso: String,
    val isRussian: Boolean,
    val sampleRateHz: Int,
    val fftWindow: FftWindowFunction,
    val ultrasonicBand: UltrasonicBandPreset,
    val dbfs: Double?,
    val baselineDbfs: Double?,
    val thresholdDbfs: Int,
    val peakDbfs: Double?,
    val crossings: Int,
    val bandLabels: List<String>,
    val spectrumDbfs: List<Double>,
    val peakHoldDbfs: List<Double>,
    val waterfallFrameCount: Int,
    val sourceName: String?
)

object SpectrogramSnapshotFormatter {
    fun formatMarkdown(data: SpectrogramSnapshotData): String {
        val locale = Locale.US
        return buildString {
            appendLine(if (data.isRussian) "# Снимок спектрограммы Sentinel (без сырого аудио)" else "# Sentinel Spectrogram Snapshot (no raw audio)")
            appendLine()
            appendLine("- Timestamp (UTC): ${data.generatedAtIso}")
            appendLine("- Sample rate: ${data.sampleRateHz} Hz (Nyquist ${data.sampleRateHz / 2} Hz)")
            appendLine("- FFT window: ${data.fftWindow.name}")
            appendLine("- Ultrasonic band: ${data.ultrasonicBand.label(data.isRussian)}")
            data.sourceName?.let { appendLine("- Audio source: $it") }
            data.dbfs?.let { appendLine("- Last RMS: ${"%.1f".format(locale, it)} dBFS") }
            data.baselineDbfs?.let { appendLine("- Calibrated room floor: ${"%.1f".format(locale, it)} dBFS") }
            appendLine("- Threshold: ${data.thresholdDbfs} dBFS (crossings: ${data.crossings})")
            data.peakDbfs?.let { appendLine("- Peak RMS: ${"%.1f".format(locale, it)} dBFS") }
            appendLine("- Waterfall frames captured: ${data.waterfallFrameCount}")
            appendLine()
            appendLine(if (data.isRussian) "## Полосы спектра (dBFS)" else "## Spectrum bands (dBFS)")
            data.bandLabels.zip(data.spectrumDbfs).forEachIndexed { idx, (label, value) ->
                val peakPart = data.peakHoldDbfs.getOrNull(idx)?.let { " (peak ${"%.1f".format(locale, it)})" } ?: ""
                appendLine("- $label Hz: ${"%.1f".format(locale, value)} dBFS$peakPart")
            }
            appendLine()
            appendLine(
                if (data.isRussian) {
                    "_Содержит только производные спектральные уровни. Сырые отсчёты PCM не сохраняются._"
                } else {
                    "_Contains derived spectral levels only. Raw PCM audio samples are never persisted._"
                }
            )
        }
    }
}
