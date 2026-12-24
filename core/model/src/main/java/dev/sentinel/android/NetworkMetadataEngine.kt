package dev.sentinel.android

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class NetworkTransportProtocol {
    DNS_UDP,
    UDP,
    TCP,
    OTHER
}

data class NetworkMetadataEntry(
    val timestampMs: Long,
    val protocol: NetworkTransportProtocol,
    val destinationPort: Int,
    val dnsQueryName: String? = null,
    val dnsRecordType: String? = null,
    val byteLength: Int
)

object PacketHeaderParser {
    private const val IPV4_PROTO_TCP = 6
    private const val IPV4_PROTO_UDP = 17
    private const val DNS_PORT = 53

    fun parseIpv4Packet(packet: ByteArray, length: Int, timestampMs: Long): NetworkMetadataEntry? {
        if (length < 20 || length > packet.size) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl) return null
        val proto = packet[9].toInt() and 0xFF
        val totalLen = (((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF))
            .coerceIn(ihl, length)

        return when (proto) {
            IPV4_PROTO_TCP -> {
                if (totalLen < ihl + 4) return null
                val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
                NetworkMetadataEntry(
                    timestampMs = timestampMs,
                    protocol = NetworkTransportProtocol.TCP,
                    destinationPort = dstPort,
                    byteLength = totalLen
                )
            }
            IPV4_PROTO_UDP -> {
                if (totalLen < ihl + 8) return null
                val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
                val dnsOffset = ihl + 8
                val dnsParsed = if (dstPort == DNS_PORT && totalLen >= dnsOffset + 12) {
                    parseDnsQuestion(packet, dnsOffset, totalLen)
                } else null
                NetworkMetadataEntry(
                    timestampMs = timestampMs,
                    protocol = if (dnsParsed != null) NetworkTransportProtocol.DNS_UDP else NetworkTransportProtocol.UDP,
                    destinationPort = dstPort,
                    dnsQueryName = dnsParsed?.first,
                    dnsRecordType = dnsParsed?.second,
                    byteLength = totalLen
                )
            }
            else -> NetworkMetadataEntry(
                timestampMs = timestampMs,
                protocol = NetworkTransportProtocol.OTHER,
                destinationPort = 0,
                byteLength = totalLen
            )
        }
    }

    internal fun parseDnsQuestion(packet: ByteArray, dnsStart: Int, limit: Int): Pair<String, String>? {
        val qdCount = ((packet[dnsStart + 4].toInt() and 0xFF) shl 8) or (packet[dnsStart + 5].toInt() and 0xFF)
        if (qdCount <= 0) return null
        var pos = dnsStart + 12
        val labels = mutableListOf<String>()
        var safety = 0
        while (pos < limit && safety < 64) {
            safety++
            val len = packet[pos].toInt() and 0xFF
            if (len == 0) {
                pos++
                break
            }
            // Reject compression pointers in question section or out-of-bounds lengths
            if ((len and 0xC0) != 0 || pos + 1 + len > limit) return null
            val sb = StringBuilder(len)
            for (i in 0 until len) {
                val c = (packet[pos + 1 + i].toInt() and 0xFF).toChar()
                if (c.isLetterOrDigit() || c == '-' || c == '_') sb.append(c.lowercaseChar())
            }
            if (sb.isNotEmpty()) labels += sb.toString()
            pos += 1 + len
        }
        if (labels.isEmpty() || pos + 4 > limit) return null
        val qType = ((packet[pos].toInt() and 0xFF) shl 8) or (packet[pos + 1].toInt() and 0xFF)
        val qTypeName = when (qType) {
            1 -> "A"
            2 -> "NS"
            5 -> "CNAME"
            12 -> "PTR"
            15 -> "MX"
            16 -> "TXT"
            28 -> "AAAA"
            33 -> "SRV"
            65 -> "HTTPS"
            else -> "TYPE$qType"
        }
        return labels.joinToString(".") to qTypeName
    }
}

class NetworkMetadataLog(
    maxEntries: Int? = DEFAULT_MAX_ENTRIES
) {
    private var maxEntriesLimit: Int? = maxEntries?.coerceAtLeast(1)
    private val items = ArrayDeque<NetworkMetadataEntry>()

    val size: Int get() = items.size
    val maxEntries: Int? get() = maxEntriesLimit

    fun updateMaxEntries(maxEntries: Int?) {
        maxEntriesLimit = maxEntries?.coerceAtLeast(1)
        val cap = maxEntriesLimit ?: return
        while (items.size > cap) items.removeFirst()
    }

    fun record(entry: NetworkMetadataEntry) {
        items.addLast(entry)
        val cap = maxEntriesLimit
        if (cap != null) {
            while (items.size > cap) items.removeFirst()
        }
    }

    fun snapshot(): List<NetworkMetadataEntry> = items.toList()

    fun uniqueDomainsCount(): Int = items.mapNotNull { it.dnsQueryName }.toSet().size

    fun clear() {
        items.clear()
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 500
        val CAP_OPTIONS: List<Int?> = listOf(100, 500, 2_000, null)
    }
}

