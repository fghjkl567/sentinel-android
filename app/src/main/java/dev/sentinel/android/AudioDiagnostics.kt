package dev.sentinel.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
        val spectrumDbfs: List<Double>
    )

    @SuppressLint("MissingPermission")
    suspend fun capture(context: Context, onSample: (Sample) -> Unit) = withContext(Dispatchers.IO) {
        check(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        ) { "Microphone permission is not granted" }

        val (recorder, sampleRate) = createStartedRecorder()
        val frameSize = if (sampleRate >= 44_100) 4_096 else 2_048
        val buffer = ShortArray(frameSize)
        var filled = 0
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(buffer, filled, buffer.size - filled, AudioRecord.READ_NON_BLOCKING)
                if (read > 0) {
                    // Non-blocking reads may return even a single sample. Analyze complete frames only.
                    filled += read
                    if (filled < buffer.size) continue
                    val count = filled
                    filled = 0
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
                    val sample = Sample(
                        rms = rms,
                        peak = peak,
                        dbfs = dbfs,
                        sampleRate = sampleRate,
                        spectrumDbfs = SpectrumAnalyzer.analyze(buffer, count, sampleRate)
                    )
                    // Dispatch to the UI only while the capture job still owns the recorder.
                    withContext(Dispatchers.Main.immediate) { onSample(sample) }
                } else if (read == 0) {
                    delay(20)
                } else {
                    error("AudioRecord read failed: $read")
                }
            }
        } finally {
            buffer.fill(0)
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createStartedRecorder(): Pair<AudioRecord, Int> {
        for (sampleRate in listOf(48_000, 44_100, 32_000, 16_000)) {
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) continue
            val frameSize = if (sampleRate >= 44_100) 4_096 else 2_048
            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuffer, frameSize * 2)
                )
            }.getOrNull() ?: continue
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                continue
            }
            val started = runCatching {
                recorder.startRecording()
                recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
            }.getOrDefault(false)
            if (started) return recorder to sampleRate
            runCatching { recorder.stop() }
            recorder.release()
        }
        error("No supported microphone sample rate could be started")
    }
}
