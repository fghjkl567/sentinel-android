package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class HfWaveformMode {
    STEADY_TONE,
    FREQUENCY_SWEEP,
    PULSED_BURST;

    fun label(isRussian: Boolean): String = when (this) {
        STEADY_TONE -> if (isRussian) "Постоянный тон" else "Steady tone"
        FREQUENCY_SWEEP -> if (isRussian) "Свип-перебор полосы" else "Frequency sweep"
        PULSED_BURST -> if (isRussian) "Импульсный (3 Гц)" else "Pulsed burst (3 Hz)"
    }

    fun next(): HfWaveformMode = when (this) {
        STEADY_TONE -> FREQUENCY_SWEEP
        FREQUENCY_SWEEP -> PULSED_BURST
        PULSED_BURST -> STEADY_TONE
    }
}

enum class ExternalMediaTarget(
    val packageCandidates: List<String>,
    val labelRu: String,
    val labelEn: String
) {
    SYSTEM_MEDIA(emptyList(), "Системный медиаплеер", "System media player"),
    SPOTIFY(listOf("com.spotify.music"), "Spotify", "Spotify"),
    YANDEX_MUSIC(listOf("ru.yandex.music"), "Яндекс Музыка", "Yandex Music"),
    MTS_MUSIC(listOf("ru.mts.music.android", "ru.mts.music"), "МТС Музыка", "MTS Music"),
    VK_MUSIC(listOf("com.uma.musicvk", "com.vkontakte.android"), "VK Музыка", "VK Music"),
    FM_RADIO(
        listOf(
            "com.android.fmradio",
            "com.caf.fmradio",
            "com.miui.fm",
            "com.oplus.fmradio",
            "com.sec.android.app.fm",
            "com.motorola.fmplayer"
        ),
        "FM-Радио (если есть в телефоне)",
        "FM Radio (if supported)"
    );

    fun label(isRussian: Boolean): String = if (isRussian) labelRu else labelEn
}

enum class SurveillanceReactionAction {
    NOTIFY_ONLY,
    OPEN_AIRPLANE_MODE,
    MASKING_PINK_NOISE,
    MASKING_SPEECH_NOISE,
    MASKING_WHITE_NOISE,
    LOCAL_MUSIC_SAF,
    EXTERNAL_MEDIA_APP,
    HIGH_FREQ_SIGNAL;

    fun label(isRussian: Boolean): String = when (this) {
        NOTIFY_ONLY -> if (isRussian) "Только уведомление" else "Notify only"
        OPEN_AIRPLANE_MODE -> if (isRussian) "Авиарежим (быстрый переход)" else "Airplane mode (quick open)"
        MASKING_PINK_NOISE -> if (isRussian) "Включить розовый шум" else "Start pink noise"
        MASKING_SPEECH_NOISE -> if (isRussian) "Включить речеподобный шум" else "Start speech-shaped noise"
        MASKING_WHITE_NOISE -> if (isRussian) "Включить белый шум" else "Start white noise"
        LOCAL_MUSIC_SAF -> if (isRussian) "Включить свою музыку (SAF)" else "Play local music (SAF)"
        EXTERNAL_MEDIA_APP -> if (isRussian) "Запустить музыку / радио" else "Launch music app / FM radio"
        HIGH_FREQ_SIGNAL -> if (isRussian) "ВЧ/УЗ-сигнал (настраиваемый)" else "HF/Ultrasonic tone (custom)"
    }
}

