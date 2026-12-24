package dev.sentinel.android

import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioMaskingViewModelTest {

    @Test
    fun startStopsMicrophoneFirstAndSupportsStopAndLock() {
        val gate = CompletableDeferred<Unit>()
        var micStopped = false
        val events = mutableListOf<Pair<String, String>>()
        val viewModel = AudioMaskingViewModel { _, _, _ -> gate.await() }

        viewModel.selectProfile(MaskingNoiseProfile.PINK)
        viewModel.onLevelChanged(0.5f)
        viewModel.togglePlayback(
            unlocked = true,
            isRussian = false,
            onStopMicrophoneFirst = { micStopped = true },
            onEvent = EventSink { c, m -> events += c to m }
        )
        idleMainLooper()

        assertTrue(micStopped)
        assertTrue(viewModel.uiState.value.isPlaying)
        assertEquals(MaskingNoiseProfile.PINK, viewModel.uiState.value.profile)
        assertEquals(1, events.size)

        viewModel.onLocked(isRussian = false)
        idleMainLooper()
        assertFalse(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun interruptionCallbackStopsPlaybackWithReason() {
        var interruptHandler: (() -> Unit)? = null
        val gate = CompletableDeferred<Unit>()
        val viewModel = AudioMaskingViewModel { _, _, onInterrupted ->
            interruptHandler = onInterrupted
            gate.await()
        }

        viewModel.togglePlayback(
            unlocked = true,
            isRussian = false,
            onStopMicrophoneFirst = {},
            onEvent = EventSink { _, _ -> }
        )
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isPlaying)

        interruptHandler?.invoke()
        idleMainLooper()
        assertFalse(viewModel.uiState.value.isPlaying)
        assertTrue(viewModel.uiState.value.status?.contains("audio focus") == true)
    }

    @Test
    fun safTracksPresetsMixAndOrderUpdateStateCleanly() {
        val viewModel = AudioMaskingViewModel { _, _, _ -> }
        viewModel.cyclePreset()
        assertEquals(MaskingPreset.CAFE_AMBIENT, viewModel.uiState.value.preset)
        assertEquals(MaskingNoiseProfile.PINK, viewModel.uiState.value.profile)

        val t1 = MaskingTrackRef("content://doc/1", "rain.ogg")
        val t2 = MaskingTrackRef("content://doc/2", "cafe.mp3")
        viewModel.addTracks(listOf(t1, t2, t1)) // deduplicates URI
        assertEquals(2, viewModel.uiState.value.tracks.size)

        viewModel.onNoiseMixChanged(0.25f)
        assertEquals(0.25f, viewModel.uiState.value.noiseMixRatio, 0.001f)
        assertEquals(MaskingPreset.CUSTOM, viewModel.uiState.value.preset)

        viewModel.cyclePlaybackOrder()
        assertEquals(MaskingPlaybackOrder.REPEAT_ONE, viewModel.uiState.value.playbackOrder)

        viewModel.clearTracks()
        assertTrue(viewModel.uiState.value.tracks.isEmpty())
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
