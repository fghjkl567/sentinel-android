package dev.sentinel.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RadioChannelDecoderTest {

    @Test
    fun decodesGsmArfcnIncludingRegionAware1800Vs1900() {
        val gsm900 = RadioChannelDecoder.decode("GSM", 50)!!
        assertEquals("GSM-900", gsm900.band)
        assertEquals(945.0, gsm900.downlinkMhz, 0.01)

        val egsm = RadioChannelDecoder.decode("GSM", 1000)!!
        assertEquals("E-GSM-900", egsm.band)
        assertEquals(930.2, egsm.downlinkMhz, 0.01)

        val dcs = RadioChannelDecoder.decode("GSM", 512, ItuRegion.REGION_1)!!
        assertEquals("DCS-1800", dcs.band)
        assertEquals(1805.2, dcs.downlinkMhz, 0.01)

        val pcs = RadioChannelDecoder.decode("GSM", 512, ItuRegion.REGION_2)!!
        assertEquals("PCS-1900", pcs.band)
        assertEquals(1930.2, pcs.downlinkMhz, 0.01)

        val gsm850 = RadioChannelDecoder.decode("GSM", 128)!!
        assertEquals("GSM-850", gsm850.band)
        assertEquals(869.2, gsm850.downlinkMhz, 0.01)
    }

    @Test
    fun decodesWcdmaLteAnd5gNrChannels() {
        val umtsB1 = RadioChannelDecoder.decode("WCDMA", 10700)!!
        assertEquals("B1", umtsB1.band)
        assertEquals(2140.0, umtsB1.downlinkMhz, 0.01)

        val lteB3 = RadioChannelDecoder.decode("LTE", 1300)!!
        assertEquals("B3", lteB3.band)
        assertEquals(1815.0, lteB3.downlinkMhz, 0.01)

        val lteB20 = RadioChannelDecoder.decode("LTE", 6300)!!
        assertEquals("B20", lteB20.band)
        assertEquals(806.0, lteB20.downlinkMhz, 0.01)

        val lteB71 = RadioChannelDecoder.decode("LTE", 68686)!!
        assertEquals("B71", lteB71.band)
        assertEquals(627.0, lteB71.downlinkMhz, 0.01)

        val nr78 = RadioChannelDecoder.decode("NR (5G)", 636666, ItuRegion.REGION_1)!!
        assertEquals("n78", nr78.band)
        assertEquals(3549.99, nr78.downlinkMhz, 0.02)

        val nr77Us = RadioChannelDecoder.decode("NR (5G)", 650000, ItuRegion.REGION_2)!!
        assertEquals("n77", nr77Us.band)
        assertEquals(3750.0, nr77Us.downlinkMhz, 0.02)
    }

    @Test
    fun rejectsMissingAndOutOfRangeChannels() {
        assertNull(RadioChannelDecoder.decode("LTE", null))
        assertNull(RadioChannelDecoder.decode("LTE", -1))
        assertNull(RadioChannelDecoder.decode("LTE", Int.MAX_VALUE))
        assertNull(RadioChannelDecoder.decode("GSM", 900))
        assertNull(RadioChannelDecoder.decode("CDMA", 100))
    }
}
