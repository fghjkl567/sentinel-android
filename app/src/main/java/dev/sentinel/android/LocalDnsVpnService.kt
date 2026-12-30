package dev.sentinel.android

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object NetworkMetadataBus {
    private val lock = Any()
    private val log = NetworkMetadataLog()
    private val entriesState = MutableStateFlow<List<NetworkMetadataEntry>>(emptyList())
    private val activeState = MutableStateFlow(false)

    val entries: StateFlow<List<NetworkMetadataEntry>> = entriesState.asStateFlow()
    val vpnActive: StateFlow<Boolean> = activeState.asStateFlow()

    fun setVpnActive(active: Boolean) {
        activeState.value = active
    }

    fun updateMaxEntries(maxEntries: Int?) {
        synchronized(lock) {
            log.updateMaxEntries(maxEntries)
            entriesState.value = log.snapshot()
        }
    }

    fun record(entry: NetworkMetadataEntry) {
        synchronized(lock) {
            log.record(entry)
            entriesState.value = log.snapshot()
        }
    }

    fun clear() {
        synchronized(lock) {
            log.clear()
            entriesState.value = emptyList()
        }
    }
}

/**
 * Strictly opt-in DNS-only local VPN metadata inspector.
 * Routes only a dedicated virtual DNS IP (198.18.0.53/32) through TUN and forwards queries via
 * protect(DatagramSocket) so normal TCP/HTTPS/voice traffic is never broken.
 */
