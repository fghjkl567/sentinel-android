package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class AudioMaskingViewModel(
    private val playMasking: suspend (
        stateProvider: () -> AudioMaskingUiState,
        onTrackChanged: (String?) -> Unit,
        onInterrupted: () -> Unit
    ) -> Unit
) : ViewModel() {
    private val state = MutableStateFlow(AudioMaskingUiState())
    val uiState: StateFlow<AudioMaskingUiState> = state.asStateFlow()
    private var playJob: Job? = null

    @MainThread
    fun selectProfile(profile: MaskingNoiseProfile) {
        state.value = state.value.copy(profile = profile, preset = MaskingPreset.CUSTOM)
    }

    @MainThread
    fun selectPreset(preset: MaskingPreset) {
        state.value = state.value.copy(
            preset = preset,
            profile = preset.noiseProfile,
            levelFraction = preset.levelFraction,
            noiseMixRatio = preset.noiseMixRatio
        )
    }

    @MainThread
    fun cyclePreset() {
        selectPreset(state.value.preset.nextStandard())
    }

    @MainThread
    fun onLevelChanged(fraction: Float) {
        state.value = state.value.copy(
            levelFraction = fraction.coerceIn(0.10f, NoiseGenerator.MAX_SAFE_GAIN),
            preset = MaskingPreset.CUSTOM
        )
    }

    @MainThread
    fun setAdaptiveVolumeEnabled(enabled: Boolean) {
        state.value = state.value.copy(adaptiveVolumeEnabled = enabled)
    }

    @MainThread
    fun onAdaptiveMaxGainChanged(maxGain: Float) {
        val clampedMax = maxGain.coerceIn(0.25f, NoiseGenerator.MAX_SAFE_GAIN)
        val clampedMin = state.value.adaptiveMinGain.coerceAtMost(clampedMax - 0.10f).coerceAtLeast(0.10f)
        state.value = state.value.copy(
            adaptiveMinGain = clampedMin,
            adaptiveMaxGain = clampedMax
        )
    }

    @MainThread
    fun onNoiseMixChanged(ratio: Float) {
        state.value = state.value.copy(
            noiseMixRatio = ratio.coerceIn(0f, 1f),
            preset = MaskingPreset.CUSTOM
        )
    }

    @MainThread
    fun addTracks(newTracks: List<MaskingTrackRef>) {
        if (newTracks.isEmpty()) return
        val existingUris = state.value.tracks.mapTo(mutableSetOf()) { it.uri }
        val merged = state.value.tracks + newTracks.distinctBy { it.uri }.filter { it.uri !in existingUris }
        state.value = state.value.copy(tracks = merged)
    }

    @MainThread
    fun clearTracks() {
        state.value = state.value.copy(tracks = emptyList(), activeTrackName = null)
    }

    @MainThread
    fun resetDefaults(isRussian: Boolean) {
        playJob?.cancel()
        playJob = null
        state.value = AudioMaskingUiState(
            status = UiText.get(isRussian, "Настройки маскирования сброшены.", "Masking settings reset.")
        )
    }

    @MainThread
    fun cyclePlaybackOrder() {
        state.value = state.value.copy(playbackOrder = state.value.playbackOrder.next())
    }

    @MainThread
    fun togglePlayback(
        unlocked: Boolean,
        isRussian: Boolean,
        onStopMicrophoneFirst: () -> Unit,
        onEvent: EventSink
    ) {
        if (state.value.isPlaying) {
            stop(isRussian, reason = null)
            return
        }
        if (!unlocked) return
        onStopMicrophoneFirst()
        state.value = state.value.copy(
            isPlaying = true,
            status = UiText.get(
                isRussian,
                "Воспроизводится локальный маскирующий шум (микрофон отключён).",
                "Playing local masking noise (microphone stopped)."
            )
        )
        onEvent.record(
            "AUDIO",
            UiText.get(
                isRussian,
                "Запущено локальное аудиомаскирование (${state.value.profile.name})",
                "Local audio masking started (${state.value.profile.name})"
            )
        )
        playJob = viewModelScope.launch {
            try {
                playMasking(
                    { state.value },
                    { trackName ->
                        if (state.value.isPlaying) {
                            state.value = state.value.copy(activeTrackName = trackName)
                        }
                    },
                    {
                        stop(
                            isRussian,
                            reason = UiText.get(
                                isRussian,
                                "Маскирование остановлено: потерян аудиофокус или сменился аудиовыход.",
                                "Masking stopped: audio focus lost or audio output changed."
                            )
                        )
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = state.value.copy(
                    isPlaying = false,
                    activeTrackName = null,
                    status = UiText.get(
                        isRussian,
                        "Не удалось запустить воспроизведение маскирующего шума.",
                        "Could not start masking audio playback."
                    )
                )
            } finally {
                if (state.value.isPlaying) {
                    state.value = state.value.copy(isPlaying = false, activeTrackName = null)
                }
            }
        }
    }

    @MainThread
    fun stopIfRunning(isRussian: Boolean) {
        if (state.value.isPlaying) stop(isRussian, reason = null)
    }

    @MainThread
    fun onLocked(isRussian: Boolean) {
        playJob?.cancel()
        playJob = null
        state.value = state.value.copy(
            isPlaying = false,
            activeTrackName = null,
            status = if (state.value.isPlaying) {
                UiText.get(isRussian, "Маскирование остановлено при блокировке.", "Masking stopped on lock.")
            } else null
        )
    }

    private fun stop(isRussian: Boolean, reason: String?) {
        playJob?.cancel()
        playJob = null
        state.value = state.value.copy(
            isPlaying = false,
            activeTrackName = null,
            status = reason ?: UiText.get(isRussian, "Маскирование остановлено.", "Masking stopped.")
        )
    }

    override fun onCleared() {
        playJob?.cancel()
        playJob = null
        super.onCleared()
    }
}
