package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Test

class CellularCipherAssessmentTest {
    @Test
    fun missingOrUntrustedSourceIsUnknown() {
        assertEquals(CellularCipherAssessment.Status.UNKNOWN,
            CellularCipherAssessment.assess("GSM", "A5/1", "modem", 1L, false).status)
        assertEquals(CellularCipherAssessment.Status.UNKNOWN,
            CellularCipherAssessment.assess("GSM", null, null, null, false).status)
    }

    @Test
    fun a50MeansNoGsmAirInterfaceCiphering() {
        assertEquals(CellularCipherAssessment.Status.UNENCRYPTED, assess("A5/0").status)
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
        assertEquals(CellularCipherAssessment.Status.UNRECOGNIZED,
            CellularCipherAssessment.assess("LTE", "A5/1", "modem", 1L, true).status)
        assertEquals(CellularCipherAssessment.Status.UNKNOWN,
            CellularCipherAssessment.assess("NR", "NEA2", "modem", 1L, true).status)
    }

    private fun assess(algorithm: String) =
        CellularCipherAssessment.assess("GSM", algorithm, "trusted modem diagnostic", 1L, true)
}
