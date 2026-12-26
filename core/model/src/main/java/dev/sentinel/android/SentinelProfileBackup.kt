package dev.sentinel.android

/**
 * Pure-Kotlin portable backup payload for Sentinel environment profiles,
 * Auto-Profile configuration (including Zero-PII hashed trusted Wi-Fi zones),
 * and acoustic ultrasonic beacon ignore/notify rules.
 *
 * Designed to be wrapped inside an authenticated passphrase-encrypted container (.sprofile).
 */
data class SentinelProfileBackupPayload(
    val activeProfileId: String? = null,
    val customProfiles: List<AppEnvironmentProfile> = emptyList(),
    val autoProfileConfig: AutoProfileConfig = AutoProfileConfig.Defaults,
    val beaconRules: List<BeaconRule> = emptyList()
)

object SentinelProfileBackupCodec {
    private const val HEADER = "SENTINEL_PROFILE_BACKUP_V1"
    private const val MAX_LINES = 128

    fun encode(payload: SentinelProfileBackupPayload): String {
        val auto = payload.autoProfileConfig
        val lines = ArrayList<String>(24)
        lines += HEADER
        lines += "active_profile_id=${sanitize(payload.activeProfileId.orEmpty())}"
        lines += "auto_enabled=${auto.enabled}"
        lines += "auto_apply_mode=${auto.applyMode.name}"
        lines += "auto_calib_noise=${auto.autoCalibrateNoiseThreshold}"
        lines += "auto_ambient_interval_min=${auto.safeAmbientRecalibrateMinutes}"
        lines += "auto_adapt_triggers=${auto.autoAdaptTriggers}"
        lines += "auto_defense_level=${auto.defenseLevel.name}"
        lines += "auto_us_noise=${auto.preferredUltrasonicNoise.name}"
        lines += "auto_bark_policy=${auto.barkPolicy.name}"
        lines += "auto_preserve_manual=${auto.preserveManualReactionTuning}"
        lines += "auto_adapt_us_qual=${auto.adaptUltrasonicQualification}"
        lines += "auto_anti_spam=${auto.autoAntiSpamLiftEnabled}"
        lines += "auto_zero_trust_wifi=${auto.zeroTrustWifi}"
        lines += "auto_adapt_cell=${auto.adaptCellularAndTravelRules}"
        lines += "auto_keep_discreet=${auto.keepDiscreetUntouched}"
        lines += "auto_night_enabled=${auto.respectNightQuietHours}"
        lines += "auto_night_start=${auto.safeNightStartHour}"
        lines += "auto_night_end=${auto.safeNightEndHour}"
        lines += "auto_night_mode=${auto.nightReactionMode.name}"
        lines += "auto_cooldown_min=${auto.safeCooldownMinutes}"
        lines += "trusted_wifi=${TrustedWifiEntry.serialize(auto.trustedWifiZones)}"
        lines += "beacon_rules=${BeaconRuleEngine.serialize(payload.beaconRules)}"
        val serializedCustom = AppEnvironmentProfileCatalog.serializeCustom(payload.customProfiles)
        if (serializedCustom.isNotBlank()) {
            for (profLine in serializedCustom.lineSequence()) {
                if (profLine.isNotBlank()) {
                    lines += "custom_profile=$profLine"
                }
            }
        }
        return lines.joinToString("\n")
    }

    fun decode(raw: String): SentinelProfileBackupPayload? {
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_LINES)
            .toList()
        if (lines.isEmpty() || lines.first() != HEADER) return null

        val kv = HashMap<String, String>()
        val customLines = ArrayList<String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim()
            if (key == "custom_profile") {
                customLines += value
            } else {
                kv[key] = value
            }
        }

        val auto = AutoProfileConfig(
            enabled = kv["auto_enabled"]?.toBooleanStrictOrNull() ?: false,
            applyMode = AutoProfileApplyMode.entries.firstOrNull { it.name == kv["auto_apply_mode"] }
                ?: AutoProfileApplyMode.AUTO_APPLY,
            autoCalibrateNoiseThreshold = kv["auto_calib_noise"]?.toBooleanStrictOrNull() ?: true,
            ambientRecalibrateIntervalMinutes = kv["auto_ambient_interval_min"]?.toIntOrNull()
                ?.coerceIn(0, AutoProfileConfig.MAX_AMBIENT_RECALIBRATE_MINUTES)
                ?: AutoProfileConfig.DEFAULT_AMBIENT_RECALIBRATE_MINUTES,
            autoAdaptTriggers = kv["auto_adapt_triggers"]?.toBooleanStrictOrNull() ?: true,
            defenseLevel = AutoTriggerDefenseLevel.entries.firstOrNull { it.name == kv["auto_defense_level"] }
                ?: AutoTriggerDefenseLevel.BALANCED_MASKING,
            preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.fromPref(kv["auto_us_noise"]),
            barkPolicy = AutoBarkPolicy.fromPref(kv["auto_bark_policy"]),
            preserveManualReactionTuning = kv["auto_preserve_manual"]?.toBooleanStrictOrNull() ?: false,
            adaptUltrasonicQualification = kv["auto_adapt_us_qual"]?.toBooleanStrictOrNull() ?: true,
            autoAntiSpamLiftEnabled = kv["auto_anti_spam"]?.toBooleanStrictOrNull() ?: true,
            zeroTrustWifi = kv["auto_zero_trust_wifi"]?.toBooleanStrictOrNull() ?: true,
            adaptCellularAndTravelRules = kv["auto_adapt_cell"]?.toBooleanStrictOrNull() ?: true,
            keepDiscreetUntouched = kv["auto_keep_discreet"]?.toBooleanStrictOrNull() ?: true,
            respectNightQuietHours = kv["auto_night_enabled"]?.toBooleanStrictOrNull() ?: true,
            nightStartHour = kv["auto_night_start"]?.toIntOrNull()?.coerceIn(0, 23)
                ?: AutoProfileConfig.DEFAULT_NIGHT_START_HOUR,
            nightEndHour = kv["auto_night_end"]?.toIntOrNull()?.coerceIn(0, 23)
                ?: AutoProfileConfig.DEFAULT_NIGHT_END_HOUR,
            nightReactionMode = AutoNightReactionMode.fromPref(kv["auto_night_mode"]),
            switchCooldownMinutes = kv["auto_cooldown_min"]?.toIntOrNull()
                ?.coerceIn(AutoProfileConfig.MIN_COOLDOWN_MINUTES, AutoProfileConfig.MAX_COOLDOWN_MINUTES)
                ?: AutoProfileConfig.DEFAULT_COOLDOWN_MINUTES,
            trustedWifiZones = TrustedWifiEntry.deserialize(kv["trusted_wifi"])
        )

        val customProfiles = if (customLines.isEmpty()) {
            emptyList()
        } else {
            AppEnvironmentProfileCatalog.deserializeCustom(customLines.joinToString("\n"))
        }
        val beaconRules = BeaconRuleEngine.deserialize(kv["beacon_rules"])
        val activeId = kv["active_profile_id"]?.takeIf { it.isNotBlank() }

        return SentinelProfileBackupPayload(
            activeProfileId = activeId,
            customProfiles = customProfiles,
            autoProfileConfig = auto,
            beaconRules = beaconRules
        )
    }

    private fun sanitize(input: String): String =
        input.replace("\n", "").replace("\r", "").take(64)
}