data class SurveillanceReactionConfig(
    val action: SurveillanceReactionAction = SurveillanceReactionAction.OPEN_AIRPLANE_MODE,
    val mediaTarget: ExternalMediaTarget = ExternalMediaTarget.SYSTEM_MEDIA,
    val focusMediaApp: Boolean = false,
    val hfWaveform: HfWaveformMode = HfWaveformMode.FREQUENCY_SWEEP,
    val highFreqHz: Int = 18_500,
    /** 0 means continuous (infinite until Stop); positive values up to 3600 seconds (1 hour). */
    val durationSeconds: Int = 30,
    val maxVolumePercent: Int = 55,
    val durationTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(durationSeconds)
) {
    val safeHighFreqHz: Int get() = highFreqHz.coerceIn(14_000, 20_000)
    val isContinuousDuration: Boolean get() = durationTiming.isSpecialZero || durationSeconds <= 0
    val safeDurationMs: Int get() = if (durationSeconds <= 0) 0 else durationSeconds.coerceIn(1, 3_600) * 1_000
    val safeVolumeFraction: Float get() = maxVolumePercent.coerceIn(10, 85) / 100f
    val isMusicAction: Boolean
        get() = action == SurveillanceReactionAction.EXTERNAL_MEDIA_APP ||
            action == SurveillanceReactionAction.LOCAL_MUSIC_SAF

    fun resolveDurationMs(
        randomInt: (Int, Int) -> Int = { lo, hi ->
            if (lo >= hi) lo else kotlin.random.Random.nextInt(lo, hi + 1)
        }
    ): Int = durationTiming.resolveMillis(randomInt).toInt()

    fun withDurationTiming(spec: FlexibleTimingSpec): SurveillanceReactionConfig {
        val norm = spec.normalized()
        return copy(durationSeconds = norm.canonicalSeconds, durationTiming = norm)
    }

    fun cycleHighFreqHz(): SurveillanceReactionConfig {
        val idx = AcousticTriggerConfig.HIGH_FREQ_OPTIONS_HZ.indexOf(safeHighFreqHz)
        val next = AcousticTriggerConfig.HIGH_FREQ_OPTIONS_HZ[
            if (idx < 0) 0 else (idx + 1) % AcousticTriggerConfig.HIGH_FREQ_OPTIONS_HZ.size
        ]
        return copy(highFreqHz = next)
    }

    fun cycleDurationSeconds(): SurveillanceReactionConfig {
        val idx = DURATION_OPTIONS_SEC.indexOf(durationSeconds)
        val next = DURATION_OPTIONS_SEC[if (idx < 0) 0 else (idx + 1) % DURATION_OPTIONS_SEC.size]
        return copy(durationSeconds = next)
    }

    companion object {
        val Defaults = SurveillanceReactionConfig()
        /** 0 = Continuous (∞ until Stop). */
        val DURATION_OPTIONS_SEC = listOf(3, 5, 10, 30, 60, 180, 300, 600, 1_800, 3_600, 0)

        fun formatDurationOption(seconds: Int, isRussian: Boolean): String = when {
            seconds <= 0 -> if (isRussian) "Бесконечно (∞ до Стоп)" else "Continuous (∞ until Stop)"
            seconds >= 3_600 && seconds % 3_600 == 0 -> {
                val hrs = seconds / 3_600
                if (isRussian) "$hrs ч" else "$hrs h"
            }
            seconds >= 60 && seconds % 60 == 0 -> {
                val mins = seconds / 60
                if (isRussian) "$mins мин" else "$mins min"
            }
            else -> "$seconds ${if (isRussian) "с" else "s"}"
        }
    }
}

enum class TriggerResponseMode {
    NOTIFY_ONLY,
    AUDIBLE_DETERRENT,
    HIGH_FREQ_TONE,
    MASKING_PINK_NOISE,
    EXTERNAL_MEDIA_APP;

    fun label(isRussian: Boolean): String = when (this) {
        NOTIFY_ONLY -> if (isRussian) "Только уведомление" else "Notify only"
        AUDIBLE_DETERRENT -> if (isRussian) "Слышимая сирена" else "Audible deterrent"
        HIGH_FREQ_TONE -> if (isRussian) "ВЧ/УЗ-сигнал (14–20 кГц)" else "HF/US tone (14–20 kHz)"
        MASKING_PINK_NOISE -> if (isRussian) "Включить розовый шум" else "Start pink noise"
        EXTERNAL_MEDIA_APP -> if (isRussian) "Запустить музыку / радио" else "Launch music app / radio"
    }
}

