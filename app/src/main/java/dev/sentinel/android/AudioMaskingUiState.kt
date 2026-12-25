package dev.sentinel.android

internal data class AudioMaskingUiState(
    val isPlaying: Boolean = false,
    val preset: MaskingPreset = MaskingPreset.OFFICE_VOICE,
    val profile: MaskingNoiseProfile = MaskingNoiseProfile.SPEECH_SHAPED,
    val levelFraction: Float = 0.40f,
    val adaptiveVolumeEnabled: Boolean = false,
    val adaptiveMinGain: Float = 0.22f,
    val adaptiveMaxGain: Float = 0.78f,
    val noiseMixRatio: Float = 0.70f,
    val tracks: List<MaskingTrackRef> = emptyList(),
    val playbackOrder: MaskingPlaybackOrder = MaskingPlaybackOrder.SEQUENTIAL,
    val activeTrackName: String? = null,
    val status: String? = null
)
