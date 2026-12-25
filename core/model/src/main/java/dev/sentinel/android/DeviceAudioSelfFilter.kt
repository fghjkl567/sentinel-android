package dev.sentinel.android

/**
 * Zero-allocation pure-Kotlin filter that excludes the phone's own system/app notifications,
 * ringtones, alarms, voice calls, media playback, and Sentinel's own audio from acoustic
 * checks (spectrum peak, HF/ultrasonic beacon, dog-bark bursts, and room noise calibration).
 */
enum class DevicePlaybackCategory(val mask: Int) {
    NOTIFICATION(1 shl 0),
    SYSTEM_UI_SOUND(1 shl 1),
    RINGTONE_ALARM(1 shl 2),
    CALL_VOICE(1 shl 3),
    MEDIA_PLAYBACK(1 shl 4),
    SENTINEL_OWN_AUDIO(1 shl 5);

    fun label(isRussian: Boolean): String = when (this) {
        NOTIFICATION -> if (isRussian) "Уведомление телефона / приложения" else "Phone / app notification"
        SYSTEM_UI_SOUND -> if (isRussian) "Системный звук ОС" else "System UI sound"
        RINGTONE_ALARM -> if (isRussian) "Звонок / будильник" else "Ringtone / alarm"
        CALL_VOICE -> if (isRussian) "Голосовой вызов" else "Voice call"
        MEDIA_PLAYBACK -> if (isRussian) "Медиа / музыка на телефоне" else "Device media playback"
        SENTINEL_OWN_AUDIO -> if (isRussian) "Собственный звук Sentinel" else "Sentinel own audio"
    }

    companion object {
        fun firstFromMask(mask: Int): DevicePlaybackCategory? = when {
            (mask and SENTINEL_OWN_AUDIO.mask) != 0 -> SENTINEL_OWN_AUDIO
            (mask and NOTIFICATION.mask) != 0 -> NOTIFICATION
            (mask and SYSTEM_UI_SOUND.mask) != 0 -> SYSTEM_UI_SOUND
            (mask and RINGTONE_ALARM.mask) != 0 -> RINGTONE_ALARM
            (mask and CALL_VOICE.mask) != 0 -> CALL_VOICE
            (mask and MEDIA_PLAYBACK.mask) != 0 -> MEDIA_PLAYBACK
            else -> null
        }
    }
}

data class SelfAudioFilterConfig(
    val enabled: Boolean = true,
    val ignoreSystemAndAppNotifications: Boolean = true,
    val ignoreRingtonesAlarmsAndCalls: Boolean = true,
    val ignoreMediaPlayback: Boolean = true,
    val ignoreSentinelOwnAudio: Boolean = true,
    val postSoundGraceMs: Int = DEFAULT_GRACE_MS
) {
    val safeGraceMs: Long get() = postSoundGraceMs.coerceIn(MIN_GRACE_MS, MAX_GRACE_MS).toLong()

    fun enabledMask(): Int {
        if (!enabled) return 0
        var m = 0
        if (ignoreSystemAndAppNotifications) {
            m = m or DevicePlaybackCategory.NOTIFICATION.mask or DevicePlaybackCategory.SYSTEM_UI_SOUND.mask
        }
        if (ignoreRingtonesAlarmsAndCalls) {
            m = m or DevicePlaybackCategory.RINGTONE_ALARM.mask or DevicePlaybackCategory.CALL_VOICE.mask
        }
        if (ignoreMediaPlayback) {
            m = m or DevicePlaybackCategory.MEDIA_PLAYBACK.mask
        }
        if (ignoreSentinelOwnAudio) {
            m = m or DevicePlaybackCategory.SENTINEL_OWN_AUDIO.mask
        }
        return m
    }

    companion object {
        const val MIN_GRACE_MS = 500
        const val MAX_GRACE_MS = 10_000
        const val DEFAULT_GRACE_MS = 2_500
        val Defaults = SelfAudioFilterConfig()
    }
}

data class SelfAudioSuppressionResult(
    val suppress: Boolean,
    val activeNow: Boolean,
    val enteredSuppression: Boolean,
    val reason: DevicePlaybackCategory?,
    val remainingGraceMs: Long,
    val suppressedEpisodes: Int
)

/**
 * Stateful, thread-safe suppression gate with post-sound acoustic reverberation tail.
 * Captures both continuous playback (bitmask) and brief transient notification chimes
 * reported via [markEvent] so short 150ms pings are never missed between FFT frames.
 */
class DeviceSelfAudioSuppressionGate {
    @Volatile
    private var lastMatchedAtMs: Long = Long.MIN_VALUE

    @Volatile
    private var lastMatchedMask: Int = 0

    @Volatile
    private var wasSuppressed: Boolean = false

    @Volatile
    private var episodeCount: Int = 0

    @Synchronized
    fun markEvent(nowMs: Long, categoryMask: Int) {
        if (categoryMask == 0) return
        lastMatchedAtMs = nowMs
        lastMatchedMask = lastMatchedMask or categoryMask
    }

    @Synchronized
    fun evaluate(
        nowMs: Long,
        activeMask: Int,
        config: SelfAudioFilterConfig
    ): SelfAudioSuppressionResult {
        val allowed = config.enabledMask()
        if (allowed == 0) {
            wasSuppressed = false
            return SelfAudioSuppressionResult(
                suppress = false,
                activeNow = false,
                enteredSuppression = false,
                reason = null,
                remainingGraceMs = 0L,
                suppressedEpisodes = episodeCount
            )
        }

        val liveMatch = activeMask and allowed
        if (liveMatch != 0) {
            lastMatchedAtMs = nowMs
            lastMatchedMask = liveMatch
            val entered = !wasSuppressed
            if (entered) episodeCount += 1
            wasSuppressed = true
            return SelfAudioSuppressionResult(
                suppress = true,
                activeNow = true,
                enteredSuppression = entered,
                reason = DevicePlaybackCategory.firstFromMask(liveMatch),
                remainingGraceMs = config.safeGraceMs,
                suppressedEpisodes = episodeCount
            )
        }

        val pendingEventMatch = lastMatchedMask and allowed
        if (pendingEventMatch != 0 && lastMatchedAtMs != Long.MIN_VALUE) {
            val elapsed = nowMs - lastMatchedAtMs
            val grace = config.safeGraceMs
            if (elapsed in 0L until grace) {
                val entered = !wasSuppressed
                if (entered) episodeCount += 1
                wasSuppressed = true
                return SelfAudioSuppressionResult(
                    suppress = true,
                    activeNow = false,
                    enteredSuppression = entered,
                    reason = DevicePlaybackCategory.firstFromMask(pendingEventMatch),
                    remainingGraceMs = grace - elapsed,
                    suppressedEpisodes = episodeCount
                )
            }
            // Grace window expired -> clear stale event mask
            lastMatchedMask = 0
        }

        wasSuppressed = false
        return SelfAudioSuppressionResult(
            suppress = false,
            activeNow = false,
            enteredSuppression = false,
            reason = null,
            remainingGraceMs = 0L,
            suppressedEpisodes = episodeCount
        )
    }

    @Synchronized
    fun reset() {
        lastMatchedAtMs = Long.MIN_VALUE
        lastMatchedMask = 0
        wasSuppressed = false
        episodeCount = 0
    }
}
