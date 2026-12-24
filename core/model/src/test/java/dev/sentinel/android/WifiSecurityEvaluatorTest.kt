package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiSecurityEvaluatorTest {

    @Test
    fun detectsDuplicateSsidSecurityMismatchAndLegacyCiphers() {
        val aps = listOf(
            WifiApObservation("CorpNet", "aa:bb:cc:dd:ee:01", "[WPA2-PSK-CCMP][ESS]", 5180, -55),
            WifiApObservation("CorpNet", "aa:bb:cc:dd:ee:99", "[ESS]", 2437, -42),
            WifiApObservation("OldRouter", "11:22:33:44:55:66", "[WEP][ESS]", 2412, -70),
            WifiApObservation("Modern6G", "77:88:99:aa:bb:cc", "[WPA3-SAE-CCMP][ESS]", 6155, -60)
        )

        val result = WifiSecurityEvaluator.evaluate(aps, isRussian = false)

        assertEquals(4, result.totalNetworks)
        assertEquals(1, result.openCount)
        assertEquals(1, result.weakCount)
        assertTrue(result.findings.any { it.code == "DUPLICATE_SSID_SECURITY_MISMATCH" && it.isWarning })
        assertTrue(result.findings.any { it.code == "LEGACY_WIFI_CIPHER" && it.isWarning })
        assertEquals(WifiBand.BAND_5_GHZ, WifiSecurityEvaluator.classifyBand(5180))
        assertEquals(WifiBand.BAND_6_GHZ, WifiSecurityEvaluator.classifyBand(6155))
        assertEquals(WifiSecurityLevel.WPA3, WifiSecurityEvaluator.classifySecurity("[WPA3-SAE-CCMP][ESS]"))
    }
}
