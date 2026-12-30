package dev.sentinel.android

import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * Configuration for the local Auto-Adaptive Environment Profile ("Авто-профиль"),
 * which calibrates acoustic thresholds, adapts all defensive triggers (ultrasonic, peak,
 * dog-bark, cellular/USB), recognizes hashed trusted Wi-Fi zones (Zero-PII), and selects
 * the best matching environment profile purely from on-device signals with zero cloud calls.
 */
enum class AutoProfileApplyMode {
    SUGGEST_ONLY,
    AUTO_APPLY
}

enum class AutoTriggerDefenseLevel {
    SILENT_NOTIFY,
    BALANCED_MASKING,
    MAX_SHIELD;

    fun label(isRussian: Boolean): String = when (this) {
        SILENT_NOTIFY -> if (isRussian) "Тихий (только уведомления)" else "Quiet (notify only)"
        BALANCED_MASKING -> if (isRussian) "Сбалансированный (белый шум УЗ + улица)" else "Balanced (white-noise US + outdoor HF)"
        MAX_SHIELD -> if (isRussian) "Максимальный щит (полная автозащита)" else "Max Shield (full auto-defense)"
    }

    fun shortLabel(isRussian: Boolean): String = when (this) {
        SILENT_NOTIFY -> if (isRussian) "Тихо" else "Quiet"
        BALANCED_MASKING -> if (isRussian) "Баланс" else "Balanced"
        MAX_SHIELD -> if (isRussian) "Макс" else "Max"
    }

    fun next(): AutoTriggerDefenseLevel = when (this) {
        SILENT_NOTIFY -> BALANCED_MASKING
        BALANCED_MASKING -> MAX_SHIELD
        MAX_SHIELD -> SILENT_NOTIFY
    }
}

enum class AutoUltrasonicMaskingNoise {
    WHITE_NOISE,
    PINK_NOISE,
    SPEECH_SHAPED;

    fun toReactionAction(): SurveillanceReactionAction = when (this) {
        WHITE_NOISE -> SurveillanceReactionAction.MASKING_WHITE_NOISE
        PINK_NOISE -> SurveillanceReactionAction.MASKING_PINK_NOISE
        SPEECH_SHAPED -> SurveillanceReactionAction.MASKING_SPEECH_NOISE
    }

    fun label(isRussian: Boolean): String = when (this) {
        WHITE_NOISE -> if (isRussian) "Белый шум (макс. подавление 17–22 кГц)" else "White noise (best 17–22 kHz masking)"
        PINK_NOISE -> if (isRussian) "Розовый шум (мягче для слуха)" else "Pink noise (softer on ears)"
        SPEECH_SHAPED -> if (isRussian) "Речеподобный шум (маскировка голоса)" else "Speech-shaped noise (voice masking)"
    }

    companion object {
        fun fromPref(name: String?): AutoUltrasonicMaskingNoise =
            entries.firstOrNull { it.name == name } ?: WHITE_NOISE
    }
}

enum class AutoBarkPolicy {
    OUTDOOR_ONLY,
    ALWAYS_ON,
    ALWAYS_OFF;

    fun label(isRussian: Boolean): String = when (this) {
        OUTDOOR_ONLY -> if (isRussian) "Только на улице (выкл на Wi-Fi)" else "Outdoors only (off on Wi-Fi)"
        ALWAYS_ON -> if (isRussian) "Всегда включён (включая Wi-Fi)" else "Always on (even on Wi-Fi)"
        ALWAYS_OFF -> if (isRussian) "Всегда выключен" else "Always off"
    }

    companion object {
        fun fromPref(name: String?): AutoBarkPolicy =
            entries.firstOrNull { it.name == name } ?: OUTDOOR_ONLY
    }
}

enum class AutoNightReactionMode {
    NOTIFY_ONLY,
    QUIET_MASKING;

    fun label(isRussian: Boolean): String = when (this) {
        NOTIFY_ONLY -> if (isRussian) "Ночью только тихие уведомления" else "Night: silent notifications only"
        QUIET_MASKING -> if (isRussian) "Ночью тихая маскировка (35%)" else "Night: quiet masking (35%)"
    }

    companion object {
        fun fromPref(name: String?): AutoNightReactionMode =
            entries.firstOrNull { it.name == name } ?: NOTIFY_ONLY
    }
}

enum class TrustedWifiZone {
    HOME,
    OFFICE;

    fun label(isRussian: Boolean): String = when (this) {
        HOME -> if (isRussian) "Дом" else "Home"
        OFFICE -> if (isRussian) "Офис" else "Office"
    }

    companion object {
        fun fromPref(name: String?): TrustedWifiZone? =
            entries.firstOrNull { it.name == name }
    }
}

/**
 * Zero-PII local Wi-Fi zone marker: stores ONLY a domain-salted SHA-256 fingerprint hash
 * and zone role (HOME/OFFICE). Never persists plaintext SSID or BSSID.
 */
data class TrustedWifiEntry(
    val hashHex: String,
    val zone: TrustedWifiZone
) {
    val shortTag: String get() = "#${hashHex.take(6)}"

    companion object {
        const val MAX_ENTRIES = 16

        fun serialize(entries: List<TrustedWifiEntry>): String =
            entries.takeLast(MAX_ENTRIES).joinToString(";") { e ->
                "${e.hashHex.lowercase()}:${e.zone.name}"
            }

        fun deserialize(raw: String?): List<TrustedWifiEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(";").mapNotNull { token ->
                val parts = token.split(":")
                if (parts.size != 2) return@mapNotNull null
                val hash = parts[0].trim().lowercase()
                if (hash.length !in 16..64 || !hash.all { it in '0'..'9' || it in 'a'..'f' }) {
                    return@mapNotNull null
                }
                val zone = TrustedWifiZone.fromPref(parts[1].trim()) ?: return@mapNotNull null
                TrustedWifiEntry(hash, zone)
            }.distinctBy { it.hashHex }.takeLast(MAX_ENTRIES)
        }
    }
}

