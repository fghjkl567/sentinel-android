package dev.sentinel.android

data class DecodedChannel(
    val technology: String,
    val channelNumber: Int,
    val band: String,
    val downlinkMhz: Double
)

object RadioChannelDecoder {
    private data class LteBandRange(
        val band: String,
        val fDlLowMhz: Double,
        val nOffsDl: Int,
        val range: IntRange
    )

    private data class NrBandRange(
        val band: String,
        val range: IntRange
    )

    private val lteBands = listOf(
        LteBandRange("B1", 2110.0, 0, 0..599),
        LteBandRange("B2", 1930.0, 600, 600..1199),
        LteBandRange("B3", 1805.0, 1200, 1200..1949),
        LteBandRange("B4", 2110.0, 1950, 1950..2399),
        LteBandRange("B5", 869.0, 2400, 2400..2649),
        LteBandRange("B7", 2620.0, 2750, 2750..3449),
        LteBandRange("B8", 925.0, 3450, 3450..3799),
        LteBandRange("B12", 729.0, 5010, 5010..5179),
        LteBandRange("B13", 746.0, 5180, 5180..5279),
        LteBandRange("B14", 758.0, 5280, 5280..5379),
        LteBandRange("B17", 734.0, 5730, 5730..5849),
        LteBandRange("B18", 860.0, 5850, 5850..5999),
        LteBandRange("B19", 875.0, 6000, 6000..6149),
        LteBandRange("B20", 791.0, 6150, 6150..6449),
        LteBandRange("B25", 1930.0, 8040, 8040..8689),
        LteBandRange("B26", 859.0, 8690, 8690..9039),
        LteBandRange("B28", 758.0, 9210, 9210..9659),
        LteBandRange("B32", 1452.0, 9920, 9920..10359),
        LteBandRange("B38", 2570.0, 37750, 37750..38249),
        LteBandRange("B39", 1880.0, 38250, 38250..38649),
        LteBandRange("B40", 2300.0, 38650, 38650..39649),
        LteBandRange("B41", 2496.0, 39650, 39650..41589),
        LteBandRange("B42", 3400.0, 41590, 41590..43589),
        LteBandRange("B66", 2110.0, 66436, 66436..67335),
        LteBandRange("B71", 617.0, 68586, 68586..68935)
    )

    private val nrBands = listOf(
        NrBandRange("n71", 123400..130400),
        NrBandRange("n28", 151600..160600),
        NrBandRange("n20", 158200..164200),
        NrBandRange("n5", 173800..178800),
        NrBandRange("n8", 185000..192000),
        NrBandRange("n3", 361000..376000),
        NrBandRange("n2", 386000..398000),
        NrBandRange("n25", 386000..399000),
        NrBandRange("n1", 422000..434000),
        NrBandRange("n66", 422000..440000),
        NrBandRange("n40", 460000..480000),
        NrBandRange("n41", 499200..537999),
        NrBandRange("n38", 514000..524000),
        NrBandRange("n7", 524000..538000),
        NrBandRange("n78", 620000..653333),
        NrBandRange("n77", 620000..680000),
        NrBandRange("n79", 693334..733333),
        NrBandRange("n258", 2016667..2070832),
        NrBandRange("n257", 2054166..2104165),
        NrBandRange("n261", 2070833..2084999),
        NrBandRange("n260", 2229166..2279165)
    )

    fun decode(
        technology: String,
        channelNumber: Int?,
        ituRegion: ItuRegion? = null
    ): DecodedChannel? {
        if (channelNumber == null || channelNumber < 0 || channelNumber == Int.MAX_VALUE) return null
        val tech = technology.trim().uppercase()
        return when {
            tech == "GSM" -> decodeGsm(channelNumber, ituRegion)
            tech == "WCDMA" || tech == "UMTS" -> decodeWcdma(channelNumber)
            tech == "LTE" -> decodeLte(channelNumber)
            tech.startsWith("NR") || tech.contains("5G") -> decodeNr(channelNumber, ituRegion)
            else -> null
        }
    }

    private fun decodeGsm(arfcn: Int, ituRegion: ItuRegion?): DecodedChannel? = when (arfcn) {
        in 1..124 -> DecodedChannel("GSM", arfcn, "GSM-900", 935.0 + 0.2 * arfcn)
        0 -> DecodedChannel("GSM", arfcn, "E-GSM-900", 935.0)
        in 975..1023 -> DecodedChannel("GSM", arfcn, "E-GSM-900", 935.0 + 0.2 * (arfcn - 1024))
        in 128..251 -> DecodedChannel("GSM", arfcn, "GSM-850", 869.2 + 0.2 * (arfcn - 128))
        in 512..885 -> if (ituRegion == ItuRegion.REGION_2 && arfcn <= 810) {
            DecodedChannel("GSM", arfcn, "PCS-1900", 1930.2 + 0.2 * (arfcn - 512))
        } else {
            DecodedChannel("GSM", arfcn, "DCS-1800", 1805.2 + 0.2 * (arfcn - 512))
        }
        else -> null
    }

    private fun decodeWcdma(uarfcn: Int): DecodedChannel? = when (uarfcn) {
        in 10562..10838 -> DecodedChannel("WCDMA", uarfcn, "B1", 0.2 * uarfcn)
        in 9662..9938 -> DecodedChannel("WCDMA", uarfcn, "B2", 0.2 * uarfcn)
        in 1537..1738 -> DecodedChannel("WCDMA", uarfcn, "B4", 1805.0 + 0.2 * uarfcn)
        in 4357..4458 -> DecodedChannel("WCDMA", uarfcn, "B5", 0.2 * uarfcn)
        in 2937..3088 -> DecodedChannel("WCDMA", uarfcn, "B8", 340.0 + 0.2 * uarfcn)
        else -> null
    }

    private fun decodeLte(earfcn: Int): DecodedChannel? {
        val match = lteBands.firstOrNull { earfcn in it.range } ?: return null
        return DecodedChannel("LTE", earfcn, match.band, match.fDlLowMhz + 0.1 * (earfcn - match.nOffsDl))
    }

    private fun decodeNr(nrarfcn: Int, ituRegion: ItuRegion?): DecodedChannel? {
        val freqMhz = when (nrarfcn) {
            in 0..599_999 -> 0.005 * nrarfcn
            in 600_000..2_016_666 -> 3000.0 + 0.015 * (nrarfcn - 600_000)
            in 2_016_667..3_279_165 -> 24250.08 + 0.06 * (nrarfcn - 2_016_667)
            else -> return null
        }
        val candidates = nrBands.filter { nrarfcn in it.range }
        val band = when {
            candidates.isEmpty() -> "NR"
            ituRegion == ItuRegion.REGION_2 && candidates.any { it.band == "n66" } -> "n66"
            ituRegion == ItuRegion.REGION_2 && candidates.any { it.band == "n25" } && candidates.none { it.band == "n2" } -> "n25"
            ituRegion == ItuRegion.REGION_2 && candidates.any { it.band == "n77" } -> "n77"
            ituRegion == ItuRegion.REGION_1 && candidates.any { it.band == "n20" } && nrarfcn >= 158200 -> "n20"
            else -> candidates.first().band
        }
        return DecodedChannel("NR (5G)", nrarfcn, band, freqMhz)
    }
}
