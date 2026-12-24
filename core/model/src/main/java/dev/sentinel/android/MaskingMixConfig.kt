package dev.sentinel.android

enum class MaskingPlaybackOrder {
    SEQUENTIAL,
    REPEAT_ONE,
    SHUFFLE;

    fun next(): MaskingPlaybackOrder = when (this) {
        SEQUENTIAL -> REPEAT_ONE
        REPEAT_ONE -> SHUFFLE
        SHUFFLE -> SEQUENTIAL
    }

    fun nextIndex(currentIndex: Int, size: Int, randomInt: (Int) -> Int = { 0 }): Int {
        if (size <= 0) return -1
        if (size == 1) return 0
        val safeCurrent = currentIndex.coerceIn(0, size - 1)
        return when (this) {
            SEQUENTIAL -> (safeCurrent + 1) % size
            REPEAT_ONE -> safeCurrent
            SHUFFLE -> {
                val pick = randomInt(size).coerceIn(0, size - 1)
                if (pick == safeCurrent) (safeCurrent + 1) % size else pick
            }
        }
    }
}

enum class MaskingPreset(
    val noiseProfile: MaskingNoiseProfile,
    val levelFraction: Float,
    val noiseMixRatio: Float
) {
    OFFICE_VOICE(MaskingNoiseProfile.SPEECH_SHAPED, 0.40f, 0.70f),
    CAFE_AMBIENT(MaskingNoiseProfile.PINK, 0.35f, 0.45f),
    SOFT_FOCUS(MaskingNoiseProfile.PINK, 0.25f, 0.60f),
    NIGHT_SOFT(MaskingNoiseProfile.WHITE, 0.18f, 0.80f),
    CUSTOM(MaskingNoiseProfile.SPEECH_SHAPED, 0.35f, 0.60f);

    fun nextStandard(): MaskingPreset = when (this) {
        OFFICE_VOICE -> CAFE_AMBIENT
        CAFE_AMBIENT -> SOFT_FOCUS
        SOFT_FOCUS -> NIGHT_SOFT
        NIGHT_SOFT, CUSTOM -> OFFICE_VOICE
    }
}

data class MaskingTrackRef(
    val uri: String,
    val displayName: String
)

object MaskingMixMath {
    fun effectiveNoiseGain(masterLevel: Float, noiseMixRatio: Float, hasTracks: Boolean): Float {
        val safeMaster = masterLevel.coerceIn(0f, NoiseGenerator.MAX_SAFE_GAIN)
        if (!hasTracks) return safeMaster
        return (safeMaster * noiseMixRatio.coerceIn(0f, 1f)).coerceIn(0f, NoiseGenerator.MAX_SAFE_GAIN)
    }

    fun effectiveTrackGain(masterLevel: Float, noiseMixRatio: Float, hasTracks: Boolean): Float {
        if (!hasTracks) return 0f
        val safeMaster = masterLevel.coerceIn(0f, NoiseGenerator.MAX_SAFE_GAIN)
        val trackRatio = 1f - noiseMixRatio.coerceIn(0f, 1f)
        return (safeMaster * trackRatio).coerceIn(0f, NoiseGenerator.MAX_SAFE_GAIN)
    }
}