object TrustedWifiFingerprint {
    private const val DOMAIN_PREFIX = "sentinel-trusted-wifi-v1:"

    /**
     * Computes a deterministic local SHA-256 hex digest from normalized SSID and/or BSSID.
     * Returns null for missing/placeholder Android values (`<unknown ssid>`, `02:00:00:00:00:00`).
     */
    fun compute(ssid: String?, bssid: String?): String? {
        val cleanSsid = ssid
            ?.trim()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotEmpty() && !it.equals("<unknown ssid>", ignoreCase = true) }
        val cleanBssid = bssid
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() && it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00" }
        if (cleanSsid == null && cleanBssid == null) return null
        val material = "$DOMAIN_PREFIX${cleanSsid.orEmpty()}|${cleanBssid.orEmpty()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"
}

object CellTimelineWindowCounter {
    const val DEFAULT_WINDOW_MS = 15 * 60_000L

    /**
     * Counts real tower handovers strictly inside the sliding time window `[nowMs - windowMs, nowMs]`.
     * Ignores initial snapshots and pure signal-level jitter.
     */
    fun countRecentHandovers(
        entries: List<dev.sentinel.android.cell.CellTimelineEntry>,
        nowMs: Long,
        windowMs: Long = DEFAULT_WINDOW_MS
    ): Int {
        if (entries.isEmpty()) return 0
        val safeWindow = windowMs.coerceAtLeast(60_000L)
        val cutoff = nowMs - safeWindow
        var count = 0
        for (e in entries) {
            if (e.timestampMs < cutoff || e.timestampMs > nowMs + 60_000L) continue
            val isHandover = e.changedFields.any { field ->
                field == dev.sentinel.android.cell.CellChangeField.CELL_ID ||
                    field == dev.sentinel.android.cell.CellChangeField.AREA_CODE ||
                    field == dev.sentinel.android.cell.CellChangeField.OPERATOR ||
                    field == dev.sentinel.android.cell.CellChangeField.RADIO_TECH
            }
            if (isHandover) count += 1
        }
        return count
    }
}

enum class OverviewHeaderStyle(val prefValue: String) {
    TACTICAL_BAR("tactical_bar"),
    MINIMAL("minimal"),
    COMPACT_ROW("compact_row");

    fun label(isRussian: Boolean): String = when (this) {
        TACTICAL_BAR -> if (isRussian) "Тактический бар (Авто + Щит + Шум)" else "Tactical bar (Auto + Shield + Noise)"
        MINIMAL -> if (isRussian) "Минимализм (1 ряд: Авто + Калибр.)" else "Minimal (1 row: Auto + Adapt)"
        COMPACT_ROW -> if (isRussian) "Компактный ряд (Авто + Вид + Калибр.)" else "Compact row (Auto + View + Adapt)"
    }

    companion object {
        fun fromPref(value: String?): OverviewHeaderStyle =
            entries.firstOrNull { it.prefValue == value } ?: TACTICAL_BAR
    }
}

