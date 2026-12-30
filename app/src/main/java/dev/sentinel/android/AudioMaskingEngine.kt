package dev.sentinel.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal interface MaskingAudioSink {
    fun write(buffer: ShortArray, count: Int): Int
    fun stop()
    fun release()
}

internal class AndroidAudioTrackSink(
    sampleRateHz: Int = SAMPLE_RATE_HZ
) : MaskingAudioSink {
    private val minBuf = AudioTrack.getMinBufferSize(
        sampleRateHz,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(FRAME_SAMPLES * 2)

    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRateHz)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setBufferSizeInBytes(minBuf)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    init {
        track.play()
    }

    override fun write(buffer: ShortArray, count: Int): Int =
        track.write(buffer, 0, count)

    override fun stop() {
        runCatching { track.stop() }
    }

    override fun release() {
        runCatching { track.release() }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 44_100
        const val FRAME_SAMPLES = 2048
    }
}

internal object AudioMaskingEngine {
    suspend fun play(
        context: Context,
        stateProvider: () -> AudioMaskingUiState,
        onTrackChanged: (String?) -> Unit,
        onInterrupted: () -> Unit,
        sinkFactory: (Int) -> MaskingAudioSink = { AndroidAudioTrackSink(it) }
    ) = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var interrupted = false
        val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                interrupted = true
                onInterrupted()
            }
        }
        val focusRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioManager != null) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { runCatching { audioManager.requestAudioFocus(it) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager?.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
            null
        }
        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    interrupted = true
                    onInterrupted()
                }
            }
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(
                app,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)
        val initialCfg = stateProvider()
        AudioMaskingService.start(
            context = app,
            label = UiText.get(
                app,
                "Профиль: ${initialCfg.profile.name} · нажмите «Стоп» для выключения",
                "Profile: ${initialCfg.profile.name} · tap Stop to end playback"
            ),
            onStopRequested = {
                interrupted = true
                onInterrupted()
            }
        )

        val sampleRate = AndroidAudioTrackSink.SAMPLE_RATE_HZ
        val generator = NoiseGenerator(sampleRateHz = sampleRate)
        val buffer = ShortArray(AndroidAudioTrackSink.FRAME_SAMPLES)
        var sink: MaskingAudioSink? = null
        var mediaPlayer: MediaPlayer? = null
        var currentTrackIndex = -1
        var trackCompleted = false

        fun releasePlayer() {
            val mp = mediaPlayer ?: return
            mediaPlayer = null
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }

        suspend fun startTrack(track: MaskingTrackRef, gain: Float) {
            releasePlayer()
            val mp = runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(app, Uri.parse(track.uri))
                    setOnCompletionListener { trackCompleted = true }
                    setOnErrorListener { _, _, _ ->
                        trackCompleted = true
                        true
                    }
                    prepare()
                    setVolume(gain, gain)
                    start()
                }
            }.getOrNull()
            mediaPlayer = mp
            withContextOrPost(onTrackChanged, if (mp != null) track.displayName else null)
        }

        try {
            sink = sinkFactory(sampleRate)
            var adaptiveGain = stateProvider().levelFraction
            while (currentCoroutineContext().isActive && !interrupted) {
                val cfg = stateProvider()
                val effectiveLevel = if (cfg.adaptiveVolumeEnabled) {
                    val ambientDbfs = SentinelMonitorService.state.value.lastDbfs
                    adaptiveGain = AdaptiveMaskingController.nextGain(
                        currentGain = adaptiveGain,
                        ambientDbfs = ambientDbfs,
                        config = AdaptiveMaskingConfig(
                            enabled = true,
                            minGain = cfg.adaptiveMinGain,
                            maxGain = cfg.adaptiveMaxGain
                        )
                    )
                    adaptiveGain
                } else {
                    adaptiveGain = cfg.levelFraction
                    cfg.levelFraction
                }
                val tracks = cfg.tracks
                val hasTracks = tracks.isNotEmpty()
                val noiseGain = MaskingMixMath.effectiveNoiseGain(effectiveLevel, cfg.noiseMixRatio, hasTracks)
                val trackGain = MaskingMixMath.effectiveTrackGain(effectiveLevel, cfg.noiseMixRatio, hasTracks)

                if (hasTracks && trackGain > 0.01f) {
                    if (mediaPlayer == null || trackCompleted || currentTrackIndex !in tracks.indices) {
                        trackCompleted = false
                        currentTrackIndex = if (currentTrackIndex !in tracks.indices) {
                            0
                        } else {
                            cfg.playbackOrder.nextIndex(currentTrackIndex, tracks.size) { Random.nextInt(it) }
                        }
                        if (currentTrackIndex in tracks.indices) {
                            startTrack(tracks[currentTrackIndex], trackGain)
                        }
                    } else {
                        runCatching { mediaPlayer?.setVolume(trackGain, trackGain) }
                    }
                } else if (mediaPlayer != null) {
                    releasePlayer()
                    currentTrackIndex = -1
                    withContextOrPost(onTrackChanged, null)
                }

                if (noiseGain > 0.005f) {
                    generator.fillPcm16(buffer, buffer.size, cfg.profile, noiseGain)
                    val written = sink.write(buffer, buffer.size)
                    if (written < 0) break
                } else {
                    delay(40)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            AudioMaskingService.stop(app)
            releasePlayer()
            sink?.stop()
            sink?.release()
            if (registered) runCatching { app.unregisterReceiver(noisyReceiver) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) {
                runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
            } else {
                @Suppress("DEPRECATION")
                runCatching { audioManager?.abandonAudioFocus(focusListener) }
            }
        }
    }

    private suspend fun withContextOrPost(callback: (String?) -> Unit, value: String?) {
        withContext(Dispatchers.Main.immediate) { callback(value) }
    }
}