data class AcousticTriggerConfig(
    val thresholdDbfs: Double = -22.0,
    val minBurstsInWindow: Int = 2,
    val burstWindowMs: Long = 3_000L,
    val cooldownSeconds: Int = 10,
    val notifyOnTrigger: Boolean = true,
    val responseMode: TriggerResponseMode = TriggerResponseMode.NOTIFY_ONLY,
    val hfWaveform: HfWaveformMode = HfWaveformMode.FREQUENCY_SWEEP,
    val highFreqHz: Int = 18_000,
    val responseDurationMs: Int = 2_000,
    val maxVolumePercent: Int = 55,
    val mediaTarget: ExternalMediaTarget = ExternalMediaTarget.SYSTEM_MEDIA,
    val focusMediaApp: Boolean = false,
    val cooldownTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(cooldownSeconds),
    val durationTiming: FlexibleTimingSpec = FlexibleTimingSpec.fromSeconds(
        if (responseDurationMs <= 0) 0 else (responseDurationMs / 1_000).coerceAtLeast(1)
    )
) {
    val safeHighFreqHz: Int get() = highFreqHz.coerceIn(14_000, 20_000)
    val isContinuousDuration: Boolean get() = durationTiming.isSpecialZero || responseDurationMs <= 0
    val safeDurationMs: Int get() = if (responseDurationMs <= 0) 0 else responseDurationMs.coerceIn(500, 3_600_000)
    val safeVolumeFraction: Float get() = (maxVolumePercent.coerceIn(10, 85) / 100f)
    val safeCooldownMs: Long get() = cooldownSeconds.coerceIn(0, 3_600) * 1_000L
    val safeBursts: Int get() = minBurstsInWindow.coerceIn(1, 10)

    fun resolveCooldownMs(
        randomInt: (Int, Int) -> Int = { lo, hi ->
            if (lo >= hi) lo else kotlin.random.Random.nextInt(lo, hi + 1)
        }
    ): Long = cooldownTiming.resolveMillis(randomInt)

    fun resolveDurationMs(
        randomInt: (Int, Int) -> Int = { lo, hi ->
            if (lo >= hi) lo else kotlin.random.Random.nextInt(lo, hi + 1)
        }
    ): Int = durationTiming.resolveMillis(randomInt).toInt()

    fun withCooldownTiming(spec: FlexibleTimingSpec): AcousticTriggerConfig {
        val norm = spec.normalized()
        return copy(cooldownSeconds = norm.canonicalSeconds, cooldownTiming = norm)
    }

    fun withDurationTiming(spec: FlexibleTimingSpec): AcousticTriggerConfig {
        val norm = spec.normalized()
        return copy(responseDurationMs = norm.canonicalSeconds * 1_000, durationTiming = norm)
    }

    fun cycleHighFreqHz(): AcousticTriggerConfig {
        val idx = HIGH_FREQ_OPTIONS_HZ.indexOf(safeHighFreqHz)
        val next = HIGH_FREQ_OPTIONS_HZ[if (idx < 0) 0 else (idx + 1) % HIGH_FREQ_OPTIONS_HZ.size]
        return copy(highFreqHz = next)
    }

    fun cycleCooldownSeconds(): AcousticTriggerConfig {
        val idx = COOLDOWN_OPTIONS_SEC.indexOf(cooldownSeconds)
        val next = COOLDOWN_OPTIONS_SEC[if (idx < 0) 0 else (idx + 1) % COOLDOWN_OPTIONS_SEC.size]
        return copy(cooldownSeconds = next)
    }

    fun cycleDurationMs(): AcousticTriggerConfig {
        val idx = DURATION_OPTIONS_MS.indexOf(responseDurationMs)
        val next = DURATION_OPTIONS_MS[if (idx < 0) 0 else (idx + 1) % DURATION_OPTIONS_MS.size]
        return copy(responseDurationMs = next)
    }

    fun cycleMinBursts(): AcousticTriggerConfig {
        val idx = BURST_OPTIONS.indexOf(safeBursts)
        val next = BURST_OPTIONS[if (idx < 0) 0 else (idx + 1) % BURST_OPTIONS.size]
        return copy(minBurstsInWindow = next)
    }

    companion object {
        val Defaults = AcousticTriggerConfig()
        val HIGH_FREQ_OPTIONS_HZ = listOf(14_000, 15_000, 16_000, 17_500, 18_000, 18_500, 19_000, 19_500, 20_000)
        val COOLDOWN_OPTIONS_SEC = listOf(0, 3, 5, 10, 15, 30, 60, 180, 300, 600, 1_800, 3_600)
        /** 0 = Continuous (∞ until Stop). */
        val DURATION_OPTIONS_MS = listOf(2_000, 5_000, 10_000, 30_000, 60_000, 180_000, 300_000, 600_000, 1_800_000, 3_600_000, 0)
        val BURST_OPTIONS = listOf(1, 2, 3, 4)

        fun formatCooldownOption(seconds: Int, isRussian: Boolean): String = when {
            seconds <= 0 -> if (isRussian) "Без паузы (по событию)" else "No pause (per event)"
            seconds >= 3_600 && seconds % 3_600 == 0 -> {
                val hrs = seconds / 3_600
                if (isRussian) "$hrs ч" else "$hrs h"
            }
            seconds >= 60 && seconds % 60 == 0 -> {
                val mins = seconds / 60
                if (isRussian) "$mins мин" else "$mins min"
            }
            else -> "$seconds ${if (isRussian) "с" else "s"}"
        }
    }
}