data class AutoProfileConfig(
    val enabled: Boolean = false,
    val applyMode: AutoProfileApplyMode = AutoProfileApplyMode.AUTO_APPLY,
    val autoCalibrateNoiseThreshold: Boolean = true,
    /** 0 = manual only; 1..60 minutes = periodic ambient environment floor recalibration. */
    val ambientRecalibrateIntervalMinutes: Int = DEFAULT_AMBIENT_RECALIBRATE_MINUTES,
    val autoAdaptTriggers: Boolean = true,
    val defenseLevel: AutoTriggerDefenseLevel = AutoTriggerDefenseLevel.BALANCED_MASKING,
    val preferredUltrasonicNoise: AutoUltrasonicMaskingNoise = AutoUltrasonicMaskingNoise.WHITE_NOISE,
    val barkPolicy: AutoBarkPolicy = AutoBarkPolicy.OUTDOOR_ONLY,
    val preserveManualReactionTuning: Boolean = false,
    val adaptUltrasonicQualification: Boolean = true,
    val autoAntiSpamLiftEnabled: Boolean = true,
    /** Zero-Trust: never treat any Wi-Fi (including WPA2/WPA3) as trusted for security relaxation. */
    val zeroTrustWifi: Boolean = true,
    val adaptCellularAndTravelRules: Boolean = true,
    val keepDiscreetUntouched: Boolean = true,
    val respectNightQuietHours: Boolean = true,
    val nightStartHour: Int = DEFAULT_NIGHT_START_HOUR,
    val nightEndHour: Int = DEFAULT_NIGHT_END_HOUR,
    val nightReactionMode: AutoNightReactionMode = AutoNightReactionMode.NOTIFY_ONLY,
    val switchCooldownMinutes: Int = DEFAULT_COOLDOWN_MINUTES,
    val pausedUntilEpochMs: Long = 0L,
    val trustedWifiZones: List<TrustedWifiEntry> = emptyList(),
    val lastAutoSwitchEpochMs: Long = 0L,
    val lastDetectedProfileId: String? = null,
    val lastAmbientDbfs: Double? = null,
    val lastCalibratedThresholdDbfs: Double? = null,
    val lastBarkFloorDbfs: Double? = null,
    val lastCalibratedBarkThresholdDbfs: Double? = null,
    val lastHfFloorDbfs: Double? = null,
    val lastCalibratedUsMinPeakDbfs: Double? = null,
    val lastCalibratedUsMinSnrDb: Double? = null,
    val antiSpamPeakLiftDb: Double = 0.0,
    val antiSpamBarkLiftDb: Double = 0.0,
    val lastAmbientCalibrationEpochMs: Long = 0L
) {
    val safeCooldownMinutes: Int get() = switchCooldownMinutes.coerceIn(MIN_COOLDOWN_MINUTES, MAX_COOLDOWN_MINUTES)
    val safeCooldownMs: Long get() = safeCooldownMinutes * 60_000L
    val safeAmbientRecalibrateMinutes: Int
        get() = if (ambientRecalibrateIntervalMinutes <= 0) 0 else ambientRecalibrateIntervalMinutes.coerceIn(MIN_AMBIENT_RECALIBRATE_MINUTES, MAX_AMBIENT_RECALIBRATE_MINUTES)
    val safeAmbientRecalibrateIntervalMs: Long get() = safeAmbientRecalibrateMinutes * 60_000L
    val safeNightStartHour: Int get() = nightStartHour.coerceIn(0, 23)
    val safeNightEndHour: Int get() = nightEndHour.coerceIn(0, 23)

    fun isPaused(nowEpochMs: Long): Boolean =
        nowEpochMs > 0L && pausedUntilEpochMs > nowEpochMs

    fun remainingPauseMinutes(nowEpochMs: Long): Int =
        if (!isPaused(nowEpochMs)) 0 else ((pausedUntilEpochMs - nowEpochMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

    fun isWithinNightHours(hourOfDay24: Int): Boolean {
        if (!respectNightQuietHours) return false
        val h = hourOfDay24.coerceIn(0, 23)
        val start = safeNightStartHour
        val end = safeNightEndHour
        return when {
            start == end -> false
            start > end -> h >= start || h < end
            else -> h in start until end
        }
    }

    fun matchTrustedWifiZone(wifiHashHex: String?): TrustedWifiZone? {
        val norm = wifiHashHex?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return trustedWifiZones.firstOrNull { it.hashHex.equals(norm, ignoreCase = true) }?.zone
    }

    companion object {
        const val MIN_COOLDOWN_MINUTES = 2
        const val MAX_COOLDOWN_MINUTES = 60
        const val DEFAULT_COOLDOWN_MINUTES = 10
        const val MIN_AMBIENT_RECALIBRATE_MINUTES = 1
        const val MAX_AMBIENT_RECALIBRATE_MINUTES = 60
        const val DEFAULT_AMBIENT_RECALIBRATE_MINUTES = 5
        const val AMBIENT_DRIFT_RECALIBRATE_DB = 4.0
        const val DEFAULT_NIGHT_START_HOUR = 23
        const val DEFAULT_NIGHT_END_HOUR = 7
        const val DEFAULT_PAUSE_DURATION_MS = 60 * 60_000L
        val Defaults = AutoProfileConfig()
    }
}

/**
 * Robust pure-Kotlin estimator of the ambient room noise floor from recent calm
 * spectrum history frames (40th percentile rejects transient door slams / coughs).
 */
object AmbientNoiseEstimator {
    fun estimateFloorDbfs(recentCalmSamples: List<Double>, fallbackDbfs: Double?): Double? {
        val valid = recentCalmSamples
            .asSequence()
            .filter { it.isFinite() && it in -100.0..0.0 }
            .toList()
            .sorted()
        if (valid.isEmpty()) {
            return fallbackDbfs?.takeIf { it.isFinite() && it in -100.0..0.0 }
        }
        val idx = ((valid.size - 1) * 0.40).roundToInt().coerceIn(0, valid.lastIndex)
        return valid[idx]
    }
}

data class EnvironmentContextSnapshot(
    val onWifi: Boolean = false,
    /** True ONLY when the currently connected Wi-Fi network itself is open/unsecured (not a neighbor AP). */
    val openOrUnsecuredWifi: Boolean = false,
    /** Local SHA-256 fingerprint of the currently connected Wi-Fi (Zero-PII). */
    val connectedWifiHash: String? = null,
    val onCellularData: Boolean = false,
    val ambientDbfs: Double? = null,
    /** 40th percentile ambient level strictly in the 300..2500 Hz bark band. */
    val barkBandFloorDbfs: Double? = null,
    /** 40th percentile ambient noise floor strictly in the 17.5..21.5 kHz ultrasonic band. */
    val hfFloorDbfs: Double? = null,
    /** Interquartile spread (p75 - p25) in dB of the 17.5..21.5 kHz HF band. */
    val hfSpreadDb: Double? = null,
    /** Current anti-spam adaptive lift for broadband peak trigger (0..8 dB). */
    val peakAntiSpamLiftDb: Double = 0.0,
    /** Current anti-spam adaptive lift for dog-bark trigger (0..8 dB). */
    val barkAntiSpamLiftDb: Double = 0.0,
    /** Cell tower handovers within the recent sliding window (e.g. last 15 min). */
    val recentCellChanges: Int = 0,
    val hourOfDay24: Int = 12,
    val liveUltrasonicDetected: Boolean = false,
    val cellAnomalyActive: Boolean = false,
    val nearbyMicDevicesCount: Int = 0
)

/**
 * Full coordinated trigger & sensor hardening plan generated locally by Auto-Profile.
 * Never selects screen-hijacking actions (e.g. OPEN_AIRPLANE_MODE) automatically.
 */
data class AutoTriggerPlan(
    val ultrasonicEnabled: Boolean,
    val ultrasonicCooldownSec: Int,
    val ultrasonicAction: SurveillanceReactionAction,
    val ultrasonicDurationSec: Int,
    val ultrasonicVolumePercent: Int,
    val ultrasonicMinConsecutiveFrames: Int = UltrasonicTriggerConfig.DEFAULT_MIN_CONSECUTIVE_FRAMES,
    val ultrasonicMinSnrDb: Double = UltrasonicTriggerConfig.DEFAULT_MIN_SNR_DB,
    val ultrasonicMinPeakDbfs: Double = UltrasonicTriggerConfig.DEFAULT_MIN_PEAK_DBFS,
    val ultrasonicIgnoreSteadyHum: Boolean = true,
    val recommendedMicSource: AudioCaptureSourcePreference? = null,
    val peakEnabled: Boolean,
    val peakThresholdDbfs: Double,
    val peakCooldownSec: Int,
    val peakAction: SurveillanceReactionAction,
    val peakDurationSec: Int,
    val peakVolumePercent: Int,
    val barkEnabled: Boolean,
    val barkThresholdDbfs: Double,
    val barkMinBursts: Int,
    val barkCooldownSec: Int,
    val barkResponseMode: TriggerResponseMode,
    val barkHighFreqHz: Int,
    val barkDurationMs: Int,
    val barkVolumePercent: Int,
    val cameraAlertsNotify: Boolean,
    val cellAlertsNotify: Boolean,
    val usbMonitorEnabled: Boolean,
    val usbAlertOnDataChannel: Boolean,
    val summaryRu: String,
    val summaryEn: String
) {
    fun applyToMonitor(
        current: BackgroundMonitorConfig,
        preserveManualReactionTuning: Boolean = false,
        adaptUltrasonicQualification: Boolean = true
    ): BackgroundMonitorConfig {
        val nextUsReaction = if (preserveManualReactionTuning) {
            current.ultrasonicTrigger.reaction
        } else {
            current.ultrasonicTrigger.reaction.copy(
                action = ultrasonicAction,
                maxVolumePercent = ultrasonicVolumePercent
            ).withDurationTiming(FlexibleTimingSpec.fromSeconds(ultrasonicDurationSec))
        }

        val usBase = current.ultrasonicTrigger.copy(
            enabled = ultrasonicEnabled,
            notifyOnTrigger = current.ultrasonicTrigger.notifyOnTrigger,
            reaction = nextUsReaction,
            minConsecutiveFrames = if (adaptUltrasonicQualification) ultrasonicMinConsecutiveFrames else current.ultrasonicTrigger.minConsecutiveFrames,
            minSnrDb = if (adaptUltrasonicQualification) ultrasonicMinSnrDb else current.ultrasonicTrigger.minSnrDb,
            minPeakDbfs = if (adaptUltrasonicQualification) ultrasonicMinPeakDbfs else current.ultrasonicTrigger.minPeakDbfs,
            ignoreSteadyElectronicsHum = if (adaptUltrasonicQualification) ultrasonicIgnoreSteadyHum else current.ultrasonicTrigger.ignoreSteadyElectronicsHum
        )
        val nextUs = if (preserveManualReactionTuning) {
            usBase
        } else {
            usBase.withCooldownTiming(FlexibleTimingSpec.fromSeconds(ultrasonicCooldownSec))
        }

        val nextPeakReaction = if (preserveManualReactionTuning) {
            current.spectrumPeakTrigger.reaction
        } else {
            current.spectrumPeakTrigger.reaction.copy(
                action = peakAction,
                maxVolumePercent = peakVolumePercent
            ).withDurationTiming(FlexibleTimingSpec.fromSeconds(peakDurationSec))
        }

        val peakBase = current.spectrumPeakTrigger.copy(
            enabled = peakEnabled,
            notifyOnTrigger = current.spectrumPeakTrigger.notifyOnTrigger,
            thresholdDbfs = peakThresholdDbfs,
            reaction = nextPeakReaction
        )
        val nextPeak = if (preserveManualReactionTuning) {
            peakBase
        } else {
            peakBase.withCooldownTiming(FlexibleTimingSpec.fromSeconds(peakCooldownSec))
        }

        val nextMicSource = if (!preserveManualReactionTuning && adaptUltrasonicQualification && recommendedMicSource != null) {
            recommendedMicSource
        } else {
            current.micCaptureSource
        }

        return current.copy(
            backgroundMonitoringEnabled = true,
            notificationsEnabled = current.notificationsEnabled,
            cameraAlertsNotify = current.cameraAlertsNotify,
            cellAlertsNotify = current.cellAlertsNotify,
            monitorBarkTrigger = barkEnabled,
            ultrasonicTrigger = nextUs,
            spectrumPeakTrigger = nextPeak,
            micCaptureSource = nextMicSource
        )
    }

    fun applyToTrigger(
        current: AcousticTriggerConfig,
        preserveManualReactionTuning: Boolean = false
    ): AcousticTriggerConfig {
        if (preserveManualReactionTuning) {
            return current.copy(
                thresholdDbfs = barkThresholdDbfs,
                minBurstsInWindow = barkMinBursts,
                notifyOnTrigger = current.notifyOnTrigger
            )
        }
        return current.copy(
            thresholdDbfs = barkThresholdDbfs,
            minBurstsInWindow = barkMinBursts,
            notifyOnTrigger = current.notifyOnTrigger,
            responseMode = barkResponseMode,
            highFreqHz = barkHighFreqHz,
            responseDurationMs = barkDurationMs,
            maxVolumePercent = barkVolumePercent
        ).withCooldownTiming(FlexibleTimingSpec.fromSeconds(barkCooldownSec))
            .withDurationTiming(FlexibleTimingSpec.fromSeconds((barkDurationMs / 1_000).coerceAtLeast(1)))
    }

    fun applyToUsb(current: UsbSecurityConfig): UsbSecurityConfig = current.copy(
        monitorEnabled = usbMonitorEnabled,
        alertOnDataChannel = usbAlertOnDataChannel
    )
}

data class AutoProfileRecommendation(
    val baseProfile: AppEnvironmentProfile,
    val calibratedProfile: AppEnvironmentProfile,
    val calibratedThresholdDbfs: Double,
    val observedAmbientDbfs: Double?,
    val observedBarkFloorDbfs: Double? = null,
    val observedHfFloorDbfs: Double? = null,
    val appliedPeakAntiSpamLiftDb: Double = 0.0,
    val appliedBarkAntiSpamLiftDb: Double = 0.0,
    val triggerPlan: AutoTriggerPlan,
    val matchedTrustedWifiZone: TrustedWifiZone? = null,
    val reasonRu: String,
    val reasonEn: String,
    val cooldownActive: Boolean = false,
    val pausedActive: Boolean = false
)

object AutoAdaptiveProfileEngine {
    fun evaluate(
        context: EnvironmentContextSnapshot,
        config: AutoProfileConfig,
        currentDiscreet: DiscreetModeConfig = DiscreetModeConfig.Defaults,
        nowEpochMs: Long = 0L
    ): AutoProfileRecommendation {
        val isNight = config.isWithinNightHours(context.hourOfDay24)
        val ambient = context.ambientDbfs?.takeIf { it.isFinite() && it in -100.0..0.0 }
        val barkFloor = context.barkBandFloorDbfs?.takeIf { it.isFinite() && it in -120.0..0.0 }
        val hfFloor = context.hfFloorDbfs?.takeIf { it.isFinite() && it in -120.0..0.0 }
        val hfSpread = context.hfSpreadDb?.takeIf { it.isFinite() && it >= 0.0 }
        val connectedOpenWifi = context.onWifi && context.openOrUnsecuredWifi
        val matchedZone = if (!config.zeroTrustWifi && context.onWifi && !connectedOpenWifi) {
            config.matchTrustedWifiZone(context.connectedWifiHash)
        } else null
        val highThreat = context.liveUltrasonicDetected || context.cellAnomalyActive || connectedOpenWifi
        val effectivePeakLift = if (config.autoAntiSpamLiftEnabled && !highThreat) {
            context.peakAntiSpamLiftDb.coerceIn(0.0, TriggerAntiSpamTracker.MAX_LIFT_DB)
        } else 0.0
        val effectiveBarkLift = if (config.autoAntiSpamLiftEnabled && !highThreat) {
            context.barkAntiSpamLiftDb.coerceIn(0.0, TriggerAntiSpamTracker.MAX_LIFT_DB)
        } else 0.0

        val chosen = when {
            // Connected to open/unsecured Wi-Fi, frequent recent cell handovers, or active cellular anomaly -> Travel / high vigilance
            connectedOpenWifi || context.recentCellChanges >= 3 || context.cellAnomalyActive ->
                AppEnvironmentProfileCatalog.TRAVEL
            // No Wi-Fi (outdoors / mobile) -> Outdoors
            !context.onWifi ->
                AppEnvironmentProfileCatalog.OUTDOOR
            // Optional acoustic-only zone hints (strictly disabled in Zero-Trust mode)
            matchedZone == TrustedWifiZone.OFFICE && (!isNight || context.liveUltrasonicDetected) ->
                AppEnvironmentProfileCatalog.OFFICE
            matchedZone == TrustedWifiZone.HOME ->
                if (isNight && !context.liveUltrasonicDetected) AppEnvironmentProfileCatalog.STEALTH
                else AppEnvironmentProfileCatalog.INDOOR
            // Wi-Fi + nearby mic devices or moderate speech ambient during daytime -> Office / Meeting
            context.onWifi && !isNight && (context.nearbyMicDevicesCount >= 2 || (ambient != null && ambient in -46.0..-28.0)) ->
                AppEnvironmentProfileCatalog.OFFICE
            // Wi-Fi + quiet night (unless live ultrasonic attack active) -> Stealth
            context.onWifi && isNight && !context.liveUltrasonicDetected ->
                AppEnvironmentProfileCatalog.STEALTH
            else ->
                AppEnvironmentProfileCatalog.INDOOR
        }

        val noiseMarginDb = when (config.defenseLevel) {
            AutoTriggerDefenseLevel.MAX_SHIELD -> 10.0
            AutoTriggerDefenseLevel.BALANCED_MASKING -> 12.0
            AutoTriggerDefenseLevel.SILENT_NOTIFY -> 14.0
        }

        val calibratedThreshold = if (config.autoCalibrateNoiseThreshold && ambient != null) {
            (ambient + noiseMarginDb + effectivePeakLift).coerceIn(-45.0, -10.0).roundToInt().toDouble()
        } else {
            (chosen.peakTriggerThresholdDbfs + effectivePeakLift).coerceIn(-45.0, -10.0)
        }

        // In Zero-Trust mode, NEVER relax BS blacklist strictness (always minMisses = 1) even on Wi-Fi
        val strictBlacklist = config.zeroTrustWifi ||
            config.defenseLevel == AutoTriggerDefenseLevel.MAX_SHIELD ||
            highThreat ||
            chosen.id in setOf(
                AppEnvironmentProfileCatalog.TRAVEL.id,
                AppEnvironmentProfileCatalog.OFFICE.id,
                AppEnvironmentProfileCatalog.STEALTH.id
            )

        val triggerPlan = buildTriggerPlan(
            chosen = chosen,
            context = context,
            config = config,
            ambient = ambient,
            barkFloor = barkFloor,
            hfFloor = hfFloor,
            hfSpread = hfSpread,
            effectiveBarkLift = effectiveBarkLift,
            calibratedThreshold = calibratedThreshold,
            highThreat = highThreat
        )

        val effectiveProfile = chosen.copy(
            backgroundMonitoringEnabled = true,
            ultrasonicTriggerEnabled = triggerPlan.ultrasonicEnabled,
            peakTriggerThresholdDbfs = calibratedThreshold,
            barkTriggerEnabled = triggerPlan.barkEnabled,
            discreetModeEnabled = if (config.keepDiscreetUntouched) currentDiscreet.enabled else chosen.discreetModeEnabled,
            discreetPreset = if (config.keepDiscreetUntouched) currentDiscreet.notificationPreset else chosen.discreetPreset,
            autoVerifyEachCell = if (config.adaptCellularAndTravelRules) true else chosen.autoVerifyEachCell,
            verifyNeighborCells = if (config.adaptCellularAndTravelRules) true else chosen.verifyNeighborCells,
            autoBlacklistEnabled = true,
            blacklistMinMisses = if (strictBlacklist) 1 else chosen.blacklistMinMisses
        )

        val reasonsRu = ArrayList<String>(7)
        val reasonsEn = ArrayList<String>(7)
        when {
            connectedOpenWifi -> {
                reasonsRu += "подключён открытый Wi-Fi"
                reasonsEn += "connected to open Wi-Fi"
            }
            config.zeroTrustWifi && context.onWifi -> {
                reasonsRu += "Wi-Fi (Zero-Trust)"
                reasonsEn += "Wi-Fi (Zero-Trust)"
            }
            matchedZone == TrustedWifiZone.HOME -> {
                reasonsRu += "акустическая зона (Дом)"
                reasonsEn += "acoustic zone (Home)"
            }
            matchedZone == TrustedWifiZone.OFFICE -> {
                reasonsRu += "акустическая зона (Офис)"
                reasonsEn += "acoustic zone (Office)"
            }
            context.onWifi -> {
                reasonsRu += "Wi-Fi (недоверенный)"
                reasonsEn += "Wi-Fi (untrusted)"
            }
            else -> {
                reasonsRu += "вне Wi-Fi (улица/мобильная)"
                reasonsEn += "off Wi-Fi (outdoors/mobile)"
            }
        }
        if (context.cellAnomalyActive) {
            reasonsRu += "аномалия БС"
            reasonsEn += "cell anomaly"
        }
        if (context.liveUltrasonicDetected) {
            reasonsRu += "активен ВЧ/УЗ-пик"
            reasonsEn += "live HF/US peak"
        }
        if (context.recentCellChanges >= 3) {
            reasonsRu += "частая смена БС за 15 мин (${context.recentCellChanges})"
            reasonsEn += "frequent 15m cell handovers (${context.recentCellChanges})"
        }
        if (ambient != null) {
            reasonsRu += "фон ${ambient.roundToInt()} dBFS → пик ${calibratedThreshold.roundToInt()} dBFS"
            reasonsEn += "floor ${ambient.roundToInt()} dBFS → peak ${calibratedThreshold.roundToInt()} dBFS"
        }
        if (hfFloor != null) {
            reasonsRu += "ВЧ-пол ${hfFloor.roundToInt()} → УЗ ${triggerPlan.ultrasonicMinPeakDbfs.roundToInt()} dBFS / SNR ${triggerPlan.ultrasonicMinSnrDb.roundToInt()} дБ"
            reasonsEn += "HF floor ${hfFloor.roundToInt()} → US ${triggerPlan.ultrasonicMinPeakDbfs.roundToInt()} dBFS / SNR ${triggerPlan.ultrasonicMinSnrDb.roundToInt()} dB"
        }
        if (effectivePeakLift > 0.0 || effectiveBarkLift > 0.0) {
            val liftMax = maxOf(effectivePeakLift, effectiveBarkLift).roundToInt()
            reasonsRu += "анти-спам +${liftMax} дБ"
            reasonsEn += "anti-spam +${liftMax} dB"
        }
        if (isNight) {
            reasonsRu += "ночное время (${formatHour(config.safeNightStartHour)}–${formatHour(config.safeNightEndHour)})"
            reasonsEn += "night hours (${formatHour(config.safeNightStartHour)}–${formatHour(config.safeNightEndHour)})"
        }
        if (config.autoAdaptTriggers) {
            reasonsRu += triggerPlan.summaryRu
            reasonsEn += triggerPlan.summaryEn
        }

        val paused = config.isPaused(nowEpochMs)
        val ambientDriftExceeded = config.autoCalibrateNoiseThreshold && (
            (ambient != null && config.lastAmbientDbfs != null &&
                kotlin.math.abs(ambient - config.lastAmbientDbfs) >= AutoProfileConfig.AMBIENT_DRIFT_RECALIBRATE_DB) ||
                (hfFloor != null && config.lastHfFloorDbfs != null &&
                    kotlin.math.abs(hfFloor - config.lastHfFloorDbfs) >= AutoProfileConfig.AMBIENT_DRIFT_RECALIBRATE_DB) ||
                (barkFloor != null && config.lastBarkFloorDbfs != null &&
                    kotlin.math.abs(barkFloor - config.lastBarkFloorDbfs) >= AutoProfileConfig.AMBIENT_DRIFT_RECALIBRATE_DB) ||
                kotlin.math.abs(effectivePeakLift - config.antiSpamPeakLiftDb) >= 1.5 ||
                kotlin.math.abs(effectiveBarkLift - config.antiSpamBarkLiftDb) >= 1.5
            )
        val periodicAmbientDue = config.autoCalibrateNoiseThreshold &&
            (ambient != null || hfFloor != null || barkFloor != null) &&
            nowEpochMs > 0L &&
            config.safeAmbientRecalibrateIntervalMs > 0L &&
            config.lastAmbientCalibrationEpochMs > 0L &&
            (nowEpochMs - config.lastAmbientCalibrationEpochMs) >= config.safeAmbientRecalibrateIntervalMs

        val inCooldown = paused || (
            nowEpochMs > 0L &&
                config.lastAutoSwitchEpochMs > 0L &&
                config.lastDetectedProfileId == chosen.id &&
                !highThreat &&
                !(ambientDriftExceeded && periodicAmbientDue) &&
                (nowEpochMs - config.lastAutoSwitchEpochMs) < config.safeCooldownMs
            )

        return AutoProfileRecommendation(
            baseProfile = chosen,
            calibratedProfile = effectiveProfile,
            calibratedThresholdDbfs = calibratedThreshold,
            observedAmbientDbfs = ambient,
            observedBarkFloorDbfs = barkFloor,
            observedHfFloorDbfs = hfFloor,
            appliedPeakAntiSpamLiftDb = effectivePeakLift,
            appliedBarkAntiSpamLiftDb = effectiveBarkLift,
            triggerPlan = triggerPlan,
            matchedTrustedWifiZone = matchedZone,
            reasonRu = "${chosen.nameRu}: ${reasonsRu.joinToString(" · ")}",
            reasonEn = "${chosen.nameEn}: ${reasonsEn.joinToString(" · ")}",
            cooldownActive = inCooldown,
            pausedActive = paused
        )
    }

    private fun buildTriggerPlan(
        chosen: AppEnvironmentProfile,
        context: EnvironmentContextSnapshot,
        config: AutoProfileConfig,
        ambient: Double?,
        barkFloor: Double?,
        hfFloor: Double?,
        hfSpread: Double?,
        effectiveBarkLift: Double,
        calibratedThreshold: Double,
        highThreat: Boolean
    ): AutoTriggerPlan {
        val level = config.defenseLevel
        val isOutdoor = chosen.id == AppEnvironmentProfileCatalog.OUTDOOR.id
        val isOffice = chosen.id == AppEnvironmentProfileCatalog.OFFICE.id
        val isTravel = chosen.id == AppEnvironmentProfileCatalog.TRAVEL.id
        val isStealth = chosen.id == AppEnvironmentProfileCatalog.STEALTH.id
        val preferredUsMasking = config.preferredUltrasonicNoise.toReactionAction()

        // 1. Ultrasonic / HF Surveillance trigger (never hijacks screen into Airplane Settings)
        val usCooldown = when {
            highThreat || level == AutoTriggerDefenseLevel.MAX_SHIELD -> 5
            config.zeroTrustWifi -> 8
            isOffice || isStealth -> 15
            else -> 10
        }
        val (usAction, usDurationSec, usVolume) = when (level) {
            AutoTriggerDefenseLevel.SILENT_NOTIFY ->
                Triple(SurveillanceReactionAction.NOTIFY_ONLY, 30, 50)
            AutoTriggerDefenseLevel.BALANCED_MASKING -> when {
                isStealth && !context.liveUltrasonicDetected && config.nightReactionMode == AutoNightReactionMode.NOTIFY_ONLY ->
                    Triple(SurveillanceReactionAction.NOTIFY_ONLY, 20, 35)
                isStealth ->
                    Triple(preferredUsMasking, 20, 35)
                isOffice || chosen.id == AppEnvironmentProfileCatalog.INDOOR.id ->
                    Triple(preferredUsMasking, 20, 60)
                else ->
                    Triple(preferredUsMasking, 25, 70)
            }
            AutoTriggerDefenseLevel.MAX_SHIELD -> when {
                isStealth && !context.liveUltrasonicDetected && config.nightReactionMode == AutoNightReactionMode.NOTIFY_ONLY ->
                    Triple(SurveillanceReactionAction.NOTIFY_ONLY, 30, 35)
                isStealth ->
                    Triple(preferredUsMasking, 30, 35)
                isOffice || chosen.id == AppEnvironmentProfileCatalog.INDOOR.id ->
                    Triple(preferredUsMasking, 45, 70)
                else ->
                    Triple(preferredUsMasking, 60, 80)
            }
        }

        // Ultrasonic qualification parameters tuned directly from real HF band (17.5..21.5 kHz) when sampled
        val noisyEnvironment = isOutdoor || isTravel || (ambient != null && ambient > -36.0)
        val usFrames = when {
            level == AutoTriggerDefenseLevel.MAX_SHIELD && !noisyEnvironment -> 2
            noisyEnvironment && level != AutoTriggerDefenseLevel.MAX_SHIELD -> 4
            else -> 3
        }
        val (usMinPeak, usMinSnr) = if (config.autoCalibrateNoiseThreshold && hfFloor != null) {
            TriggerBandCalibrationSession.computeUltrasonicThresholds(
                hfFloorDbfs = hfFloor,
                hfSpreadDb = hfSpread,
                defenseLevel = level,
                noisyEnvironment = noisyEnvironment
            )
        } else {
            val fallbackSnr = when {
                level == AutoTriggerDefenseLevel.MAX_SHIELD -> 12.0
                noisyEnvironment -> 16.0
                else -> 14.0
            }
            val fallbackPeak = when {
                level == AutoTriggerDefenseLevel.MAX_SHIELD -> -82.0
                noisyEnvironment -> -70.0
                else -> -76.0
            }
            fallbackPeak to fallbackSnr
        }
        val recommendedMicSource = when (level) {
            AutoTriggerDefenseLevel.MAX_SHIELD -> AudioCaptureSourcePreference.MIC_BOOSTED
            AutoTriggerDefenseLevel.BALANCED_MASKING -> AudioCaptureSourcePreference.AUTO_UNPROCESSED
            AutoTriggerDefenseLevel.SILENT_NOTIFY -> AudioCaptureSourcePreference.AUTO_UNPROCESSED
        }

        // 2. Broadband Spectrum Peak trigger
        val peakCooldown = if (highThreat || level == AutoTriggerDefenseLevel.MAX_SHIELD) 8 else 15
        val peakAction = if (level == AutoTriggerDefenseLevel.MAX_SHIELD && (isOffice || isTravel || highThreat)) {
            SurveillanceReactionAction.MASKING_SPEECH_NOISE
        } else {
            SurveillanceReactionAction.NOTIFY_ONLY
        }
        val peakDurationSec = if (peakAction == SurveillanceReactionAction.NOTIFY_ONLY) 20 else 30
        val peakVolume = if (isStealth) 35 else 60

        // 3. Dog-bark / impulsive burst trigger (calibrated strictly from 300..2500 Hz bark band when sampled)
        val barkEnabled = when (config.barkPolicy) {
            AutoBarkPolicy.ALWAYS_ON -> true
            AutoBarkPolicy.ALWAYS_OFF -> false
            AutoBarkPolicy.OUTDOOR_ONLY -> isOutdoor || (isTravel && !context.onWifi)
        }
        val barkRefFloor = barkFloor ?: ambient
        val barkMargin = when (level) {
            AutoTriggerDefenseLevel.MAX_SHIELD -> 12.0
            AutoTriggerDefenseLevel.BALANCED_MASKING -> 14.0
            AutoTriggerDefenseLevel.SILENT_NOTIFY -> 16.0
        }
        val barkThreshold = if (config.autoCalibrateNoiseThreshold && barkRefFloor != null) {
            (barkRefFloor + barkMargin + effectiveBarkLift).coerceIn(-32.0, -8.0).roundToInt().toDouble()
        } else {
            (-16.0 + effectiveBarkLift).coerceIn(-32.0, -8.0)
        }
        val barkMinBursts = if (level == AutoTriggerDefenseLevel.MAX_SHIELD) 2 else 3
        val barkCooldown = if (level == AutoTriggerDefenseLevel.MAX_SHIELD) 8 else 12
        val (barkMode, barkFreqHz, barkDurationMs, barkVol) = when {
            !barkEnabled || level == AutoTriggerDefenseLevel.SILENT_NOTIFY ->
                Quad(TriggerResponseMode.NOTIFY_ONLY, 18_000, 3_000, 55)
            level == AutoTriggerDefenseLevel.BALANCED_MASKING ->
                Quad(TriggerResponseMode.HIGH_FREQ_TONE, 18_000, 3_000, 60)
            else ->
                Quad(TriggerResponseMode.HIGH_FREQ_TONE, 18_500, 5_000, 75)
        }

        val usShortRu = when (usAction) {
            SurveillanceReactionAction.NOTIFY_ONLY -> "уведомл."
            SurveillanceReactionAction.MASKING_WHITE_NOISE -> "бел. шум ${usDurationSec}с"
            SurveillanceReactionAction.MASKING_SPEECH_NOISE -> "реч. шум ${usDurationSec}с"
            SurveillanceReactionAction.MASKING_PINK_NOISE -> "роз. шум ${usDurationSec}с"
            else -> usAction.label(true)
        }
        val usShortEn = when (usAction) {
            SurveillanceReactionAction.NOTIFY_ONLY -> "notify"
            SurveillanceReactionAction.MASKING_WHITE_NOISE -> "white mask ${usDurationSec}s"
            SurveillanceReactionAction.MASKING_SPEECH_NOISE -> "speech mask ${usDurationSec}s"
            SurveillanceReactionAction.MASKING_PINK_NOISE -> "pink mask ${usDurationSec}s"
            else -> usAction.label(false)
        }
        val barkShortRu = if (barkEnabled) {
            if (barkMode == TriggerResponseMode.HIGH_FREQ_TONE) "Лай: ВЧ ${barkFreqHz / 1000.0} кГц" else "Лай: ВКЛ"
        } else {
            "Лай: ВЫКЛ"
        }
        val barkShortEn = if (barkEnabled) {
            if (barkMode == TriggerResponseMode.HIGH_FREQ_TONE) "Bark: HF ${barkFreqHz / 1000.0} kHz" else "Bark: ON"
        } else {
            "Bark: OFF"
        }

        return AutoTriggerPlan(
            ultrasonicEnabled = true,
            ultrasonicCooldownSec = usCooldown,
            ultrasonicAction = usAction,
            ultrasonicDurationSec = usDurationSec,
            ultrasonicVolumePercent = usVolume,
            ultrasonicMinConsecutiveFrames = usFrames,
            ultrasonicMinSnrDb = usMinSnr,
            ultrasonicMinPeakDbfs = usMinPeak,
            ultrasonicIgnoreSteadyHum = true,
            recommendedMicSource = recommendedMicSource,
            peakEnabled = true,
            peakThresholdDbfs = calibratedThreshold,
            peakCooldownSec = peakCooldown,
            peakAction = peakAction,
            peakDurationSec = peakDurationSec,
            peakVolumePercent = peakVolume,
            barkEnabled = barkEnabled,
            barkThresholdDbfs = barkThreshold,
            barkMinBursts = barkMinBursts,
            barkCooldownSec = barkCooldown,
            barkResponseMode = barkMode,
            barkHighFreqHz = barkFreqHz,
            barkDurationMs = barkDurationMs,
            barkVolumePercent = barkVol,
            cameraAlertsNotify = true,
            cellAlertsNotify = true,
            usbMonitorEnabled = true,
            usbAlertOnDataChannel = true,
            summaryRu = "Триггеры → УЗ: $usShortRu · $barkShortRu · USB/БС ВКЛ",
            summaryEn = "Triggers → US: $usShortEn · $barkShortEn · USB/BS ON"
        )
    }

    private fun formatHour(hour: Int): String = "${hour.coerceIn(0, 23).toString().padStart(2, '0')}:00"

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
