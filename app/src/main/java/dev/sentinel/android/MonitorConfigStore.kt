package dev.sentinel.android

import android.content.Context

internal class MonitorConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun registerChangeListener(
        listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterChangeListener(
        listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun loadReaction(prefix: String, defaultAction: SurveillanceReactionAction): SurveillanceReactionConfig {
        val action = SurveillanceReactionAction.entries.firstOrNull {
            it.name == prefs.getString("${prefix}_action", defaultAction.name)
        } ?: defaultAction
        val media = ExternalMediaTarget.entries.firstOrNull {
            it.name == prefs.getString("${prefix}_media", ExternalMediaTarget.SYSTEM_MEDIA.name)
        } ?: ExternalMediaTarget.SYSTEM_MEDIA
        val wave = HfWaveformMode.entries.firstOrNull {
            it.name == prefs.getString("${prefix}_wave", HfWaveformMode.FREQUENCY_SWEEP.name)
        } ?: HfWaveformMode.FREQUENCY_SWEEP
        val durSec = prefs.getInt("${prefix}_dur_sec", 30).coerceIn(0, 3_600)
        val durTiming = FlexibleTimingSpec.deserialize(prefs.getString("${prefix}_dur_timing", null), durSec)
        return SurveillanceReactionConfig(
            action = action,
            mediaTarget = media,
            focusMediaApp = prefs.getBoolean("${prefix}_focus_app", false),
            hfWaveform = wave,
            highFreqHz = prefs.getInt("${prefix}_hf_hz", 18_500).coerceIn(14_000, 20_000),
            durationSeconds = durSec,
            maxVolumePercent = prefs.getInt("${prefix}_vol", 55).coerceIn(10, 85),
            durationTiming = durTiming
        )
    }

    private fun android.content.SharedPreferences.Editor.putReaction(prefix: String, r: SurveillanceReactionConfig) {
        putString("${prefix}_action", r.action.name)
        putString("${prefix}_media", r.mediaTarget.name)
        putBoolean("${prefix}_focus_app", r.focusMediaApp)
        putString("${prefix}_wave", r.hfWaveform.name)
        putInt("${prefix}_hf_hz", r.safeHighFreqHz)
        putInt("${prefix}_dur_sec", r.durationSeconds.coerceIn(0, 3_600))
        putString("${prefix}_dur_timing", r.durationTiming.serialize())
        putInt("${prefix}_vol", r.maxVolumePercent.coerceIn(10, 85))
    }

    fun loadMonitor(): BackgroundMonitorConfig {
        if (!prefs.getBoolean(KEY_AUTOSTART_V2_MIGRATED, false)) {
            prefs.edit()
                .putBoolean(KEY_AUTO_START_SPECTRUM, true)
                .putBoolean(KEY_BG_MONITOR, true)
                .putBoolean(KEY_AUTOSTART_V2_MIGRATED, true)
                .apply()
        }
        val startupDelaySec = prefs.getInt(KEY_STARTUP_DELAY, 2).coerceIn(0, 3_600)
        val startup = StartupPermissionConfig(
            promptOnStartup = prefs.getBoolean(KEY_STARTUP_PROMPT, true),
            delaySeconds = startupDelaySec,
            rememberChoice = prefs.getBoolean(KEY_STARTUP_REMEMBER, false),
            delayTiming = FlexibleTimingSpec.deserialize(prefs.getString(KEY_STARTUP_DELAY_TIMING, null), startupDelaySec)
        )
        val usCdSec = prefs.getInt(KEY_US_COOLDOWN, 10).coerceIn(0, 3_600)
        val usTrigger = UltrasonicTriggerConfig(
            enabled = prefs.getBoolean(KEY_US_ENABLED, true),
            notifyOnTrigger = prefs.getBoolean(KEY_US_NOTIFY, true),
            cooldownSeconds = usCdSec,
            reaction = loadReaction("us", SurveillanceReactionAction.NOTIFY_ONLY),
            cooldownTiming = FlexibleTimingSpec.deserialize(prefs.getString(KEY_US_COOLDOWN_TIMING, null), usCdSec),
            minConsecutiveFrames = prefs.getInt(KEY_US_MIN_FRAMES, UltrasonicTriggerConfig.DEFAULT_MIN_CONSECUTIVE_FRAMES)
                .coerceIn(UltrasonicTriggerConfig.MIN_CONSECUTIVE_FRAMES, UltrasonicTriggerConfig.MAX_CONSECUTIVE_FRAMES),
            minSnrDb = prefs.getFloat(KEY_US_MIN_SNR_DB, UltrasonicTriggerConfig.DEFAULT_MIN_SNR_DB.toFloat()).toDouble()
                .coerceIn(UltrasonicTriggerConfig.MIN_SNR_DB, UltrasonicTriggerConfig.MAX_SNR_DB),
            minPeakDbfs = prefs.getFloat(KEY_US_MIN_PEAK_DBFS, UltrasonicTriggerConfig.DEFAULT_MIN_PEAK_DBFS.toFloat()).toDouble()
                .coerceIn(UltrasonicTriggerConfig.MIN_PEAK_DBFS, UltrasonicTriggerConfig.MAX_PEAK_DBFS),
            ignoreSteadyElectronicsHum = prefs.getBoolean(KEY_US_IGNORE_PSU_HUM, true)
        )
        val peakCdSec = prefs.getInt(KEY_PEAK_COOLDOWN, 10).coerceIn(0, 3_600)
        val peakTrigger = SpectrumPeakTriggerConfig(
            enabled = prefs.getBoolean(KEY_PEAK_ENABLED, true),
            notifyOnTrigger = prefs.getBoolean(KEY_PEAK_NOTIFY, true),
            thresholdDbfs = prefs.getFloat(KEY_PEAK_DBFS, -25f).toDouble(),
            cooldownSeconds = peakCdSec,
            reaction = loadReaction("peak", SurveillanceReactionAction.NOTIFY_ONLY),
            cooldownTiming = FlexibleTimingSpec.deserialize(prefs.getString(KEY_PEAK_COOLDOWN_TIMING, null), peakCdSec)
        )
        val popupMode = AlertPopupMode.entries.firstOrNull {
            it.name == prefs.getString(KEY_ALERT_POPUP_MODE, AlertPopupMode.BACKGROUND_ONLY.name)
        } ?: AlertPopupMode.BACKGROUND_ONLY
        val journalSec = prefs.getInt(KEY_SPECTRUM_JOURNAL_INTERVAL, 15).coerceIn(0, 3_600)
        return BackgroundMonitorConfig(
            autoStartSpectrumOnMicGrant = prefs.getBoolean(KEY_AUTO_START_SPECTRUM, true),
            backgroundMonitoringEnabled = prefs.getBoolean(KEY_BG_MONITOR, true),
            spectrumJournalIntervalSeconds = journalSec,
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true),
            cameraAlertsNotify = prefs.getBoolean(KEY_CAMERA_ALERTS_NOTIFY, true),
            cellAlertsNotify = prefs.getBoolean(KEY_CELL_ALERTS_NOTIFY, true),
            alertPopupMode = popupMode,
            alertAirplaneShortcut = prefs.getBoolean(KEY_AIRPLANE_SHORTCUT, true),
            alertMusicShortcut = prefs.getBoolean(KEY_MUSIC_SHORTCUT, true),
            onlineMapTilesEnabled = prefs.getBoolean(KEY_ONLINE_TILES, true),
            startupPermissions = startup,
            ultrasonicTrigger = usTrigger,
            spectrumPeakTrigger = peakTrigger,
            monitorBarkTrigger = prefs.getBoolean(KEY_MONITOR_BARK, false),
            selfAudioFilter = SelfAudioFilterConfig(
                enabled = prefs.getBoolean(KEY_SELF_FILTER_ENABLED, true),
                ignoreSystemAndAppNotifications = prefs.getBoolean(KEY_SELF_FILTER_NOTIF, true),
                ignoreRingtonesAlarmsAndCalls = prefs.getBoolean(KEY_SELF_FILTER_CALLS, true),
                ignoreMediaPlayback = prefs.getBoolean(KEY_SELF_FILTER_MEDIA, true),
                ignoreSentinelOwnAudio = prefs.getBoolean(KEY_SELF_FILTER_OWN, true),
                postSoundGraceMs = prefs.getInt(KEY_SELF_FILTER_GRACE_MS, SelfAudioFilterConfig.DEFAULT_GRACE_MS)
                    .coerceIn(SelfAudioFilterConfig.MIN_GRACE_MS, SelfAudioFilterConfig.MAX_GRACE_MS)
            ),
            micCaptureSource = AudioCaptureSourcePreference.entries.firstOrNull {
                it.name == prefs.getString(KEY_MIC_CAPTURE_SOURCE, AudioCaptureSourcePreference.AUTO_UNPROCESSED.name)
            } ?: AudioCaptureSourcePreference.AUTO_UNPROCESSED,
            spectrumJournalTiming = FlexibleTimingSpec.deserialize(prefs.getString(KEY_SPECTRUM_JOURNAL_TIMING, null), journalSec)
        )
    }

    fun saveMonitor(config: BackgroundMonitorConfig) {
        prefs.edit().apply {
            putBoolean(KEY_AUTOSTART_V2_MIGRATED, true)
            putBoolean(KEY_AUTO_START_SPECTRUM, config.autoStartSpectrumOnMicGrant)
            putBoolean(KEY_BG_MONITOR, config.backgroundMonitoringEnabled)
            putInt(KEY_SPECTRUM_JOURNAL_INTERVAL, config.spectrumJournalIntervalSeconds.coerceIn(0, 3_600))
            putString(KEY_SPECTRUM_JOURNAL_TIMING, config.spectrumJournalTiming.serialize())
            putBoolean(KEY_NOTIFICATIONS_ENABLED, config.notificationsEnabled)
            putBoolean(KEY_CAMERA_ALERTS_NOTIFY, config.cameraAlertsNotify)
            putBoolean(KEY_CELL_ALERTS_NOTIFY, config.cellAlertsNotify)
            putString(KEY_ALERT_POPUP_MODE, config.alertPopupMode.name)
            putBoolean(KEY_AIRPLANE_SHORTCUT, config.alertAirplaneShortcut)
            putBoolean(KEY_MUSIC_SHORTCUT, config.alertMusicShortcut)
            putBoolean(KEY_ONLINE_TILES, config.onlineMapTilesEnabled)
            putBoolean(KEY_STARTUP_PROMPT, config.startupPermissions.promptOnStartup)
            putInt(KEY_STARTUP_DELAY, config.startupPermissions.delaySeconds.coerceIn(0, 3_600))
            putString(KEY_STARTUP_DELAY_TIMING, config.startupPermissions.delayTiming.serialize())
            putBoolean(KEY_STARTUP_REMEMBER, config.startupPermissions.rememberChoice)
            putBoolean(KEY_US_ENABLED, config.ultrasonicTrigger.enabled)
            putBoolean(KEY_US_NOTIFY, config.ultrasonicTrigger.notifyOnTrigger)
            putInt(KEY_US_COOLDOWN, config.ultrasonicTrigger.cooldownSeconds.coerceIn(0, 3_600))
            putString(KEY_US_COOLDOWN_TIMING, config.ultrasonicTrigger.cooldownTiming.serialize())
            putInt(KEY_US_MIN_FRAMES, config.ultrasonicTrigger.safeMinConsecutiveFrames)
            putFloat(KEY_US_MIN_SNR_DB, config.ultrasonicTrigger.safeMinSnrDb.toFloat())
            putFloat(KEY_US_MIN_PEAK_DBFS, config.ultrasonicTrigger.safeMinPeakDbfs.toFloat())
            putBoolean(KEY_US_IGNORE_PSU_HUM, config.ultrasonicTrigger.ignoreSteadyElectronicsHum)
            putReaction("us", config.ultrasonicTrigger.reaction)
            putBoolean(KEY_PEAK_ENABLED, config.spectrumPeakTrigger.enabled)
            putBoolean(KEY_PEAK_NOTIFY, config.spectrumPeakTrigger.notifyOnTrigger)
            putFloat(KEY_PEAK_DBFS, config.spectrumPeakTrigger.thresholdDbfs.toFloat())
            putInt(KEY_PEAK_COOLDOWN, config.spectrumPeakTrigger.cooldownSeconds.coerceIn(0, 3_600))
            putString(KEY_PEAK_COOLDOWN_TIMING, config.spectrumPeakTrigger.cooldownTiming.serialize())
            putReaction("peak", config.spectrumPeakTrigger.reaction)
            putBoolean(KEY_MONITOR_BARK, config.monitorBarkTrigger)
            putBoolean(KEY_SELF_FILTER_ENABLED, config.selfAudioFilter.enabled)
            putBoolean(KEY_SELF_FILTER_NOTIF, config.selfAudioFilter.ignoreSystemAndAppNotifications)
            putBoolean(KEY_SELF_FILTER_CALLS, config.selfAudioFilter.ignoreRingtonesAlarmsAndCalls)
            putBoolean(KEY_SELF_FILTER_MEDIA, config.selfAudioFilter.ignoreMediaPlayback)
            putBoolean(KEY_SELF_FILTER_OWN, config.selfAudioFilter.ignoreSentinelOwnAudio)
            putInt(KEY_SELF_FILTER_GRACE_MS, config.selfAudioFilter.safeGraceMs.toInt())
            putString(KEY_MIC_CAPTURE_SOURCE, config.micCaptureSource.name)
            apply()
        }
        SentinelMonitorService.refreshNotification(appContext)
    }

    fun resetMonitor(): BackgroundMonitorConfig {
        saveMonitor(BackgroundMonitorConfig.Defaults)
        return BackgroundMonitorConfig.Defaults
    }

    fun loadTrigger(): AcousticTriggerConfig {
        val cdSec = prefs.getInt(KEY_TRIG_COOLDOWN, 10).coerceIn(0, 3_600)
        val durMs = prefs.getInt(KEY_TRIG_DUR_MS, 2_000).coerceIn(0, 3_600_000)
        return AcousticTriggerConfig(
            thresholdDbfs = prefs.getFloat(KEY_TRIG_DBFS, -22f).toDouble(),
            minBurstsInWindow = prefs.getInt(KEY_TRIG_BURSTS, 2).coerceIn(1, 10),
            cooldownSeconds = cdSec,
            notifyOnTrigger = prefs.getBoolean(KEY_TRIG_NOTIFY, true),
            responseMode = TriggerResponseMode.entries.firstOrNull {
                it.name == prefs.getString(KEY_TRIG_MODE, TriggerResponseMode.NOTIFY_ONLY.name)
            } ?: TriggerResponseMode.NOTIFY_ONLY,
            hfWaveform = HfWaveformMode.entries.firstOrNull {
                it.name == prefs.getString(KEY_TRIG_WAVE, HfWaveformMode.FREQUENCY_SWEEP.name)
            } ?: HfWaveformMode.FREQUENCY_SWEEP,
            highFreqHz = prefs.getInt(KEY_TRIG_HF_HZ, 18_000).coerceIn(14_000, 20_000),
            responseDurationMs = durMs,
            maxVolumePercent = prefs.getInt(KEY_TRIG_VOL, 55).coerceIn(10, 85),
            mediaTarget = ExternalMediaTarget.entries.firstOrNull {
                it.name == prefs.getString(KEY_TRIG_MEDIA, ExternalMediaTarget.SYSTEM_MEDIA.name)
            } ?: ExternalMediaTarget.SYSTEM_MEDIA,
            focusMediaApp = prefs.getBoolean(KEY_TRIG_FOCUS_APP, false),
            cooldownTiming = FlexibleTimingSpec.deserialize(prefs.getString(KEY_TRIG_COOLDOWN_TIMING, null), cdSec),
            durationTiming = FlexibleTimingSpec.deserialize(
                prefs.getString(KEY_TRIG_DUR_TIMING, null),
                if (durMs <= 0) 0 else (durMs / 1_000).coerceAtLeast(1)
            )
        )
    }

    fun saveTrigger(config: AcousticTriggerConfig) {
        prefs.edit()
            .putFloat(KEY_TRIG_DBFS, config.thresholdDbfs.toFloat())
            .putInt(KEY_TRIG_BURSTS, config.safeBursts)
            .putInt(KEY_TRIG_COOLDOWN, config.cooldownSeconds.coerceIn(0, 3_600))
            .putString(KEY_TRIG_COOLDOWN_TIMING, config.cooldownTiming.serialize())
            .putBoolean(KEY_TRIG_NOTIFY, config.notifyOnTrigger)
            .putString(KEY_TRIG_MODE, config.responseMode.name)
            .putString(KEY_TRIG_WAVE, config.hfWaveform.name)
            .putInt(KEY_TRIG_HF_HZ, config.safeHighFreqHz)
            .putInt(KEY_TRIG_DUR_MS, config.safeDurationMs)
            .putString(KEY_TRIG_DUR_TIMING, config.durationTiming.serialize())
            .putInt(KEY_TRIG_VOL, config.maxVolumePercent.coerceIn(10, 85))
            .putString(KEY_TRIG_MEDIA, config.mediaTarget.name)
            .putBoolean(KEY_TRIG_FOCUS_APP, config.focusMediaApp)
            .apply()
    }

    fun resetTrigger(): AcousticTriggerConfig {
        saveTrigger(AcousticTriggerConfig.Defaults)
        return AcousticTriggerConfig.Defaults
    }

    companion object {
        private const val FILE = "sentinel_monitor_config"
        private const val KEY_AUTOSTART_V2_MIGRATED = "autostart_v2_migrated"
        private const val KEY_AUTO_START_SPECTRUM = "auto_start_spectrum_on_mic_grant"
        private const val KEY_BG_MONITOR = "bg_monitor_enabled"
        private const val KEY_SPECTRUM_JOURNAL_INTERVAL = "spectrum_journal_interval_sec"
        private const val KEY_SPECTRUM_JOURNAL_TIMING = "spectrum_journal_timing"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_CAMERA_ALERTS_NOTIFY = "camera_alerts_notify"
        private const val KEY_CELL_ALERTS_NOTIFY = "cell_alerts_notify"
        private const val KEY_ALERT_POPUP_MODE = "alert_popup_mode"
        private const val KEY_AIRPLANE_SHORTCUT = "alert_airplane_shortcut"
        private const val KEY_MUSIC_SHORTCUT = "alert_music_shortcut"
        private const val KEY_ONLINE_TILES = "online_map_tiles_enabled"
        private const val KEY_STARTUP_PROMPT = "startup_perm_prompt"
        private const val KEY_STARTUP_DELAY = "startup_perm_delay_sec"
        private const val KEY_STARTUP_DELAY_TIMING = "startup_perm_delay_timing"
        private const val KEY_STARTUP_REMEMBER = "startup_perm_remember"
        private const val KEY_US_ENABLED = "us_trigger_enabled"
        private const val KEY_US_NOTIFY = "us_trigger_notify"
        private const val KEY_US_COOLDOWN = "us_trigger_cooldown"
        private const val KEY_US_COOLDOWN_TIMING = "us_trigger_cooldown_timing"
        private const val KEY_US_MIN_FRAMES = "us_trigger_min_frames"
        private const val KEY_US_MIN_SNR_DB = "us_trigger_min_snr_db"
        private const val KEY_US_MIN_PEAK_DBFS = "us_trigger_min_peak_dbfs"
        private const val KEY_US_IGNORE_PSU_HUM = "us_trigger_ignore_psu_hum"
        private const val KEY_PEAK_ENABLED = "peak_trigger_enabled"
        private const val KEY_PEAK_NOTIFY = "peak_trigger_notify"
        private const val KEY_PEAK_DBFS = "peak_trigger_dbfs"
        private const val KEY_PEAK_COOLDOWN = "peak_trigger_cooldown"
        private const val KEY_PEAK_COOLDOWN_TIMING = "peak_trigger_cooldown_timing"
        private const val KEY_MONITOR_BARK = "monitor_bark_trigger"
        private const val KEY_SELF_FILTER_ENABLED = "self_audio_filter_enabled"
        private const val KEY_SELF_FILTER_NOTIF = "self_audio_filter_notif"
        private const val KEY_SELF_FILTER_CALLS = "self_audio_filter_calls"
        private const val KEY_SELF_FILTER_MEDIA = "self_audio_filter_media"
        private const val KEY_SELF_FILTER_OWN = "self_audio_filter_own"
        private const val KEY_SELF_FILTER_GRACE_MS = "self_audio_filter_grace_ms"
        private const val KEY_MIC_CAPTURE_SOURCE = "mic_capture_source"
        private const val KEY_TRIG_DBFS = "trig_dbfs"
        private const val KEY_TRIG_BURSTS = "trig_bursts"
        private const val KEY_TRIG_COOLDOWN = "trig_cooldown_sec"
        private const val KEY_TRIG_COOLDOWN_TIMING = "trig_cooldown_timing"
        private const val KEY_TRIG_NOTIFY = "trig_notify"
        private const val KEY_TRIG_MODE = "trig_mode"
        private const val KEY_TRIG_WAVE = "trig_wave"
        private const val KEY_TRIG_HF_HZ = "trig_hf_hz"
        private const val KEY_TRIG_DUR_MS = "trig_dur_ms"
        private const val KEY_TRIG_DUR_TIMING = "trig_dur_timing"
        private const val KEY_TRIG_VOL = "trig_vol_pct"
        private const val KEY_TRIG_MEDIA = "trig_media"
        private const val KEY_TRIG_FOCUS_APP = "trig_focus_app"
    }
}