internal class LocalDnsVpnService : VpnService() {
    @Volatile
    private var running = false
    private val tunWriteLock = Any()
    private var tunInterface: ParcelFileDescriptor? = null
    private var workerThread: Thread? = null
    private var forwardExecutor: ExecutorService? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (BuildConfig.OFFLINE_ONLY || intent?.action == ACTION_STOP) {
            stopInspector()
            stopSelf()
            return START_NOT_STICKY
        }
        val upstream = intent?.getStringExtra(EXTRA_UPSTREAM_DNS)?.takeIf { it.isNotBlank() } ?: DEFAULT_UPSTREAM_DNS
        startInspector(upstream)
        return START_NOT_STICKY
    }

    private fun startInspector(upstreamDns: String) {
        if (running) return
        val builder = Builder()
            .setSession("Sentinel Local DNS Inspector")
            .addAddress(VIRTUAL_CLIENT_IP, 30)
            .addRoute(VIRTUAL_DNS_IP, 32)
            .addDnsServer(VIRTUAL_DNS_IP)
            .setMtu(1500)
        val tun = runCatching { builder.establish() }.getOrNull() ?: return
        val executor = Executors.newFixedThreadPool(DNS_FORWARD_THREADS) { runnable ->
            Thread(runnable, "sentinel-dns-fwd").apply { isDaemon = true }
        }
        tunInterface = tun
        forwardExecutor = executor
        running = true
        NetworkMetadataBus.setVpnActive(true)

        workerThread = Thread({
            val input = FileInputStream(tun.fileDescriptor)
            val output = FileOutputStream(tun.fileDescriptor)
            val packetBuf = ByteArray(2048)
            val upstreamAddr = runCatching { InetAddress.getByName(upstreamDns) }.getOrNull()
                ?: runCatching { InetAddress.getByName(DEFAULT_UPSTREAM_DNS) }.getOrNull()
            try {
                if (upstreamAddr == null) return@Thread
                while (running && !Thread.currentThread().isInterrupted) {
                    val read = input.read(packetBuf)
                    if (read <= 0) continue
                    val parsed = PacketHeaderParser.parseIpv4Packet(packetBuf, read, System.currentTimeMillis())
                    if (parsed != null) {
                        NetworkMetadataBus.record(parsed)
                    }
                    val req = extractUdpDnsRequest(packetBuf, read) ?: continue
                    try {
                        executor.execute {
                            if (!running) return@execute
                            forwardUdpDnsRequest(
                                request = req,
                                exchange = { payload -> exchangeWithUpstream(payload, upstreamAddr) },
                                writeReply = { replyPacket ->
                                    synchronized(tunWriteLock) {
                                        if (running) {
                                            output.write(replyPacket)
                                        }
                                    }
                                }
                            )
                        }
                    } catch (_: RejectedExecutionException) {
                        // Executor shutting down during stopInspector().
                    }
                }
            } catch (_: Exception) {
                // Clean exit when TUN closes or thread stops.
            } finally {
                running = false
                NetworkMetadataBus.setVpnActive(false)
                executor.shutdownNow()
                runCatching { input.close() }
                runCatching { output.close() }
                runCatching { tun.close() }
                if (tunInterface === tun) {
                    tunInterface = null
                }
                if (forwardExecutor === executor) {
                    forwardExecutor = null
                }
                stopSelf()
            }
        }, "sentinel-dns-vpn").apply { start() }
    }

    private fun exchangeWithUpstream(payload: ByteArray, upstream: InetAddress): ByteArray? {
        return DatagramSocket().use { sock ->
            if (!protect(sock)) return null
            sock.soTimeout = DNS_SOCKET_TIMEOUT_MS
            val req = DatagramPacket(payload, payload.size, upstream, 53)
            sock.send(req)
            val respBuf = ByteArray(1500)
            val respPkt = DatagramPacket(respBuf, respBuf.size)
            sock.receive(respPkt)
            if (respPkt.length <= 0) null else respBuf.copyOf(respPkt.length)
        }
    }

    private fun stopInspector() {
        running = false
        NetworkMetadataBus.setVpnActive(false)
        forwardExecutor?.shutdownNow()
        forwardExecutor = null
        workerThread?.interrupt()
        workerThread = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    override fun onRevoke() {
        stopInspector()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopInspector()
        super.onDestroy()
    }

    internal data class UdpDnsRequest(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray
    )

    companion object {
        const val ACTION_STOP = "dev.sentinel.android.STOP_LOCAL_DNS_VPN"
        const val EXTRA_UPSTREAM_DNS = "upstream_dns"
        private const val VIRTUAL_CLIENT_IP = "198.18.0.1"
        private const val VIRTUAL_DNS_IP = "198.18.0.53"
        private const val DEFAULT_UPSTREAM_DNS = "9.9.9.9"
        private const val DNS_FORWARD_THREADS = 4
        private const val DNS_SOCKET_TIMEOUT_MS = 3_000

        internal fun extractUdpDnsRequest(packet: ByteArray, length: Int): UdpDnsRequest? {
            if (length < 28 || length > packet.size) return null
            val version = (packet[0].toInt() ushr 4) and 0x0F
            if (version != 4) return null
            val ihl = (packet[0].toInt() and 0x0F) * 4
            if (ihl < 20 || length < ihl + 8) return null
            val proto = packet[9].toInt() and 0xFF
            if (proto != 17) return null
            val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
            val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
            if (dstPort != 53) return null
            val payloadOffset = ihl + 8
            val payloadLen = length - payloadOffset
            if (payloadLen <= 0) return null
            return UdpDnsRequest(
                srcIp = packet.copyOfRange(12, 16),
                dstIp = packet.copyOfRange(16, 20),
                srcPort = srcPort,
                dstPort = dstPort,
                payload = packet.copyOfRange(payloadOffset, length)
            )
        }

        internal fun forwardUdpDnsRequest(
            request: UdpDnsRequest,
            exchange: (ByteArray) -> ByteArray?,
            writeReply: (ByteArray) -> Unit
        ): Boolean {
            val response = runCatching { exchange(request.payload) }.getOrNull() ?: return false
            if (response.isEmpty()) return false
            val replyPacket = buildIpv4UdpReply(
                srcIp = request.dstIp,
                dstIp = request.srcIp,
                srcPort = request.dstPort,
                dstPort = request.srcPort,
                payload = response
            )
            return runCatching {
                writeReply(replyPacket)
                true
            }.getOrDefault(false)
        }

        internal fun buildIpv4UdpReply(
            srcIp: ByteArray,
            dstIp: ByteArray,
            srcPort: Int,
            dstPort: Int,
            payload: ByteArray
        ): ByteArray {
            val udpLen = 8 + payload.size
            val totalLen = 20 + udpLen
            val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)
            buf.put(0x45.toByte())
            buf.put(0x00.toByte())
            buf.putShort(totalLen.toShort())
            buf.putShort(0)
            buf.putShort(0x4000.toShort())
            buf.put(64.toByte())
            buf.put(17.toByte())
            buf.putShort(0) // checksum computed below
            buf.put(srcIp)
            buf.put(dstIp)
            buf.putShort(srcPort.toShort())
            buf.putShort(dstPort.toShort())
            buf.putShort(udpLen.toShort())
            buf.putShort(0) // optional UDP checksum = 0 for IPv4
            buf.put(payload)
            val bytes = buf.array()
            val ipChecksum = ipv4HeaderChecksum(bytes, 20)
            bytes[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
            bytes[11] = (ipChecksum and 0xFF).toByte()
            return bytes
        }

        internal fun ipv4HeaderChecksum(header: ByteArray, length: Int): Int {
            var sum = 0
            var i = 0
            while (i < length) {
                val word = ((header[i].toInt() and 0xFF) shl 8) or (header[i + 1].toInt() and 0xFF)
                sum += word
                if ((sum and 0xFFFF0000.toInt()) != 0) {
                    sum = (sum and 0xFFFF) + 1
                }
                i += 2
            }
            return sum.inv() and 0xFFFF
        }
    }
}