/**
 * Pure-Kotlin deterministic cooldown & re-trigger gate for acoustic/surveillance triggers.
 * Prevents:
 * - toggling already-playing music into pause on repeated detections;
 * - feedback self-triggering while own audio reaction is playing or just finished;
 * - frame-by-frame spamming when cooldownSeconds == 0 (edge-triggered per detection episode).
 */
class TriggerCooldownGate(
    private val minEdgeDebounceMs: Long = 1_500L
) {
    private var lastFiredMs: Long = Long.MIN_VALUE
    private var guardUntilMs: Long = Long.MIN_VALUE
    private var currentlyDetected: Boolean = false
    private var activeRandomCooldownMs: Long = -1L

    fun reset() {
        lastFiredMs = Long.MIN_VALUE
        guardUntilMs = Long.MIN_VALUE
        currentlyDetected = false
        activeRandomCooldownMs = -1L
    }

    fun evaluateWithSpec(
        detected: Boolean,
        nowMs: Long,
        cooldownTiming: FlexibleTimingSpec,
        reactionBusy: Boolean,
        musicAlreadyPlaying: Boolean,
        isMusicReaction: Boolean,
        randomInt: (Int, Int) -> Int = { lo, hi ->
            if (lo >= hi) lo else kotlin.random.Random.nextInt(lo, hi + 1)
        }
    ): Boolean {
        val effectiveCooldownMs = when (cooldownTiming.mode) {
            TimingMode.SPECIAL_ZERO -> 0L
            TimingMode.FIXED -> cooldownTiming.resolveMillis(randomInt)
            TimingMode.RANDOM_RANGE -> {
                if (activeRandomCooldownMs < 0L) cooldownTiming.resolveMillis(randomInt) else activeRandomCooldownMs
            }
        }
        val fired = evaluate(
            detected = detected,
            nowMs = nowMs,
            cooldownMs = effectiveCooldownMs,
            reactionBusy = reactionBusy,
            musicAlreadyPlaying = musicAlreadyPlaying,
            isMusicReaction = isMusicReaction
        )
        if (fired) {
            activeRandomCooldownMs = if (cooldownTiming.mode == TimingMode.RANDOM_RANGE) {
                cooldownTiming.resolveMillis(randomInt)
            } else {
                -1L
            }
        }
        return fired
    }

    fun onReactionFinished(
        nowMs: Long,
        guardMs: Long = 1_500L,
        restartCooldown: Boolean = false
    ) {
        val until = nowMs + guardMs.coerceAtLeast(0L)
        if (guardUntilMs == Long.MIN_VALUE || until > guardUntilMs) {
            guardUntilMs = until
        }
        if (restartCooldown && lastFiredMs != Long.MIN_VALUE && nowMs > lastFiredMs) {
            lastFiredMs = nowMs
        }
    }

    fun evaluate(
        detected: Boolean,
        nowMs: Long,
        cooldownMs: Long,
        reactionBusy: Boolean,
        musicAlreadyPlaying: Boolean,
        isMusicReaction: Boolean
    ): Boolean {
        if (!detected) {
            currentlyDetected = false
            return false
        }
        if (reactionBusy) {
            currentlyDetected = true
            return false
        }
        if (guardUntilMs != Long.MIN_VALUE && nowMs < guardUntilMs) {
            currentlyDetected = true
            return false
        }
        // Never re-dispatch media play when music is already active (prevents PLAY/PAUSE toggling!)
        if (isMusicReaction && musicAlreadyPlaying) {
            currentlyDetected = true
            return false
        }

        val elapsedSinceLast = if (lastFiredMs == Long.MIN_VALUE) Long.MAX_VALUE else (nowMs - lastFiredMs)
        val allowed = if (cooldownMs <= 0L) {
            // Edge-triggered: fire once per detection episode with anti-chatter debounce
            !currentlyDetected && elapsedSinceLast >= minEdgeDebounceMs
        } else {
            elapsedSinceLast >= cooldownMs
        }

        currentlyDetected = true
        if (allowed) {
            lastFiredMs = nowMs
        }
        return allowed
    }
}

