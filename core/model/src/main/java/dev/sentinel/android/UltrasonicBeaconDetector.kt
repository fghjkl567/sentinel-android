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
        activeLocationTag: String? = null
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

        if (peakDbfs < minPeakDbfs || snrDb < minSnrDb) {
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
