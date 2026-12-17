package dev.sentinel.android

import android.content.Context
import android.media.AudioManager
import android.os.Build

/** OEM declarations, not measurements of the active route or acoustic response. */
enum class HardwareSupport {
    REPORTED_SUPPORTED,
    REPORTED_UNSUPPORTED,
    UNKNOWN
}

data class AudioHardwareCapabilities(
    val microphoneNearUltrasound: HardwareSupport = HardwareSupport.UNKNOWN,
    val speakerNearUltrasound: HardwareSupport = HardwareSupport.UNKNOWN,
    val unprocessedCapture: HardwareSupport = HardwareSupport.UNKNOWN,
    val preferredOutputSampleRate: Int? = null,
    val preferredFramesPerBuffer: Int? = null
) {
    companion object {
        fun inspect(context: Context): AudioHardwareCapabilities {
            val manager = try {
                context.getSystemService(AudioManager::class.java)
            } catch (_: RuntimeException) {
                null
            }
            return fromProperties(Build.VERSION.SDK_INT) { property ->
                val key = when (property) {
                    AudioHardwareProperty.MIC_NEAR_ULTRASOUND ->
                        AudioManager.PROPERTY_SUPPORT_MIC_NEAR_ULTRASOUND
                    AudioHardwareProperty.SPEAKER_NEAR_ULTRASOUND ->
                        AudioManager.PROPERTY_SUPPORT_SPEAKER_NEAR_ULTRASOUND
                    AudioHardwareProperty.UNPROCESSED_CAPTURE ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
                            AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED else null
                    AudioHardwareProperty.OUTPUT_SAMPLE_RATE ->
                        AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE
                    AudioHardwareProperty.OUTPUT_FRAMES_PER_BUFFER ->
                        AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER
                }
                key?.let { manager?.getProperty(it) }
            }
        }

        /** Injectable property reader: no AudioRecord, AudioTrack or permissions required. */
        internal fun fromProperties(
            apiLevel: Int,
            read: (AudioHardwareProperty) -> String?
        ): AudioHardwareCapabilities {
            fun property(key: AudioHardwareProperty): String? = try {
                read(key)
            } catch (_: RuntimeException) {
                null
            }

            return AudioHardwareCapabilities(
                microphoneNearUltrasound = if (apiLevel >= 23)
                    parseHardwareSupport(property(AudioHardwareProperty.MIC_NEAR_ULTRASOUND))
                    else HardwareSupport.UNKNOWN,
                speakerNearUltrasound = if (apiLevel >= 23)
                    parseHardwareSupport(property(AudioHardwareProperty.SPEAKER_NEAR_ULTRASOUND))
                    else HardwareSupport.UNKNOWN,
                unprocessedCapture = if (apiLevel >= 24)
                    parseHardwareSupport(property(AudioHardwareProperty.UNPROCESSED_CAPTURE))
                    else HardwareSupport.UNKNOWN,
                preferredOutputSampleRate = if (apiLevel >= 17)
                    parsePositiveHint(property(AudioHardwareProperty.OUTPUT_SAMPLE_RATE))
                    else null,
                preferredFramesPerBuffer = if (apiLevel >= 17)
                    parsePositiveHint(property(AudioHardwareProperty.OUTPUT_FRAMES_PER_BUFFER))
                    else null
            )
        }
    }
}

internal enum class AudioHardwareProperty {
    MIC_NEAR_ULTRASOUND,
    SPEAKER_NEAR_ULTRASOUND,
    UNPROCESSED_CAPTURE,
    OUTPUT_SAMPLE_RATE,
    OUTPUT_FRAMES_PER_BUFFER
}

internal fun parseHardwareSupport(value: String?): HardwareSupport =
    when (value?.trim()?.lowercase()) {
        "true" -> HardwareSupport.REPORTED_SUPPORTED
        "false" -> HardwareSupport.REPORTED_UNSUPPORTED
        else -> HardwareSupport.UNKNOWN
    }

internal fun parsePositiveHint(value: String?): Int? =
    value?.trim()?.toIntOrNull()?.takeIf { it > 0 }
