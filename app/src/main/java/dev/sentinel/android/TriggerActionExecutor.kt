package dev.sentinel.android

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class ContinuousPlaybackState(
    val isPlaying: Boolean = false,
    val isInfinite: Boolean = false,
    val label: String? = null,
    val token: Long = 0L
)

internal object TriggerActionExecutor {
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stopRequested = AtomicBoolean(false)
    private val tokenGenerator = AtomicLong(0L)
    @Volatile
    private var playbackJob: Job? = null

    private val _playbackState = MutableStateFlow(ContinuousPlaybackState())
    val playbackState: StateFlow<ContinuousPlaybackState> = _playbackState.asStateFlow()

    fun stopActivePlayback() {
        stopRequested.set(true)
        tokenGenerator.incrementAndGet()
        playbackJob?.cancel()
        playbackJob = null
        _playbackState.value = ContinuousPlaybackState()
    }

    fun startOrToggleContinuousNoise(
        profile: MaskingNoiseProfile,
        volumeFraction: Float,
        label: String
    ) {
        if (_playbackState.value.isPlaying) {
            stopActivePlayback()
            return
        }
        launchManagedPlayback(isInfinite = true, label = label) {
            playMaskingBurstBlocking(profile, durationMs = 0, volumeFraction = volumeFraction, label = label)
        }
    }

    fun startOrToggleContinuousTone(
        mode: TriggerResponseMode,
        highFreqHz: Int,
        waveform: HfWaveformMode,
        volumeFraction: Float,
        label: String
    ) {
        if (_playbackState.value.isPlaying) {
            stopActivePlayback()
            return
        }
        launchManagedPlayback(isInfinite = true, label = label) {
            playToneBlocking(mode, highFreqHz, waveform, durationMs = 0, volumeFraction = volumeFraction, label = label)
        }
    }

    fun launchManagedPlayback(
        isInfinite: Boolean,
        label: String,
        block: () -> Unit
    ) {
        stopRequested.set(true)
        playbackJob?.cancel()
        val myToken = tokenGenerator.incrementAndGet()
        stopRequested.set(false)
        _playbackState.value = ContinuousPlaybackState(isPlaying = true, isInfinite = isInfinite, label = label, token = myToken)
        playbackJob = playbackScope.launch {
            try {
                block()
            } finally {
                if (_playbackState.value.token == myToken) {
                    _playbackState.value = ContinuousPlaybackState()
                }
            }
        }
    }

