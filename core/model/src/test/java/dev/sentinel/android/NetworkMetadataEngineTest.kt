package dev.sentinel.android

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkMetadataEngineTest {

    @Test
    fun parsesIpv4UdpDnsQueryAndExportsValidRedactedJsonAndPcap() {
        val dns = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            3, 'o'.code.toByte(), 'r'.code.toByte(), 'g'.code.toByte(),
            0,
            0x00, 0x1C, // QTYPE = AAAA (28)
            0x00, 0x01  // QCLASS = IN
        )
        val udpLen = 8 + dns.size
        val totalLen = 20 + udpLen
        val pkt = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN).apply {
            put(0x45.toByte())
            put(0x00.toByte())
            putShort(totalLen.toShort())
            putShort(1)
            putShort(0)
            put(64.toByte())
            put(17.toByte()) // UDP
            putShort(0)
            put(byteArrayOf(10, 0, 0, 2))
            put(byteArrayOf(9, 9, 9, 9))
            putShort(51234.toShort())
            putShort(53.toShort())
            putShort(udpLen.toShort())
            putShort(0)
            put(dns)
        }.array()

        val parsed = PacketHeaderParser.parseIpv4Packet(pkt, pkt.size, 1_700_000_000_000L)
        assertNotNull(parsed)
        assertEquals(NetworkTransportProtocol.DNS_UDP, parsed!!.protocol)
        assertEquals(53, parsed.destinationPort)
        assertEquals("example.org", parsed.dnsQueryName)
        assertEquals("AAAA", parsed.dnsRecordType)

        val log = NetworkMetadataLog(maxEntries = 2)
        log.record(parsed)
        log.record(parsed.copy(dnsQueryName = "sentinel.local", timestampMs = 1_700_000_001_000L))
        log.record(parsed.copy(dnsQueryName = "third.test", timestampMs = 1_700_000_002_000L))
        assertEquals(2, log.size)
        assertEquals(2, log.uniqueDomainsCount())

        log.updateMaxEntries(null)
        log.record(parsed.copy(dnsQueryName = "fourth.test", timestampMs = 1_700_000_003_000L))
        assertEquals(3, log.size)

        val json = NetworkMetadataExporter.toRedactedJson(
            entries = log.snapshot(),
            activeTransport = "Wi-Fi",
            dnsServers = listOf("9.9.9.9"),
            privateDnsMode = "Automatic (DoT)",
            generatedAtIso = "2026-12-24T00:00:00Z"
        )
        assertTrue(json.contains("sentinel-network-metadata-v1"))
        assertTrue(json.contains("sentinel.local"))
        assertTrue(json.contains("No payloads"))

        val pcap = NetworkMetadataExporter.toRedactedPcap(log.snapshot())
        assertTrue(pcap.size > 24)
        val hdr = ByteBuffer.wrap(pcap, 0, 24).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xA1B2C3D4.toInt(), hdr.int)
        assertEquals(2, hdr.short.toInt())
        assertEquals(4, hdr.short.toInt())
    }
}
