package dev.sentinel.android

/** A requested diagnostic source, not a guarantee of unprocessed hardware audio. */
enum class DiagnosticAudioSource {
    UNPROCESSED,
    VOICE_RECOGNITION,
    MIC
}

internal data class CaptureCandidate(
    val source: DiagnosticAudioSource,
    val sampleRate: Int
)

internal object AudioSourcePolicy {
    private val rates = listOf(48_000, 44_100, 32_000, 16_000)

    /** Preserve high-rate capture first; prefer the least-processed declared source at each rate. */
    fun candidates(apiLevel: Int, unprocessed: HardwareSupport): List<CaptureCandidate> {
        val sources = buildList {
            if (apiLevel >= 24 && unprocessed == HardwareSupport.REPORTED_SUPPORTED) {
                add(DiagnosticAudioSource.UNPROCESSED)
            }
            add(DiagnosticAudioSource.VOICE_RECOGNITION)
            add(DiagnosticAudioSource.MIC)
        }
        return rates.flatMap { rate -> sources.map { CaptureCandidate(it, rate) } }
    }
}

internal data class StartedCapture<T : Any>(
    val resource: T,
    val candidate: CaptureCandidate
)

/**
 * Transfers ownership only after a successful start and policy check.
 * Expected unsupported candidates return null/false. Permission, cancellation and unexpected
 * failures propagate rather than triggering a fallback. Failed resources are released before retry.
 */
internal fun <T : Any> selectStartedCapture(
    candidates: List<CaptureCandidate>,
    ensureCanAttempt: () -> Unit,
    create: (CaptureCandidate) -> T?,
    startAndValidate: (T) -> Boolean,
    release: (T) -> Unit
): StartedCapture<T>? {
    for (candidate in candidates) {
        ensureCanAttempt()
        val resource = create(candidate) ?: continue
        var transferred = false
        try {
            ensureCanAttempt()
            if (!startAndValidate(resource)) continue
            ensureCanAttempt()
            val started = StartedCapture(resource, candidate)
            transferred = true
            return started
        } finally {
            if (!transferred) release(resource)
        }
    }
    return null
}
