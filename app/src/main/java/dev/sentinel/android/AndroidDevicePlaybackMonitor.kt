package dev.sentinel.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi

/**
 * Zero-permission abstraction over Android [AudioManager] playback state.
 * Keeps Android SDK calls isolated behind an interface and uses bitmasks to avoid
 * heap allocations inside real-time audio capture loops.
 */
internal interface DevicePlaybackObserver {
    fun start()
    fun stop()
    fun currentActiveMask(): Int
}

internal class AndroidDevicePlaybackMonitor(
    context: Context,
    private val onPlaybackEvent: (nowElapsedMs: Long, categoryMask: Int) -> Unit
) : DevicePlaybackObserver {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var callbackActiveMask: Int = 0

    private var playbackCallback: Any? = null

    override fun start() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            registerApi26(am)
        }
    }

    override fun stop() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            unregisterApi26(am)
        }
        callbackActiveMask = 0
    }

    override fun currentActiveMask(): Int {
        var mask = callbackActiveMask
        if (TriggerActionExecutor.playbackState.value.isPlaying) {
            mask = mask or DevicePlaybackCategory.SENTINEL_OWN_AUDIO.mask
        }
        val am = audioManager ?: return mask
        val mode = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        when (mode) {
            AudioManager.MODE_RINGTONE -> mask = mask or DevicePlaybackCategory.RINGTONE_ALARM.mask
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION -> mask = mask or DevicePlaybackCategory.CALL_VOICE.mask
        }
        if (runCatching { am.isMusicActive }.getOrDefault(false)) {
            mask = mask or DevicePlaybackCategory.MEDIA_PLAYBACK.mask
        }
        return mask
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun registerApi26(am: AudioManager) {
        unregisterApi26(am)
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                val nextMask = configsToMask(configs)
                callbackActiveMask = nextMask
                if (nextMask != 0) {
                    onPlaybackEvent(SystemClock.elapsedRealtime(), nextMask)
                }
            }
        }
        playbackCallback = cb
        runCatching {
            am.registerAudioPlaybackCallback(cb, Handler(Looper.getMainLooper()))
            val initialMask = configsToMask(am.activePlaybackConfigurations)
            callbackActiveMask = initialMask
            if (initialMask != 0) {
                onPlaybackEvent(SystemClock.elapsedRealtime(), initialMask)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun unregisterApi26(am: AudioManager) {
        val cb = playbackCallback as? AudioManager.AudioPlaybackCallback ?: return
        runCatching { am.unregisterAudioPlaybackCallback(cb) }
        playbackCallback = null
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun configsToMask(configs: List<AudioPlaybackConfiguration>?): Int {
        if (configs.isNullOrEmpty()) return 0
        var mask = 0
        for (i in configs.indices) {
            val usage = runCatching { configs[i].audioAttributes.usage }.getOrDefault(AudioAttributes.USAGE_UNKNOWN)
            mask = mask or usageToCategoryMask(usage)
        }
        return mask
    }

    companion object {
        @Suppress("DEPRECATION")
        internal fun usageToCategoryMask(usage: Int): Int = when (usage) {
            AudioAttributes.USAGE_NOTIFICATION,
            AudioAttributes.USAGE_NOTIFICATION_EVENT,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST -> DevicePlaybackCategory.NOTIFICATION.mask

            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
            AudioAttributes.USAGE_ASSISTANT,
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY -> DevicePlaybackCategory.SYSTEM_UI_SOUND.mask

            AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
            AudioAttributes.USAGE_ALARM -> DevicePlaybackCategory.RINGTONE_ALARM.mask

            AudioAttributes.USAGE_VOICE_COMMUNICATION,
            AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING -> DevicePlaybackCategory.CALL_VOICE.mask

            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME -> DevicePlaybackCategory.MEDIA_PLAYBACK.mask

            else -> 0
        }
    }
}
