package dev.sentinel.android

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

enum class BeaconSignalKind {
    STEADY_TONE,
    MODULATED_BEACON
}

enum class BeaconAction {
    ASK,
    NOTIFY_LOG,
    IGNORE
}

data class BeaconRule(
    val frequencyHz: Double,
    val toleranceHz: Double = DEFAULT_TOLERANCE_HZ,
    val action: BeaconAction = BeaconAction.IGNORE,
    val locationTag: String? = null
) {
    fun matches(candidateHz: Double, activeLocationTag: String? = null): Boolean {
        if (abs(candidateHz - frequencyHz) > toleranceHz) return false
        val ruleLoc = locationTag?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val activeLoc = activeLocationTag?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return ruleLoc.equals(activeLoc, ignoreCase = true)
    }

    companion object {
        const val DEFAULT_TOLERANCE_HZ = 150.0
    }
}

data class BeaconDetection(
    val frequencyHz: Double,
    val peakDbfs: Double,
    val snrDb: Double,
    val kind: BeaconSignalKind,
    val consecutiveFrames: Int,
    val action: BeaconAction
)

sealed class BeaconScanResult {
    data class UnsupportedSampleRate(val sampleRateHz: Int) : BeaconScanResult()
    data object HardwareUnsupported : BeaconScanResult()
    data object Quiet : BeaconScanResult()
    data class Detected(val detection: BeaconDetection) : BeaconScanResult()
}

object BeaconRuleEngine {
    const val MAX_RULES = 32

    fun evaluate(
        frequencyHz: Double,
        rules: List<BeaconRule>,
        activeLocationTag: String? = null
    ): BeaconAction =
        rules.firstOrNull { it.matches(frequencyHz, activeLocationTag) }?.action ?: BeaconAction.ASK

    fun addOrUpdate(rules: List<BeaconRule>, newRule: BeaconRule): List<BeaconRule> {
        val filtered = rules.filterNot { existing ->
            abs(existing.frequencyHz - newRule.frequencyHz) <= existing.toleranceHz &&
                existing.locationTag.orEmpty().equals(newRule.locationTag.orEmpty(), ignoreCase = true)
        }
        return (filtered + newRule).takeLast(MAX_RULES)
    }

    fun serialize(rules: List<BeaconRule>): String = rules.joinToString(";") { rule ->
        val safeLoc = rule.locationTag?.trim()?.replace(":", "_")?.replace(";", "_")?.take(24).orEmpty()
        if (safeLoc.isEmpty()) {
            "${rule.frequencyHz.roundToInt()}:${rule.toleranceHz.roundToInt()}:${rule.action.name}"
        } else {
            "${rule.frequencyHz.roundToInt()}:${rule.toleranceHz.roundToInt()}:${rule.action.name}:$safeLoc"
        }
    }

    fun deserialize(raw: String?): List<BeaconRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(";").mapNotNull { token ->
            val parts = token.split(":")
            if (parts.size !in 3..4) return@mapNotNull null
            val freq = parts[0].toDoubleOrNull()?.takeIf { it in 17_000.0..24_000.0 } ?: return@mapNotNull null
            val tol = parts[1].toDoubleOrNull()?.takeIf { it in 10.0..1_000.0 } ?: return@mapNotNull null
            val action = runCatching { BeaconAction.valueOf(parts[2]) }.getOrNull() ?: return@mapNotNull null
            val loc = parts.getOrNull(3)?.trim()?.takeIf { it.isNotEmpty() }
            BeaconRule(freq, tol, action, loc)
        }.takeLast(MAX_RULES)
    }
}

