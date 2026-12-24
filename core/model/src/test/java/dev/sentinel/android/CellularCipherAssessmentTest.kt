package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellularCipherAssessmentTest {
    @Test
    fun missingOrUntrustedSourceIsUnknown() {
        val untrusted = CellularCipherAssessment.assess("GSM", "A5/1", "modem", 1L, false)
        assertEquals(CellularCipherAssessment.Status.UNKNOWN, untrusted.status)
        assertEquals(CellularCipherAssessment.Availability.UNTRUSTED_OR_INVALID, untrusted.availability)
        assertNull(untrusted.algorithm)

        val empty = CellularCipherAssessment.assess("GSM", null, null, null, false)
        assertEquals(CellularCipherAssessment.Status.UNKNOWN, empty.status)
        assertEquals(CellularCipherAssessment.Availability.NOT_EXPOSED_BY_ANDROID, empty.availability)
    }

    @Test
    fun a50MeansNoGsmAirInterfaceCiphering() {
        val result = assess("A5/0")
        assertEquals(CellularCipherAssessment.Status.UNENCRYPTED, result.status)
        assertEquals(CellularCipherAssessment.Availability.EXPOSED, result.availability)
    }

    @Test
    fun a51AndA52AreWeakLegacyCiphers() {
        assertEquals(CellularCipherAssessment.Status.WEAK_LEGACY, assess("A5/1").status)
        assertEquals(CellularCipherAssessment.Status.WEAK_LEGACY, assess("A5/2").status)
    }

    @Test
    fun a53AndA54AreLegacyGsmCiphers() {
        assertEquals(CellularCipherAssessment.Status.LEGACY_CIPHER, assess("A5/3").status)
        assertEquals(CellularCipherAssessment.Status.LEGACY_CIPHER, assess("A5/4").status)
    }

    @Test
    fun a5IsNotAppliedToLteOrNr() {
        val mismatch = CellularCipherAssessment.assess("LTE", "A5/1", "modem", 1L, true)
        assertEquals(CellularCipherAssessment.Status.UNRECOGNIZED, mismatch.status)
        assertEquals(CellularCipherAssessment.Availability.UNTRUSTED_OR_INVALID, mismatch.availability)

        val nr = CellularCipherAssessment.assess("NR", "NEA2", "modem", 1L, true)
        assertEquals(CellularCipherAssessment.Status.UNKNOWN, nr.status)
        assertEquals(CellularCipherAssessment.Availability.NOT_EXPOSED_BY_ANDROID, nr.availability)
    }

    @Test
    fun unknownPreservesSourceTimestampAndTechnologyWithoutInferringCipher() {
        val observation = CellularCipherAssessment.unknown(
            observedTechnology = "gsm",
            source = "Android TelephonyManager (public API)",
            observedAtMs = 1_700_000_000_000L
        )
        assertEquals(CellularCipherAssessment.Status.UNKNOWN, observation.status)
        assertEquals(CellularCipherAssessment.Availability.NOT_EXPOSED_BY_ANDROID, observation.availability)
        assertNull(observation.algorithm)
        assertEquals("GSM", observation.observedTechnology)
        assertEquals("Android TelephonyManager (public API)", observation.source)
        assertEquals(1_700_000_000_000L, observation.observedAtMs)
        assertTrue(observation.statusLabel(true).contains("Неизвестно"))
        assertTrue(observation.statusLabel(false).contains("Unknown"))
        assertTrue(observation.availabilityLabel(true).isNotBlank())
        assertTrue(observation.availabilityLabel(false).isNotBlank())
        assertTrue(observation.localizedExplanation(true).contains("не угадывает"))
        assertTrue(observation.localizedExplanation(false).contains("will not infer"))
    }

    @Test
    fun referenceCoversAllGsmA5AlgorithmsAndDistinctProtectionLayers() {
        for (isRussian in listOf(true, false)) {
            val gsmRefs = CellularCipherAssessment.gsmCipherReference(isRussian)
            assertEquals(listOf("A5/0", "A5/1", "A5/2", "A5/3", "A5/4"), gsmRefs.map { it.code })
            assertTrue(gsmRefs.first { it.code == "A5/3" }.summary.contains("KASUMI"))
            assertTrue(gsmRefs.first { it.code == "A5/4" }.securityLevel.contains("128"))

            val layers = CellularCipherAssessment.protectionLayers(isRussian)
            assertEquals(3, layers.size)
            assertTrue(layers[0].algorithms.contains("A5/0"))
            assertTrue(layers[1].algorithms.contains("EEA") && layers[1].algorithms.contains("NEA"))
            assertTrue(layers[2].layer.contains("E2EE"))

            val disclaimer = CellularCipherAssessment.scopeDisclaimer(isRussian)
            assertTrue(disclaimer.contains("IMSI"))
        }
    }

    private fun assess(algorithm: String) =
        CellularCipherAssessment.assess("GSM", algorithm, "trusted modem diagnostic", 1L, true)
}