data class BarkTriggerEvent(
    val timestampMs: Long,
    val peakDbfs: Double,
    val barkBandRatio: Double,
    val burstCount: Int,
    val responseMode: TriggerResponseMode
)

/**
 * Pure-Kotlin stateful detector for sharp impulsive acoustic bursts in the 300-2500 Hz
 * vocal/bark band. Zero heap allocations on the audio hot path.
 */
class BarkBurstDetector(
    private val minBurstSeparationMs: Long = 180L
) {
    private val burstTimes = LongArray(16)
    private var burstCount = 0
    private var lastBurstMs = Long.MIN_VALUE
    private var lastTriggeredMs = Long.MIN_VALUE
    private var activeRandomCooldownMs = -1L
    private var previousAbove = false

    fun reset() {
        burstCount = 0
        lastBurstMs = Long.MIN_VALUE
        lastTriggeredMs = Long.MIN_VALUE
        activeRandomCooldownMs = -1L
        previousAbove = false
    }

    fun processFrame(
        dbfs: Double,
        spectrum: NormalizedSpectrum?,
        nowMs: Long,
        config: AcousticTriggerConfig
    ): BarkTriggerEvent? {
        if (!dbfs.isFinite()) return null
        val above = dbfs >= config.thresholdDbfs
        val barkRatio = computeBarkBandRatio(spectrum)
        val isBarkLike = barkRatio >= MIN_BARK_BAND_RATIO

        if (above && !previousAbove && isBarkLike) {
            if (lastBurstMs == Long.MIN_VALUE || (nowMs - lastBurstMs) >= minBurstSeparationMs) {
                recordBurst(nowMs, config.burstWindowMs)
                lastBurstMs = nowMs
            }
        }
        previousAbove = above

        val inWindow = countBurstsInWindow(nowMs, config.burstWindowMs)
        val requiredCooldownMs = if (config.cooldownTiming.mode == TimingMode.RANDOM_RANGE && activeRandomCooldownMs >= 0L) {
            activeRandomCooldownMs
        } else {
            config.safeCooldownMs
        }
        val cooldownElapsed = lastTriggeredMs == Long.MIN_VALUE ||
            (nowMs - lastTriggeredMs) >= requiredCooldownMs

        if (inWindow >= config.safeBursts && cooldownElapsed) {
            lastTriggeredMs = nowMs
            activeRandomCooldownMs = if (config.cooldownTiming.mode == TimingMode.RANDOM_RANGE) {
                config.resolveCooldownMs()
            } else {
                -1L
            }
            burstCount = 0
            return BarkTriggerEvent(
                timestampMs = nowMs,
                peakDbfs = dbfs,
                barkBandRatio = barkRatio,
                burstCount = inWindow,
                responseMode = config.responseMode
            )
        }
        return null
    }

    private fun recordBurst(nowMs: Long, windowMs: Long) {
        var write = 0
        for (i in 0 until burstCount) {
            if (nowMs - burstTimes[i] <= windowMs) {
                burstTimes[write++] = burstTimes[i]
            }
        }
        if (write >= burstTimes.size) {
            for (i in 1 until burstTimes.size) burstTimes[i - 1] = burstTimes[i]
            write = burstTimes.size - 1
        }
        burstTimes[write++] = nowMs
        burstCount = write
    }

    private fun countBurstsInWindow(nowMs: Long, windowMs: Long): Int {
        var count = 0
        for (i in 0 until burstCount) {
            if (nowMs - burstTimes[i] <= windowMs) count++
        }
        return count
    }

    private fun computeBarkBandRatio(spectrum: NormalizedSpectrum?): Double {
        if (spectrum == null || spectrum.binCount <= 0) return 1.0
        var barkEnergy = 0.0
        var totalEnergy = 0.0
        for (bin in 1 until spectrum.binCount) {
            val freq = spectrum.frequencyHz(bin)
            if (freq > 8_000.0) break
            val e = spectrum.binPower(bin)
            totalEnergy += e
            if (freq in 280.0..2_600.0) {
                barkEnergy += e
            }
        }
        if (totalEnergy <= 1e-12) return 0.0
        return (barkEnergy / totalEnergy).coerceIn(0.0, 1.0)
    }

    companion object {
        const val MIN_BARK_BAND_RATIO = 0.35
    }
}

