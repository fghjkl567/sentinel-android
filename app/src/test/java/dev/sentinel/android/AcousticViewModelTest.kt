package dev.sentinel.android

import android.os.Looper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AcousticViewModelTest {

    @Test
    fun startSampleAndStopRetainsLastReadingAndBoundsWaterfallTo48Frames() {
        val gate = CompletableDeferred<Unit>()
        var emitter: ((AudioDiagnostics.Sample) -> Unit)? = null
        val events = mutableListOf<Pair<String, String>>()

        val viewModel = AcousticViewModel { onSample ->
            emitter = onSample
            gate.await()
        }
        viewModel.onPermissionGrantChanged(true)
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { c, m -> events += c to m }
        idleMainLooper()

        assertTrue(viewModel.uiState.value.isCapturing)
        assertTrue(viewModel.uiState.value.isMeasuringActive)
        assertEquals(listOf("AUDIO"), events.map { it.first })

        repeat(55) { i ->
            emitter!!.invoke(sample(dbfs = if (i == 10) -20.0 else -45.0, bandLevel = -50.0 - i))
        }
        idleMainLooper()

        val active = viewModel.uiState.value
        assertEquals(-45.0, active.dbfs!!, 0.01)
        assertEquals(48_000, active.sampleRate)
        assertEquals(48, active.waterfallHistory.size)
        assertEquals(-20.0, active.summary.peakDbfs!!, 0.01)
        assertEquals(1, active.summary.crossings)

        // Stop capture: last reading and charts remain visible
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { c, m -> events += c to m }
        idleMainLooper()

        val stopped = viewModel.uiState.value
        assertFalse(stopped.isCapturing)
        assertFalse(stopped.isMeasuringActive)
        assertEquals("Measurement stopped", stopped.status)
        assertEquals(-45.0, stopped.dbfs!!, 0.01)
        assertEquals(48, stopped.waterfallHistory.size)
        assertTrue(stopped.spectrumHistory.isNotEmpty())
        assertEquals(2, events.count { it.first == "AUDIO" })
        assertTrue(events.any { it.first == "SPECTRUM" })
    }

    @Test
    fun observeMonitorStreamMirrorsLiveSpectrumAndHistoryWithoutLocalRecorder() {
        var localCaptureCalled = false
        val viewModel = AcousticViewModel {
            localCaptureCalled = true
        }
        val hist = listOf(
            SpectrumHistoryEntry(timestampMs = 10_000L, dbfs = -38.5, peakFreqHz = 1_200.0, background = true)
        )
        viewModel.observeMonitorStream(
            isRunning = true,
            sample = sample(dbfs = -38.5),
            monitorHistory = hist,
            isRussian = true
        )
        val live = viewModel.uiState.value
        assertFalse(localCaptureCalled)
        assertTrue(live.isCapturing)
        assertEquals(-38.5, live.dbfs!!, 0.01)
        assertEquals(1, live.spectrumHistory.size)

        viewModel.observeMonitorStream(
            isRunning = false,
            sample = null,
            monitorHistory = hist,
            isRussian = true
        )
        assertFalse(viewModel.uiState.value.isCapturing)
        assertEquals(1, viewModel.uiState.value.spectrumHistory.size)
    }

    @Test
    fun thresholdSnapsToFiveDbStepsClearsSummaryAndIsIgnoredWhileCapturing() {
        val gate = CompletableDeferred<Unit>()
        var emitter: ((AudioDiagnostics.Sample) -> Unit)? = null
        val viewModel = AcousticViewModel { onSample ->
            emitter = onSample
            gate.await()
        }
        viewModel.onPermissionGrantChanged(true)
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { _, _ -> }
        idleMainLooper()
        emitter!!.invoke(sample(dbfs = -25.0))
        idleMainLooper()

        // Ignored while capturing
        viewModel.onThresholdChanged(-50f)
        assertEquals(-30f, viewModel.uiState.value.thresholdDbfs)

        // Stop capture, then change threshold -> snaps and clears previous readings
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { _, _ -> }
        idleMainLooper()

        viewModel.onThresholdChanged(-42.3f)
        val reset = viewModel.uiState.value
        assertEquals(-40f, reset.thresholdDbfs)
        assertNull(reset.dbfs)
        assertNull(reset.sampleRate)
        assertTrue(reset.spectrum.isEmpty())
        assertTrue(reset.waterfallHistory.isEmpty())
        assertNull(reset.summary.peakDbfs)
        assertNull(reset.status)
    }

    @Test
    fun lockingCancelsCaptureClearsReadingsAndRejectsLateSamples() {
        val release = CompletableDeferred<Unit>()
        var emitter: ((AudioDiagnostics.Sample) -> Unit)? = null
        val viewModel = AcousticViewModel { onSample ->
            emitter = onSample
            try {
                CompletableDeferred<Unit>().await()
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) { release.await() }
                throw cancelled
            }
        }
        viewModel.onPermissionGrantChanged(true)
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { _, _ -> }
        idleMainLooper()
        emitter!!.invoke(sample(dbfs = -28.0))
        idleMainLooper()
        assertEquals(-28.0, viewModel.uiState.value.dbfs!!, 0.01)

        viewModel.onLocked(isRussian = false)
        idleMainLooper()

        // While AudioRecord release is still pending, button stays disabled (isStopping) and readings are cleared
        assertTrue(viewModel.uiState.value.isStopping)
        assertNull(viewModel.uiState.value.dbfs)
        assertTrue(viewModel.uiState.value.spectrum.isEmpty())
        assertTrue(viewModel.uiState.value.waterfallHistory.isEmpty())

        // Late sample callback after lock is ignored
        emitter.invoke(sample(dbfs = -15.0))
        idleMainLooper()
        assertNull(viewModel.uiState.value.dbfs)

        release.complete(Unit)
        idleMainLooper()
        assertFalse(viewModel.uiState.value.isCapturing)
        assertFalse(viewModel.uiState.value.isStopping)
        assertEquals("Measurement stopped on lock", viewModel.uiState.value.status)
    }

    @Test
    fun backgroundStopPreservesLastReadingAndErrorReportsLocalizedStatus() {
        val gate = CompletableDeferred<Unit>()
        var emitter: ((AudioDiagnostics.Sample) -> Unit)? = null
        var attempt = 0
        val viewModel = AcousticViewModel { onSample ->
            attempt++
            if (attempt == 1) {
                emitter = onSample
                gate.await()
            } else {
                throw IllegalStateException("AudioRecord busy")
            }
        }
        viewModel.onPermissionGrantChanged(true)
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = true) { _, _ -> }
        idleMainLooper()
        emitter!!.invoke(sample(dbfs = -33.0))
        idleMainLooper()

        viewModel.onBackgrounded(isRussian = true)
        idleMainLooper()
        assertFalse(viewModel.uiState.value.isCapturing)
        assertEquals("Измерение остановлено при сворачивании", viewModel.uiState.value.status)
        assertEquals(-33.0, viewModel.uiState.value.dbfs!!, 0.01)

        // Second start fails -> reports localized error and clears isCapturing
        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertFalse(viewModel.uiState.value.isCapturing)
        assertEquals("The audio measurement could not be completed.", viewModel.uiState.value.status)
    }

    @Test
    fun deniedPermissionUpdatesStatusAndBlocksStart() {
        var started = false
        val viewModel = AcousticViewModel {
            started = true
        }
        viewModel.onPermissionResult(granted = false, isRussian = false)
        assertFalse(viewModel.uiState.value.permissionGranted)
        assertEquals("Microphone permission was not granted", viewModel.uiState.value.status)

        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertFalse(started)
        assertFalse(viewModel.uiState.value.isCapturing)
    }

    @Test
    fun adjustableCalibrationAndBeaconRulesWorkAndClearOnLock() {
        var now = 1_000L
        var saved = emptyList<BeaconRule>()
        val gate = CompletableDeferred<Unit>()
        var emitter: ((AudioDiagnostics.Sample) -> Unit)? = null
        val events = mutableListOf<Pair<String, String>>()

        val viewModel = AcousticViewModel(
            captureAudio = { onSample ->
                emitter = onSample
                gate.await()
            },
            loadRules = { saved },
            saveRules = { saved = it },
            clockMs = { now }
        )

        viewModel.onPermissionGrantChanged(true)
        viewModel.cycleCalibrationDuration() // 5 -> 10
        assertEquals(10, viewModel.uiState.value.noiseFloor.durationSec)

        viewModel.toggleCapture(unlocked = true, setupMode = false, isRussian = false) { c, m -> events += c to m }
        idleMainLooper()

        viewModel.toggleNoiseCalibration()
        assertTrue(viewModel.uiState.value.noiseFloor.isCalibrating)

        val pcm19k = ShortArray(4_096) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 19_000.0 * i / 48_000.0) * 0.05 * Short.MAX_VALUE).toInt().toShort()
        }
        val frame19k = SpectrumAnalyzer.analyzeFrame(pcm19k, 48_000)
        val emit = requireNotNull(emitter)
        emit.invoke(sample(dbfs = -52.0, normalized = frame19k.normalized))
        now = 11_000L
        emit.invoke(sample(dbfs = -48.0, normalized = frame19k.normalized))
        idleMainLooper()

        assertFalse(viewModel.uiState.value.noiseFloor.isCalibrating)
        assertEquals(-50.0, viewModel.uiState.value.noiseFloor.baselineDbfs!!, 0.01)

        val detected = (viewModel.uiState.value.beaconScan as BeaconScanResult.Detected).detection
        assertEquals(BeaconAction.ASK, detected.action)

        viewModel.logDetectedBeacon(detected, isRussian = false) { c, m -> events += c to m }
        assertTrue(events.any { it.first == "BEACON" })

        viewModel.ignoreDetectedBeacon(detected.frequencyHz)
        assertEquals(1, saved.size)
        assertEquals(BeaconAction.IGNORE, (viewModel.uiState.value.beaconScan as BeaconScanResult.Detected).detection.action)

        viewModel.onLocked(isRussian = false)
        idleMainLooper()
        assertNull(viewModel.uiState.value.noiseFloor.baselineDbfs)
        assertNull(viewModel.uiState.value.beaconScan)
        assertEquals(1, viewModel.uiState.value.beaconRules.size)

        viewModel.clearBeaconRules()
        assertTrue(saved.isEmpty())
        assertTrue(viewModel.uiState.value.beaconRules.isEmpty())
    }

    @Test
    fun fftWindowCyclingResetsPeakHoldAndMicHoldIsMutuallyExclusiveWithCapture() {
        val holdGate = CompletableDeferred<Unit>()
        var captureStarted = false
        val events = mutableListOf<Pair<String, String>>()

        val viewModel = AcousticViewModel(
            holdMic = { holdGate.await() },
            captureAudio = { captureStarted = true }
        )
        viewModel.onPermissionGrantChanged(true)

        assertEquals(FftWindowFunction.HANN, viewModel.uiState.value.fftWindow)
        viewModel.togglePeakHold()
        viewModel.cycleFftWindow()
        assertEquals(FftWindowFunction.HAMMING, viewModel.uiState.value.fftWindow)
        assertTrue(viewModel.uiState.value.peakHoldBands.isEmpty())

        viewModel.toggleMicHold(unlocked = true, setupMode = false, isRussian = false) { c, m -> events += c to m }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isMicHoldActive)
        assertTrue(viewModel.uiState.value.isCapturing)
        assertFalse(viewModel.uiState.value.isMeasuringActive)

        // Cannot start regular capture while mic hold is active (stopping hold instead requires toggleMicHold)
        viewModel.onLocked(isRussian = false)
        idleMainLooper()
        assertFalse(viewModel.uiState.value.isMicHoldActive)
        assertFalse(viewModel.uiState.value.isCapturing)
        assertFalse(captureStarted)
        assertEquals(FftWindowFunction.HAMMING, viewModel.uiState.value.fftWindow)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun sample(
        dbfs: Double,
        bandLevel: Double = -60.0,
        normalized: NormalizedSpectrum? = null
    ) = AudioDiagnostics.Sample(
        rms = 100.0,
        peak = 200,
        dbfs = dbfs,
        sampleRate = 48_000,
        spectrumDbfs = List(10) { bandLevel },
        selectedSource = DiagnosticAudioSource.MIC,
        normalized = normalized
    )
}
