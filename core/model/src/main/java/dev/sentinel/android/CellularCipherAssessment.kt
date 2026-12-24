package dev.sentinel.android

object CellularCipherAssessment {
    enum class Status { UNKNOWN, UNENCRYPTED, WEAK_LEGACY, LEGACY_CIPHER, UNRECOGNIZED }

    data class Assessment(
        val status: Status,
        val algorithm: String?,
        val source: String?,
        val observedAtMs: Long?,
        val explanation: String
    )

    fun assess(
        technology: String?,
        algorithm: String?,
        source: String?,
        observedAtMs: Long?,
        sourceTrusted: Boolean
    ): Assessment {
        val normalizedTechnology = technology?.trim()?.uppercase()
        val normalizedAlgorithm = algorithm?.trim()?.uppercase()?.replace(" ", "")?.replace("-", "/")
        if (!sourceTrusted || source.isNullOrBlank() || normalizedTechnology == null ||
            normalizedAlgorithm == null || observedAtMs == null || observedAtMs <= 0L
        ) return unknown()

        if (normalizedTechnology != "GSM") {
            return if (normalizedAlgorithm.startsWith("A5/")) {
                Assessment(Status.UNRECOGNIZED, normalizedAlgorithm, source, observedAtMs,
                    "A5 algorithms apply to GSM; this technology/algorithm pairing is inconsistent.")
            } else unknown()
        }

        val status = when (normalizedAlgorithm) {
            "A5/0" -> Status.UNENCRYPTED
            "A5/1", "A5/2" -> Status.WEAK_LEGACY
            "A5/3", "A5/4" -> Status.LEGACY_CIPHER
            else -> Status.UNRECOGNIZED
        }
        val explanation = when (status) {
            Status.UNENCRYPTED -> "GSM air-interface ciphering is reported as disabled. This does not reveal separately end-to-end encrypted traffic."
            Status.WEAK_LEGACY -> "A legacy GSM cipher with known practical weaknesses is reported."
            Status.LEGACY_CIPHER -> "A GSM cipher is reported as active. This is not equivalent to modern LTE/5G security or end-to-end encryption."
            Status.UNRECOGNIZED -> "The reported algorithm is not in Sentinel's verified GSM reference list."
            Status.UNKNOWN -> "The negotiated cipher is not exposed by an available trusted source."
        }
        return Assessment(status, normalizedAlgorithm, source, observedAtMs, explanation)
    }

    fun unknown() = Assessment(
        Status.UNKNOWN, null, null, null,
        "Android's public APIs do not normally expose the negotiated GSM cipher. Sentinel will not infer it from signal strength, cell identity or 2G registration."
    )
}
