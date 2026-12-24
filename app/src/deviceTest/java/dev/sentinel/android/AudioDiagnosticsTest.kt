package dev.sentinel.android

import android.Manifest
import android.content.Context
import android.os.Looper
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioDiagnosticsTest {
    @get:Rule
    val permission = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    @Test
    fun capturesCompleteFrameAndReleasesRecorderOnCancellation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        repeat(2) {
            val first = CompletableDeferred<Pair<AudioDiagnostics.Sample, Boolean>>()
            val job = launch {
                AudioDiagnostics.capture(context) { sample ->
                    first.complete(sample to (Looper.myLooper() == Looper.getMainLooper()))
                }
            }
            try {
                val (sample, onMain) = withTimeout(20_000) { first.await() }
                assertTrue(onMain)
                assertTrue(sample.dbfs.isFinite())
                assertTrue(sample.dbfs in -120.0..0.0)
                assertTrue(sample.sampleRate > 0)
                if (Build.VERSION.SDK_INT < 24) {
                    assertNotEquals(DiagnosticAudioSource.UNPROCESSED, sample.selectedSource)
                }
                if (sample.selectedSource == DiagnosticAudioSource.UNPROCESSED) {
                    assertEquals(HardwareSupport.REPORTED_SUPPORTED, AudioHardwareCapabilities.inspect(context).unprocessedCapture)
                }
                assertEquals(SpectrumAnalyzer.bandLabels(sample.sampleRate).size, sample.spectrumDbfs.size)
                assertTrue(sample.spectrumDbfs.all { it.isFinite() })
            } finally {
                job.cancelAndJoin()
            }
        }
    }
}
