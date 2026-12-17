package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class AudioSourcePolicyTest {
    @Test
    fun api23NeverUsesUnprocessedEvenIfDeclaredSupported() {
        val candidates = AudioSourcePolicy.candidates(23, HardwareSupport.REPORTED_SUPPORTED)
        assertEquals(8, candidates.size)
        assertFalse(candidates.any { it.source == DiagnosticAudioSource.UNPROCESSED })
        assertEquals(CaptureCandidate(DiagnosticAudioSource.VOICE_RECOGNITION, 48_000), candidates.first())
    }

    @Test
    fun supportedApi24PrefersBandwidthAndThenSource() {
        val candidates = AudioSourcePolicy.candidates(24, HardwareSupport.REPORTED_SUPPORTED)
        assertEquals(12, candidates.size)
        assertEquals(
            listOf(DiagnosticAudioSource.UNPROCESSED, DiagnosticAudioSource.VOICE_RECOGNITION, DiagnosticAudioSource.MIC),
            candidates.take(3).map { it.source }
        )
        assertEquals(listOf(48_000, 44_100, 32_000, 16_000), candidates.map { it.sampleRate }.distinct())
        assertEquals(CaptureCandidate(DiagnosticAudioSource.UNPROCESSED, 44_100), candidates[3])
    }

    @Test
    fun unsupportedAndUnknownNeverRequestUnprocessed() {
        for (support in listOf(HardwareSupport.REPORTED_UNSUPPORTED, HardwareSupport.UNKNOWN)) {
            val candidates = AudioSourcePolicy.candidates(35, support)
            assertEquals(8, candidates.size)
            assertFalse(candidates.any { it.source == DiagnosticAudioSource.UNPROCESSED })
        }
    }

    @Test
    fun failedResourcesReleaseBeforeNextAttemptAndSuccessTransfersOwnership() {
        val candidates = AudioSourcePolicy.candidates(24, HardwareSupport.REPORTED_SUPPORTED).take(4)
        val events = mutableListOf<String>()
        val started = selectStartedCapture(
            candidates,
            ensureCanAttempt = {},
            create = { candidate ->
                val index = candidates.indexOf(candidate)
                events += "create$index"
                if (index == 0) null else index
            },
            startAndValidate = { index -> events += "start$index"; index == 2 },
            release = { index -> events += "release$index" }
        )
        assertEquals(listOf("create0", "create1", "start1", "release1", "create2", "start2"), events)
        assertEquals(2, started?.resource)
        assertEquals(candidates[2], started?.candidate)
    }

    @Test
    fun allFailedAttemptsReleaseEveryCreatedResource() {
        val candidates = AudioSourcePolicy.candidates(23, HardwareSupport.UNKNOWN).take(2)
        val released = mutableListOf<CaptureCandidate>()
        assertNull(selectStartedCapture(candidates, {}, { it }, { false }, { released += it }))
        assertEquals(candidates, released)
    }

    @Test
    fun securityFailureAfterCreationReleasesAndDoesNotFallback() {
        val candidates = AudioSourcePolicy.candidates(23, HardwareSupport.UNKNOWN)
        var created = 0
        var released = 0
        assertThrows(SecurityException::class.java) {
            selectStartedCapture(
                candidates, {}, { ++created },
                { throw SecurityException("permission revoked") }, { released++ }
            )
        }
        assertEquals(1, created)
        assertEquals(1, released)
    }

    @Test
    fun cancellationAfterStartReleasesAndDoesNotFallback() {
        val candidates = AudioSourcePolicy.candidates(23, HardwareSupport.UNKNOWN)
        var checks = 0
        var created = 0
        var released = 0
        assertThrows(CancellationException::class.java) {
            selectStartedCapture(
                candidates,
                { if (++checks == 3) throw CancellationException() },
                { ++created }, { true }, { released++ }
            )
        }
        assertEquals(1, created)
        assertEquals(1, released)
    }

    @Test
    fun cancellationBeforeCreationDoesNotOpenAnyResource() {
        val candidates = AudioSourcePolicy.candidates(23, HardwareSupport.UNKNOWN)
        var created = 0
        assertThrows(CancellationException::class.java) {
            selectStartedCapture(candidates, { throw CancellationException() }, { ++created }, { true }, {})
        }
        assertEquals(0, created)
    }
}