class UltrasonicBeaconDetector(
    private val minBeaconHz: Double = MIN_BEACON_HZ,
    private val maxBeaconHz: Double = MAX_BEACON_HZ,
    private val minSnrDb: Double = MIN_SNR_DB,
    private val minPeakDbfs: Double = MIN_PEAK_DBFS
) {
    private var streak = 0
    private var lastFrequencyHz: Double? = null
    private var frequencyHopCount = 0

    fun reset() {
        streak = 0
        lastFrequencyHz = null
        frequencyHopCount = 0
    }

    fun analyze(
        spectrum: NormalizedSpectrum,
        rules: List<BeaconRule> = emptyList(),
        bandOverride: UltrasonicBandPreset? = null,
        hardwareNearUltrasoundSupported: Boolean? = null,
        activeLocationTag: String? = null,
        minSnrDbOverride: Double? = null,
        minPeakDbfsOverride: Double? = null
    ): BeaconScanResult {
        if (hardwareNearUltrasoundSupported == false) {
            reset()
            return BeaconScanResult.HardwareUnsupported
        }
        if (spectrum.sampleRate < MIN_SAMPLE_RATE_HZ) {
            reset()
            return BeaconScanResult.UnsupportedSampleRate(spectrum.sampleRate)
        }
        val activeMinHz = bandOverride?.minHz ?: minBeaconHz
        val activeMaxHz = bandOverride?.maxHz ?: maxBeaconHz
        val upperHz = minOf(activeMaxHz, spectrum.nyquistHz - 250.0)
        if (upperHz <= activeMinHz) {
            reset()
            return BeaconScanResult.UnsupportedSampleRate(spectrum.sampleRate)
        }

        val bandBins = ArrayList<Pair<Int, Double>>()
        for (bin in 0 until spectrum.binCount) {
            val hz = spectrum.frequencyHz(bin)
            if (hz in activeMinHz..upperHz) {
                bandBins += bin to powerToDbfs(spectrum.binPower(bin))
            }
        }
        if (bandBins.size < 6) return BeaconScanResult.Quiet

        val peakEntry = bandBins.maxByOrNull { it.second } ?: return BeaconScanResult.Quiet
        val peakBin = peakEntry.first
        val peakDbfs = peakEntry.second
        val peakHz = spectrum.frequencyHz(peakBin)

        val neighborLevels = bandBins.filter { abs(it.first - peakBin) > 2 }.map { it.second }.sorted()
        if (neighborLevels.isEmpty()) return BeaconScanResult.Quiet
        val floorDbfs = neighborLevels[neighborLevels.size / 2]
        val snrDb = peakDbfs - floorDbfs

        val effectiveMinPeak = minPeakDbfsOverride ?: minPeakDbfs
        val effectiveMinSnr = minSnrDbOverride ?: minSnrDb
        if (peakDbfs < effectiveMinPeak || snrDb < effectiveMinSnr) {
            reset()
            return BeaconScanResult.Quiet
        }

        val previousHz = lastFrequencyHz
        if (previousHz != null && abs(peakHz - previousHz) > STEADY_DRIFT_HZ) {
            frequencyHopCount += 1
        }
        streak += 1
        lastFrequencyHz = peakHz

        val kind = if (frequencyHopCount > 0) BeaconSignalKind.MODULATED_BEACON else BeaconSignalKind.STEADY_TONE
        val action = BeaconRuleEngine.evaluate(peakHz, rules, activeLocationTag)
        return BeaconScanResult.Detected(
            BeaconDetection(
                frequencyHz = peakHz,
                peakDbfs = peakDbfs,
                snrDb = snrDb,
                kind = kind,
                consecutiveFrames = streak,
                action = action
            )
        )
    }

    private fun powerToDbfs(power: Double): Double =
        if (power <= 1e-12) -120.0 else 10.0 * log10(power)

    companion object {
        const val MIN_BEACON_HZ = 17_500.0
        const val MAX_BEACON_HZ = 21_500.0
        const val MIN_SAMPLE_RATE_HZ = 44_100
        const val MIN_SNR_DB = 12.0
        const val MIN_PEAK_DBFS = -85.0
        private const val STEADY_DRIFT_HZ = 40.0
    }
}

data class UltrasonicQualificationDecision(
    val qualified: Boolean,
    val ignoredByRule: Boolean = false,
    val suppressedAsElectronicsHum: Boolean = false,
    val pendingConfirmation: Boolean = false,
    val suppressedElectronicsEpisodes: Int = 0,
    val suppressedIgnoredRuleEpisodes: Int = 0
)

/**
 * Pure-Kotlin, zero-allocation hot-path qualification gate for background ultrasonic triggers.
 * Filters out:
 * - user-ignored frequencies ([BeaconAction.IGNORE]);
 * - peaks below configurable SNR / dBFS sensitivity thresholds;
 * - single-frame transient glitches via [UltrasonicTriggerConfig.safeMinConsecutiveFrames];
 * - steady unmodulated PSU/charger/display carriers when [UltrasonicTriggerConfig.ignoreSteadyElectronicsHum] is enabled.
 */
class UltrasonicTriggerQualificationGate {
    private val freqs = DoubleArray(HISTORY_CAPACITY)
    private val snrs = DoubleArray(HISTORY_CAPACITY)
    private var sampleCount = 0
    private var suppressedElectronicsEpisodes = 0
    private var suppressedIgnoredRuleEpisodes = 0
    private var inElectronicsSuppressedEpisode = false
    private var inIgnoredRuleEpisode = false