    fun resolveInstalledPackage(context: Context, target: ExternalMediaTarget): String? {
        if (target.packageCandidates.isEmpty()) return null
        val pm = context.packageManager
        for (pkg in target.packageCandidates) {
            val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) return pkg
        }
        return null
    }

    fun isTargetAvailable(context: Context, target: ExternalMediaTarget): Boolean {
        if (target == ExternalMediaTarget.SYSTEM_MEDIA) return true
        return resolveInstalledPackage(context, target) != null
    }

    fun isMusicPlaying(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { am.isMusicActive }.getOrDefault(false)
    }

    fun launchMediaTarget(
        context: Context,
        target: ExternalMediaTarget,
        focusApp: Boolean = false
    ): Boolean {
        val alreadyPlaying = isMusicPlaying(context)
        val pkg = resolveInstalledPackage(context, target)

        if (alreadyPlaying) {
            if (!focusApp) return true
            if (pkg != null) {
                val launch = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    return runCatching { context.startActivity(launch) }.isSuccess
                }
            }
            return true
        }

        if (!focusApp) {
            if (pkg != null) {
                dispatchTargetedMediaPlay(context, pkg)
                runCatching { Thread.sleep(250) }
                if (isMusicPlaying(context)) return true
            }
            return dispatchMediaPlayKey(context, onlyIfNotPlaying = true)
        }

        if (pkg != null) {
            val launch = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val started = runCatching { context.startActivity(launch) }.isSuccess
                runCatching { Thread.sleep(450) }
                if (!isMusicPlaying(context)) {
                    dispatchMediaPlayKey(context, onlyIfNotPlaying = true)
                }
                return started
            }
        }
        return dispatchMediaPlayKey(context, onlyIfNotPlaying = true)
    }

    private fun dispatchTargetedMediaPlay(context: Context, packageName: String) {
        val now = SystemClock.uptimeMillis()
        runCatching {
            val down = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage(packageName)
                putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            }
            val up = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                setPackage(packageName)
                putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(now, now + 20, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            }
            context.sendBroadcast(down)
            context.sendBroadcast(up)
        }
    }

    fun dispatchMediaPlayKey(context: Context, onlyIfNotPlaying: Boolean = true): Boolean {
        if (onlyIfNotPlaying && isMusicPlaying(context)) return true
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val now = SystemClock.uptimeMillis()
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            true
        }.getOrDefault(false)
    }

    fun openAirplaneModeSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * Streaming noise playback using a single reusable ShortArray chunk.
     * Passing durationMs <= 0 plays continuously (∞) until stopActivePlayback() or thread interruption.
     */
    fun playMaskingBurstBlocking(
        profile: MaskingNoiseProfile,
        durationMs: Int,
        volumeFraction: Float,
        label: String = profile.name
    ) {
        val ownToken = if (_playbackState.value.isPlaying) {
            _playbackState.value.token
        } else {
            val t = tokenGenerator.incrementAndGet()
            stopRequested.set(false)
            _playbackState.value = ContinuousPlaybackState(
                isPlaying = true,
                isInfinite = durationMs <= 0,
                label = label,
                token = t
            )
            t
        }
        val infinite = durationMs <= 0
        val sr = AndroidAudioTrackSink.SAMPLE_RATE_HZ
        val totalSamples: Long = if (infinite) Long.MAX_VALUE else (sr.toLong() * durationMs.coerceIn(500, 3_600_000) / 1_000L)
        val chunk = ShortArray(sr / 4) // 250ms reusable buffer (zero allocations in loop)
        val gen = NoiseGenerator(sr)
        val gain = volumeFraction.coerceIn(0.10f, NoiseGenerator.MAX_SAFE_GAIN)
        try {
            runCatching {
                val sink = AndroidAudioTrackSink(sr)
                try {
                    var written = 0L
                    while ((infinite || written < totalSamples) &&
                        !stopRequested.get() &&
                        _playbackState.value.token == ownToken &&
                        !Thread.currentThread().isInterrupted
                    ) {
                        val count = if (infinite) chunk.size else minOf(chunk.size.toLong(), totalSamples - written).toInt()
                        gen.fillPcm16(chunk, count, profile, gain)
                        sink.write(chunk, count)
                        written += count
                    }
                } finally {
                    sink.stop()
                    sink.release()
                }
            }
        } finally {
            if (_playbackState.value.token == ownToken) {
                _playbackState.value = ContinuousPlaybackState()
            }
        }
    }

    /**
     * Streaming tone/HF playback using a single reusable ShortArray chunk with continuous phase.
     * Passing durationMs <= 0 plays continuously (∞) until stopActivePlayback() or thread interruption.
     */
    fun playToneBlocking(
        mode: TriggerResponseMode,
        highFreqHz: Int,
        waveform: HfWaveformMode,
        durationMs: Int,
        volumeFraction: Float,
        label: String = mode.name
    ) {
        val ownToken = if (_playbackState.value.isPlaying) {
            _playbackState.value.token
        } else {
            val t = tokenGenerator.incrementAndGet()
            stopRequested.set(false)
            _playbackState.value = ContinuousPlaybackState(
                isPlaying = true,
                isInfinite = durationMs <= 0,
                label = label,
                token = t
            )
            t
        }
        val infinite = durationMs <= 0
        val sr = AndroidAudioTrackSink.SAMPLE_RATE_HZ
        val totalSamples: Long = if (infinite) Long.MAX_VALUE else (sr.toLong() * durationMs.coerceIn(500, 3_600_000) / 1_000L)
        val chunk = ShortArray(sr / 4) // 250ms reusable buffer (~24 KB even for 1h / ∞ playback!)
        try {
            runCatching {
                val sink = AndroidAudioTrackSink(sr)
                try {
                    var written = 0L
                    var phase = 0.0
                    while ((infinite || written < totalSamples) &&
                        !stopRequested.get() &&
                        _playbackState.value.token == ownToken &&
                        !Thread.currentThread().isInterrupted
                    ) {
                        val count = if (infinite) chunk.size else minOf(chunk.size.toLong(), totalSamples - written).toInt()
                        phase = TriggerToneSynthesizer.fillChunkPcm16(
                            out = chunk,
                            count = count,
                            sampleRateHz = sr,
                            mode = mode,
                            highFreqHz = highFreqHz,
                            volumeFraction = volumeFraction,
                            waveform = waveform,
                            startPhase = phase,
                            startSampleIndex = written
                        )
                        sink.write(chunk, count)
                        written += count
                    }
                } finally {
                    sink.stop()
                    sink.release()
                }
            }
        } finally {
            if (_playbackState.value.token == ownToken) {
                _playbackState.value = ContinuousPlaybackState()
            }
        }
    }
}