/**
 * Pure-Kotlin PCM-16 synthesizer for acoustic trigger & surveillance HF responses
 * with steady tone, frequency sweep, and pulsed burst modes + strict volume cap.
 */
object TriggerToneSynthesizer {
    fun fillPcm16(
        out: ShortArray,
        sampleRateHz: Int,
        mode: TriggerResponseMode,
        highFreqHz: Int,
        volumeFraction: Float,
        waveform: HfWaveformMode = HfWaveformMode.STEADY_TONE
    ) {
        if (out.isEmpty() || sampleRateHz <= 0) return
        if (mode == TriggerResponseMode.NOTIFY_ONLY || mode == TriggerResponseMode.EXTERNAL_MEDIA_APP) {
            out.fill(0)
            return
        }
        if (mode == TriggerResponseMode.MASKING_PINK_NOISE) {
            NoiseGenerator(sampleRateHz, seed = 42L).fillPcm16(
                out,
                out.size,
                MaskingNoiseProfile.PINK,
                volumeFraction.coerceIn(0.05f, NoiseGenerator.MAX_SAFE_GAIN)
            )
            return
        }

        val gain = volumeFraction.coerceIn(0.05f, 0.85f).toDouble()
        val maxAmp = Short.MAX_VALUE * gain
        val fadeSamples = (sampleRateHz / 40).coerceAtLeast(1).coerceAtMost(out.size / 4)
        val nyquistCap = ((sampleRateHz / 2) - 500).coerceAtLeast(14_000)
        val baseHf = minOf(highFreqHz.coerceIn(14_000, 20_000), nyquistCap).toDouble()
        val sweepHigh = minOf(baseHf + 1_500.0, nyquistCap.toDouble())
        val sweepLow = (baseHf - 1_000.0).coerceAtLeast(14_000.0)

        var phase = 0.0
        for (i in out.indices) {
            val t = i.toDouble() / sampleRateHz
            var env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > out.size - fadeSamples -> (out.size - i).toDouble() / fadeSamples
                else -> 1.0
            }.coerceIn(0.0, 1.0)

            val freq = when (mode) {
                TriggerResponseMode.HIGH_FREQ_TONE -> when (waveform) {
                    HfWaveformMode.STEADY_TONE -> baseHf
                    HfWaveformMode.FREQUENCY_SWEEP -> {
                        val lfo = 0.5 + 0.5 * sin(2.0 * PI * 1.5 * t)
                        sweepLow + (sweepHigh - sweepLow) * lfo
                    }
                    HfWaveformMode.PULSED_BURST -> {
                        val gate = if (sin(2.0 * PI * 3.0 * t) >= 0.0) 1.0 else 0.12
                        env *= gate
                        baseHf
                    }
                }
                TriggerResponseMode.AUDIBLE_DETERRENT -> 3_000.0 + 800.0 * sin(2.0 * PI * 4.0 * t)
                TriggerResponseMode.NOTIFY_ONLY,
                TriggerResponseMode.MASKING_PINK_NOISE,
                TriggerResponseMode.EXTERNAL_MEDIA_APP -> 0.0
            }
            phase += 2.0 * PI * freq / sampleRateHz
            if (phase > 2.0 * PI) phase -= 2.0 * PI
            val sample = (sin(phase) * maxAmp * env).roundToInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /**
     * Streaming zero-allocation chunk synthesizer for long-running or infinite (∞) playback.
     * Maintains continuous phase across chunk boundaries without allocating full-duration arrays.
     */
    fun fillChunkPcm16(
        out: ShortArray,
        count: Int,
        sampleRateHz: Int,
        mode: TriggerResponseMode,
        highFreqHz: Int,
        volumeFraction: Float,
        waveform: HfWaveformMode,
        startPhase: Double,
        startSampleIndex: Long
    ): Double {
        val n = count.coerceIn(0, out.size)
        if (n <= 0 || sampleRateHz <= 0) return startPhase
        val gain = volumeFraction.coerceIn(0.05f, 0.85f).toDouble()
        val maxAmp = Short.MAX_VALUE * gain
        val nyquistCap = ((sampleRateHz / 2) - 500).coerceAtLeast(14_000)
        val baseHf = minOf(highFreqHz.coerceIn(14_000, 20_000), nyquistCap).toDouble()
        val sweepHigh = minOf(baseHf + 1_500.0, nyquistCap.toDouble())
        val sweepLow = (baseHf - 1_000.0).coerceAtLeast(14_000.0)
        var phase = startPhase
        for (i in 0 until n) {
            val t = (startSampleIndex + i).toDouble() / sampleRateHz
            var env = 1.0
            val freq = when (mode) {
                TriggerResponseMode.HIGH_FREQ_TONE -> when (waveform) {
                    HfWaveformMode.STEADY_TONE -> baseHf
                    HfWaveformMode.FREQUENCY_SWEEP -> {
                        val lfo = 0.5 + 0.5 * sin(2.0 * PI * 1.5 * t)
                        sweepLow + (sweepHigh - sweepLow) * lfo
                    }
                    HfWaveformMode.PULSED_BURST -> {
                        env = if (sin(2.0 * PI * 3.0 * t) >= 0.0) 1.0 else 0.12
                        baseHf
                    }
                }
                TriggerResponseMode.AUDIBLE_DETERRENT -> 3_000.0 + 800.0 * sin(2.0 * PI * 4.0 * t)
                TriggerResponseMode.NOTIFY_ONLY,
                TriggerResponseMode.MASKING_PINK_NOISE,
                TriggerResponseMode.EXTERNAL_MEDIA_APP -> 0.0
            }
            phase += 2.0 * PI * freq / sampleRateHz
            if (phase > 2.0 * PI) phase -= 2.0 * PI
            val sample = (sin(phase) * maxAmp * env).roundToInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return phase
    }

    fun peakNormalizedAmplitude(buffer: ShortArray): Double {
        if (buffer.isEmpty()) return 0.0
        var maxAbs = 0
        for (s in buffer) {
            val a = abs(s.toInt())
            if (a > maxAbs) maxAbs = a
        }
        return maxAbs.toDouble() / Short.MAX_VALUE
    }

    fun rmsNormalized(buffer: ShortArray): Double {
        if (buffer.isEmpty()) return 0.0
        var sumSq = 0.0
        for (s in buffer) {
            val norm = s.toDouble() / Short.MAX_VALUE
            sumSq += norm * norm
        }
        return sqrt(sumSq / buffer.size)
    }
}
