package dev.sentinel.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.sqrt

object AudioDiagnostics {
    data class Sample(
        val rms: Double,
        val peak: Int,
        val dbfs: Double,
        val sampleRate: Int,
        val spectrumDbfs: List<Double>,
        val selectedSource: DiagnosticAudioSource,
        val normalized: NormalizedSpectrum? = null,
        val isSilencedByOs: Boolean = false
    )

    @SuppressLint("MissingPermission")
    suspend fun capture(
        context: Context,
        windowProvider: () -> FftWindowFunction = { FftWindowFunction.HANN },
        sourcePreferenceProvider: () -> AudioCaptureSourcePreference = { AudioCaptureSourcePreference.AUTO_UNPROCESSED },
        onSample: (Sample) -> Unit
    ) = withContext(Dispatchers.IO) {
        check(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        ) { "Microphone permission is not granted" }

        val captureContext = currentCoroutineContext()
        val started = createStartedRecorder(context, sourcePreferenceProvider()) {
            captureContext.ensureActive()
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("Microphone permission is not granted")
            }
        }
        val recorder = started.resource
        val sessionId = runCatching { recorder.audioSessionId }.getOrDefault(-1)
        val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val silencedByOs = java.util.concurrent.atomic.AtomicBoolean(false)
        val recordingCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && audioManager != null && sessionId > 0) {
            fun evaluateConfigs(configs: List<AudioRecordingConfiguration>?) {
                val mine = configs?.firstOrNull { it.clientAudioSessionId == sessionId }
                if (mine != null) {
                    silencedByOs.set(mine.isClientSilenced)
                }
            }
            runCatching { evaluateConfigs(audioManager.activeRecordingConfigurations) }
            object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    evaluateConfigs(configs)
                }
            }.also { cb ->
                runCatching { audioManager.registerAudioRecordingCallback(cb, Handler(Looper.getMainLooper())) }
            }
        } else null
        var cleanupFrame: PcmFrameBuffer? = null
        try {
            captureContext.ensureActive()
            val sampleRate = recorder.sampleRate
            check(sampleRate > 0) { "Invalid microphone sample rate" }
            val frameSize = if (sampleRate >= 44_100) 4_096 else 2_048
            val frame = PcmFrameBuffer(frameSize)
            cleanupFrame = frame
            val buffer = frame.samples
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(buffer, frame.filled, frame.remaining, AudioRecord.READ_NON_BLOCKING)
                if (read > 0) {
                    if (!frame.advance(read)) continue
                    val count = buffer.size
                    currentCoroutineContext().ensureActive()
                    var sumSquares = 0.0
                    var peak = 0
                    for (i in 0 until count) {
                        val value = buffer[i].toInt()
                        val magnitude = kotlin.math.abs(value)
                        if (magnitude > peak) peak = magnitude
                        sumSquares += value.toDouble() * value.toDouble()
                    }
                    val rms = sqrt(sumSquares / count)
                    val dbfs = if (rms <= 0.0) -120.0
                    else (20.0 * log10(rms / 32768.0)).coerceAtLeast(-120.0)
                    val analyzed = SpectrumAnalyzer.analyzeFrame(buffer, sampleRate, windowProvider())
                    val sample = Sample(
                        rms = rms,
                        peak = peak,
                        dbfs = dbfs,
                        sampleRate = sampleRate,
                        spectrumDbfs = analyzed.legacyBandsDbfs,
                        selectedSource = started.candidate.source,
                        normalized = analyzed.normalized,
                        isSilencedByOs = silencedByOs.get()
                    )
                    frame.reset()
                    withContext(Dispatchers.Main.immediate) { onSample(sample) }
                } else if (read == 0) {
                    delay(20)
                } else {
                    error("AudioRecord read failed: $read")
                }
            }
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && recordingCallback != null) {
                runCatching { audioManager?.unregisterAudioRecordingCallback(recordingCallback) }
            }
            cleanupFrame?.clear()
            releaseRecorder(recorder)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun holdMicrophone(context: Context) = withContext(Dispatchers.IO) {
        check(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        ) { "Microphone permission is not granted" }

        val holdContext = currentCoroutineContext()
        val started = createStartedRecorder(context) {
            holdContext.ensureActive()
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("Microphone permission is not granted")
            }
        }
        val recorder = started.resource
        val discardBuffer = ShortArray(1_024)
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(discardBuffer, 0, discardBuffer.size, AudioRecord.READ_NON_BLOCKING)
                if (read < 0) {
                    error("AudioRecord hold read failed: $read")
                }
                discardBuffer.fill(0)
                delay(40)
            }
        } finally {
            discardBuffer.fill(0)
            releaseRecorder(recorder)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createStartedRecorder(
        context: Context,
        sourcePreference: AudioCaptureSourcePreference = AudioCaptureSourcePreference.AUTO_UNPROCESSED,
        ensureCanAttempt: () -> Unit
    ): StartedCapture<AudioRecord> {
        val hardware = AudioHardwareCapabilities.inspect(context)
        val candidates = AudioSourcePolicy.candidates(Build.VERSION.SDK_INT, hardware.unprocessedCapture, sourcePreference)
        return selectStartedCapture(
            candidates = candidates,
            ensureCanAttempt = ensureCanAttempt,
            create = create@{ candidate ->
                val minBuffer = AudioRecord.getMinBufferSize(
                    candidate.sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuffer <= 0) {
                    null
                } else {
                    val frameSize = if (candidate.sampleRate >= 44_100) 4_096 else 2_048
                    val source = when (candidate.source) {
                        DiagnosticAudioSource.UNPROCESSED -> {
                            if (Build.VERSION.SDK_INT < 24) return@create null
                            MediaRecorder.AudioSource.UNPROCESSED
                        }
                        DiagnosticAudioSource.VOICE_RECOGNITION -> MediaRecorder.AudioSource.VOICE_RECOGNITION
                        DiagnosticAudioSource.MIC -> MediaRecorder.AudioSource.MIC
                    }
                    try {
                        AudioRecord(
                            source,
                            candidate.sampleRate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            maxOf(minBuffer, frameSize * 2)
                        )
                    } catch (_: IllegalArgumentException) {
                        null
                    } catch (_: UnsupportedOperationException) {
                        null
                    }
                }
            },
            startAndValidate = { recorder ->
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    false
                } else {
                    try {
                        recorder.startRecording()
                        recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING &&
                            recorder.sampleRate > 0
                    } catch (_: IllegalStateException) {
                        false
                    }
                }
            },
            release = ::releaseRecorder
        ) ?: error("No supported microphone configuration could be started")
    }

    private fun releaseRecorder(recorder: AudioRecord) {
        try {
            if (recorder.state == AudioRecord.STATE_INITIALIZED) recorder.stop()
        } catch (_: IllegalStateException) {
            // An unstarted or already stopped recorder must still be released.
        } finally {
            recorder.release()
        }
    }
}
