package dev.sentinel.android

import android.Manifest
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

/**
 * Explicit, foreground-only microphone measurement.
 * Samples are analysed in memory and discarded; no audio is written to disk.
 */
object AudioDiagnostics {
    data class Sample(
        val rms: Double,
        val peak: Int,
        val dbfs: Double,
        val spectrumDbfs: List<Double>
    )

    suspend fun capture(context: Context, onSample: (Sample) -> Unit) = withContext(Dispatchers.IO) {
        check(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        ) { "Microphone permission is not granted" }

        val sampleRate = 16_000
        val frameSize = 2_048
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "AudioRecord is unavailable on this device" }

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, frameSize * 2)
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "Microphone could not be initialised"
        }

        val buffer = ShortArray(frameSize)
        try {
            recorder.startRecording()
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                if (count > 0) {
                    var sumSquares = 0.0
                    var peak = 0
                    for (i in 0 until count) {
                        val value = buffer[i].toInt()
                        val magnitude = kotlin.math.abs(value)
                        if (magnitude > peak) peak = magnitude
                        sumSquares += value.toDouble() * value.toDouble()
                    }
                    val rms = sqrt(sumSquares / count)
                    val dbfs = if (rms <= 0.0) {
                        -120.0
                    } else {
                        (20.0 * log10(rms / 32768.0)).coerceAtLeast(-120.0)
                    }
                    onSample(Sample(rms, peak, dbfs, SpectrumAnalyzer.analyze(buffer, count, sampleRate)))
                } else if (count == 0) {
                    delay(20)
                } else {
                    error("AudioRecord read failed: $count")
                }
            }
        } finally {
            buffer.fill(0)
            runCatching { recorder.stop() }
            recorder.release()
        }
    }
}
