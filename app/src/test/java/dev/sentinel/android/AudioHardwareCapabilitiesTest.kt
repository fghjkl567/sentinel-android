package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class AudioHardwareCapabilitiesTest {
    @Test
    fun parsesThreeStatesWithoutTreatingMissingAsFalse() {
        assertEquals(HardwareSupport.REPORTED_SUPPORTED, parseHardwareSupport(" TRUE "))
        assertEquals(HardwareSupport.REPORTED_UNSUPPORTED, parseHardwareSupport("false"))
        for (value in listOf(null, "", "unknown", "1", "yes", "not false")) {
            assertEquals(HardwareSupport.UNKNOWN, parseHardwareSupport(value))
        }
    }

    @Test
    fun acceptsOnlyPositiveIntegerHints() {
        assertEquals(48000, parsePositiveHint(" 48000 "))
        assertEquals(192, parsePositiveHint("192"))
        for (value in listOf(null, "", "0", "-1", "NaN", "48.0", "2147483648")) {
            assertNull(parsePositiveHint(value))
        }
    }

    @Test
    fun api23NeverQueriesApi24Property() {
        val queried = mutableSetOf<AudioHardwareProperty>()
        val result = AudioHardwareCapabilities.fromProperties(23) {
            queried += it
            "true"
        }
        assertEquals(HardwareSupport.UNKNOWN, result.unprocessedCapture)
        assertFalse(AudioHardwareProperty.UNPROCESSED_CAPTURE in queried)
        assertEquals(HardwareSupport.REPORTED_SUPPORTED, result.microphoneNearUltrasound)
        assertEquals(HardwareSupport.REPORTED_SUPPORTED, result.speakerNearUltrasound)
    }

    @Test
    fun api24SeparatesInputOutputAndUnprocessedDeclarations() {
        val result = AudioHardwareCapabilities.fromProperties(24) {
            when (it) {
                AudioHardwareProperty.MIC_NEAR_ULTRASOUND -> "true"
                AudioHardwareProperty.SPEAKER_NEAR_ULTRASOUND -> "false"
                AudioHardwareProperty.UNPROCESSED_CAPTURE -> "true"
                AudioHardwareProperty.OUTPUT_SAMPLE_RATE -> "48000"
                AudioHardwareProperty.OUTPUT_FRAMES_PER_BUFFER -> "192"
            }
        }
        assertEquals(HardwareSupport.REPORTED_SUPPORTED, result.microphoneNearUltrasound)
        assertEquals(HardwareSupport.REPORTED_UNSUPPORTED, result.speakerNearUltrasound)
        assertEquals(HardwareSupport.REPORTED_SUPPORTED, result.unprocessedCapture)
        assertEquals(48000, result.preferredOutputSampleRate)
        assertEquals(192, result.preferredFramesPerBuffer)
    }

    @Test
    fun failedPropertyDoesNotDiscardOtherProperties() {
        val result = AudioHardwareCapabilities.fromProperties(35) {
            when (it) {
                AudioHardwareProperty.MIC_NEAR_ULTRASOUND -> throw IllegalStateException("unavailable")
                AudioHardwareProperty.SPEAKER_NEAR_ULTRASOUND -> "false"
                AudioHardwareProperty.UNPROCESSED_CAPTURE -> null
                AudioHardwareProperty.OUTPUT_SAMPLE_RATE -> "48000"
                AudioHardwareProperty.OUTPUT_FRAMES_PER_BUFFER -> "-1"
            }
        }
        assertEquals(HardwareSupport.UNKNOWN, result.microphoneNearUltrasound)
        assertEquals(HardwareSupport.REPORTED_UNSUPPORTED, result.speakerNearUltrasound)
        assertEquals(HardwareSupport.UNKNOWN, result.unprocessedCapture)
        assertEquals(48000, result.preferredOutputSampleRate)
        assertNull(result.preferredFramesPerBuffer)
    }

    @Test
    fun absentAudioServiceProducesUnknownProfile() {
        assertEquals(AudioHardwareCapabilities(), AudioHardwareCapabilities.fromProperties(35) { null })
    }
}