object NetworkMetadataExporter {
    private const val PCAP_MAGIC_LE = 0xA1B2C3D4.toInt()
    private const val LINKTYPE_RAW = 101

    fun toRedactedJson(
        entries: List<NetworkMetadataEntry>,
        activeTransport: String,
        dnsServers: List<String>,
        privateDnsMode: String,
        generatedAtIso: String
    ): String = buildString {
        appendLine("{")
        appendLine("  \"schema\": \"sentinel-network-metadata-v1\",")
        appendLine("  \"generatedAtUtc\": \"$generatedAtIso\",")
        appendLine("  \"activeTransport\": \"${escapeJson(activeTransport)}\",")
        appendLine("  \"privateDns\": \"${escapeJson(privateDnsMode)}\",")
        appendLine("  \"dnsServers\": [${dnsServers.joinToString(", ") { "\"${escapeJson(it)}\"" }}],")
        appendLine("  \"disclaimer\": \"Metadata headers only. No payloads or subscriber attribution claims.\",")
        appendLine("  \"entries\": [")
        entries.forEachIndexed { idx, e ->
            val comma = if (idx < entries.lastIndex) "," else ""
            val qName = e.dnsQueryName?.let { "\"${escapeJson(it)}\"" } ?: "null"
            val qType = e.dnsRecordType?.let { "\"${escapeJson(it)}\"" } ?: "null"
            appendLine(
                "    {\"timestampMs\": ${e.timestampMs}, \"protocol\": \"${e.protocol.name}\", \"dstPort\": ${e.destinationPort}, \"dnsQuery\": $qName, \"dnsType\": $qType, \"bytes\": ${e.byteLength}}$comma"
            )
        }
        appendLine("  ]")
        appendLine("}")
    }

    /**
     * Generates a valid libpcap v2.4 (LINKTYPE_RAW IPv4) binary containing redacted RFC 5737
     * documentation IP headers and DNS question headers only (zero user payloads).
     */
    fun toRedactedPcap(entries: List<NetworkMetadataEntry>): ByteArray {
        val out = ByteArrayOutputStream()
        // Global PCAP header (24 bytes, little-endian)
        val global = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(PCAP_MAGIC_LE)
            putShort(2) // version_major
            putShort(4) // version_minor
            putInt(0) // thiszone
            putInt(0) // sigfigs
            putInt(65_535) // snaplen
            putInt(LINKTYPE_RAW) // network = Raw IP
        }
        out.write(global.array())

        for (entry in entries) {
            val payload = buildSyntheticIpv4Packet(entry)
            val tsSec = (entry.timestampMs / 1000L).toInt()
            val tsUsec = ((entry.timestampMs % 1000L) * 1000L).toInt()
            val recHdr = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(tsSec)
                putInt(tsUsec)
                putInt(payload.size)
                putInt(payload.size)
            }
            out.write(recHdr.array())
            out.write(payload)
        }
        return out.toByteArray()
    }

    private fun buildSyntheticIpv4Packet(entry: NetworkMetadataEntry): ByteArray {
        val dnsPayload = entry.dnsQueryName?.let { encodeMinimalDnsQuery(it) } ?: ByteArray(0)
        val udpLen = 8 + dnsPayload.size
        val totalLen = 20 + udpLen
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)
        // IPv4 header (20 bytes) using RFC 5737 redacted IPs: 192.0.2.1 -> 198.51.100.53
        buf.put(0x45.toByte()) // v4, IHL=5
        buf.put(0x00.toByte())
        buf.putShort(totalLen.toShort())
        buf.putShort(0) // id
        buf.putShort(0) // flags/frag
        buf.put(64.toByte()) // TTL
        buf.put((if (entry.protocol == NetworkTransportProtocol.TCP) 6 else 17).toByte())
        buf.putShort(0) // checksum placeholder
        buf.put(byteArrayOf(192.toByte(), 0, 2, 1))
        buf.put(byteArrayOf(198.toByte(), 51, 100, 53))
        // UDP-like 8-byte header
        buf.putShort(53000.toShort()) // redacted ephemeral src port
        buf.putShort(entry.destinationPort.coerceIn(0, 65_535).toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0)
        buf.put(dnsPayload)
        return buf.array()
    }

    private fun encodeMinimalDnsQuery(domain: String): ByteArray {
        val out = ByteArrayOutputStream()
        // 12-byte DNS header: ID=0, Flags=0x0100 (standard query), QDCOUNT=1
        out.write(byteArrayOf(0, 0, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0))
        for (label in domain.split('.')) {
            val clean = label.take(63).toByteArray(Charsets.US_ASCII)
            if (clean.isEmpty()) continue
            out.write(clean.size)
            out.write(clean)
        }
        out.write(0) // root terminator
        out.write(byteArrayOf(0, 1, 0, 1)) // QTYPE=A, QCLASS=IN
        return out.toByteArray()
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
}