    fun resetStreak() {
        sampleCount = 0
        inElectronicsSuppressedEpisode = false
        inIgnoredRuleEpisode = false
    }

    fun resetAll() {
        resetStreak()
        suppressedElectronicsEpisodes = 0
        suppressedIgnoredRuleEpisodes = 0
    }

    fun evaluate(
        scan: BeaconScanResult?,
        config: UltrasonicTriggerConfig
    ): UltrasonicQualificationDecision {
        if (scan !is BeaconScanResult.Detected) {
            resetStreak()
            return UltrasonicQualificationDecision(
                qualified = false,
                suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
            )
        }

        val d = scan.detection
        if (d.action == BeaconAction.IGNORE) {
            sampleCount = 0
            inElectronicsSuppressedEpisode = false
            if (!inIgnoredRuleEpisode) {
                suppressedIgnoredRuleEpisodes += 1
                inIgnoredRuleEpisode = true
            }
            return UltrasonicQualificationDecision(
                qualified = false,
                ignoredByRule = true,
                suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
            )
        }
        inIgnoredRuleEpisode = false

        if (d.peakDbfs < config.safeMinPeakDbfs || d.snrDb < config.safeMinSnrDb) {
            sampleCount = 0
            inElectronicsSuppressedEpisode = false
            return UltrasonicQualificationDecision(
                qualified = false,
                suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
            )
        }

        appendSample(d.frequencyHz, d.snrDb)
        val requiredFrames = config.safeMinConsecutiveFrames
        if (sampleCount < requiredFrames) {
            return UltrasonicQualificationDecision(
                qualified = false,
                pendingConfirmation = true,
                suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
            )
        }

        if (config.ignoreSteadyElectronicsHum) {
            // Fast-path ONLY when the observed window shows genuine repeated FSK frequency modulation
            // (not a 1-bin FFT jitter or single turn-on transient on a steady PSU/display carrier).
            val quickClass = UltrasonicSignalClassifier.classifyArrays(
                frequenciesHz = freqs,
                snrsDb = snrs,
                count = sampleCount,
                signalKindHint = null
            )
            if (quickClass == UltrasonicClassification.MODULATED_FSK_BEACON) {
                inElectronicsSuppressedEpisode = false
                return UltrasonicQualificationDecision(
                    qualified = true,
                    suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                    suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
                )
            }
            val minFramesForPsuCheck = maxOf(requiredFrames, PSU_CLASSIFICATION_MIN_FRAMES)
            if (sampleCount < minFramesForPsuCheck) {
                return UltrasonicQualificationDecision(
                    qualified = false,
                    pendingConfirmation = true,
                    suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                    suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
                )
            }
            if (quickClass == UltrasonicClassification.PSU_OR_DISPLAY_INTERFERENCE) {
                if (!inElectronicsSuppressedEpisode) {
                    suppressedElectronicsEpisodes += 1
                    inElectronicsSuppressedEpisode = true
                }
                return UltrasonicQualificationDecision(
                    qualified = false,
                    suppressedAsElectronicsHum = true,
                    suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                    suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
                )
            }
            // If neither clearly FSK nor steady yet (e.g. speaker/charger fade-in), hold briefly up to 6 frames
            if (quickClass == UltrasonicClassification.UNDETERMINED && sampleCount < UNDETERMINED_HOLD_FRAMES) {
                return UltrasonicQualificationDecision(
                    qualified = false,
                    pendingConfirmation = true,
                    suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
                    suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
                )
            }
        }

        inElectronicsSuppressedEpisode = false
        return UltrasonicQualificationDecision(
            qualified = true,
            suppressedElectronicsEpisodes = suppressedElectronicsEpisodes,
            suppressedIgnoredRuleEpisodes = suppressedIgnoredRuleEpisodes
        )
    }

    private fun appendSample(freqHz: Double, snrDb: Double) {
        if (sampleCount < HISTORY_CAPACITY) {
            freqs[sampleCount] = freqHz
            snrs[sampleCount] = snrDb
            sampleCount += 1
        } else {
            for (i in 1 until HISTORY_CAPACITY) {
                freqs[i - 1] = freqs[i]
                snrs[i - 1] = snrs[i]
            }
            freqs[HISTORY_CAPACITY - 1] = freqHz
            snrs[HISTORY_CAPACITY - 1] = snrDb
        }
    }

    companion object {
        private const val HISTORY_CAPACITY = 12
        private const val PSU_CLASSIFICATION_MIN_FRAMES = 4
        private const val UNDETERMINED_HOLD_FRAMES = 6
    }
}
