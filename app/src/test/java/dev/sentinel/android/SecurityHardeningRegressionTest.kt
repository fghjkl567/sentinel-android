package dev.sentinel.android

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityHardeningRegressionTest {
    private lateinit var context: Context
    private lateinit var keys: SoftwareKeys

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keys = SoftwareKeys()
    }

    @Test
    fun localDnsVpnExtractsValidIpv4UdpDnsAndIgnoresMalformedOrNonDnsPackets() {
        val dnsPayload = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01)
        val packet = buildIpv4UdpPacket(
            srcIp = byteArrayOf(198.toByte(), 18, 0, 1),
            dstIp = byteArrayOf(198.toByte(), 18, 0, 53),
            srcPort = 54321,
            dstPort = 53,
            payload = dnsPayload
        )
        val req = LocalDnsVpnService.extractUdpDnsRequest(packet, packet.size)
        assertNotNull(req)
        assertEquals(54321, req!!.srcPort)
        assertEquals(53, req.dstPort)
        assertArrayEquals(dnsPayload, req.payload)

        // Non-53 port ignored
        val nonDns = buildIpv4UdpPacket(
            srcIp = byteArrayOf(198.toByte(), 18, 0, 1),
            dstIp = byteArrayOf(198.toByte(), 18, 0, 53),
            srcPort = 54321,
            dstPort = 443,
            payload = dnsPayload
        )
        assertNull(LocalDnsVpnService.extractUdpDnsRequest(nonDns, nonDns.size))

        // TCP (proto=6) ignored
        val tcpPacket = packet.copyOf().apply { this[9] = 6 }
        assertNull(LocalDnsVpnService.extractUdpDnsRequest(tcpPacket, tcpPacket.size))

        // Truncated packet ignored
        assertNull(LocalDnsVpnService.extractUdpDnsRequest(packet, 20))
    }

    @Test
    fun localDnsVpnBuildsChecksumValidReplyAndSurvivesUpstreamTimeout() {
        val queryPayload = byteArrayOf(0x12, 0x34, 0x01, 0x00)
        val responsePayload = byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0x00, 0x01)
        val req = LocalDnsVpnService.UdpDnsRequest(
            srcIp = byteArrayOf(198.toByte(), 18, 0, 1),
            dstIp = byteArrayOf(198.toByte(), 18, 0, 53),
            srcPort = 49152,
            dstPort = 53,
            payload = queryPayload
        )

        // Upstream timeout must NOT throw and must return false cleanly
        var writtenCount = 0
        val timeoutOk = LocalDnsVpnService.forwardUdpDnsRequest(
            request = req,
            exchange = { throw SocketTimeoutException("simulated upstream timeout") },
            writeReply = { writtenCount++ }
        )
        assertFalse(timeoutOk)
        assertEquals(0, writtenCount)

        // Valid upstream reply builds swapped IPv4/UDP packet with valid IP header checksum
        var replyBytes: ByteArray? = null
        val ok = LocalDnsVpnService.forwardUdpDnsRequest(
            request = req,
            exchange = { responsePayload },
            writeReply = { replyBytes = it }
        )
        assertTrue(ok)
        val reply = requireNotNull(replyBytes)
        assertEquals(20 + 8 + responsePayload.size, reply.size)
        // Verifying IPv4 header checksum over header including checksum field yields 0
        assertEquals(0, LocalDnsVpnService.ipv4HeaderChecksum(reply, 20))
        assertArrayEquals(req.dstIp, reply.copyOfRange(12, 16))
        assertArrayEquals(req.srcIp, reply.copyOfRange(16, 20))
        val replySrcPort = ((reply[20].toInt() and 0xFF) shl 8) or (reply[21].toInt() and 0xFF)
        val replyDstPort = ((reply[22].toInt() and 0xFF) shl 8) or (reply[23].toInt() and 0xFF)
        assertEquals(53, replySrcPort)
        assertEquals(49152, replyDstPort)
        assertArrayEquals(responsePayload, reply.copyOfRange(28, reply.size))
    }

    @Test
    fun mapTileLoaderRejectsNonHttpsUrlsAndAcceptsOfficialTileSources() {
        for (source in MapTileSource.entries) {
            val url = source.tileUrl(13, 4096, 2720)
            if (url != null) {
                assertTrue("Expected official source $source to pass allow check", MapTileLoader.isAllowedTileUrl(url))
            }
        }
        assertFalse(MapTileLoader.isAllowedTileUrl("http://tile.openstreetmap.org/13/1/1.png"))
        assertFalse(MapTileLoader.isAllowedTileUrl("file:///etc/passwd"))
        assertFalse(MapTileLoader.isAllowedTileUrl("javascript:alert(1)"))
        assertFalse(MapTileLoader.isAllowedTileUrl("https://"))
        assertFalse(MapTileLoader.isAllowedTileUrl("not-a-url"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun asyncApiKeyStoreCoalescesDebouncedWritesAndSeparatesRamClearFromDisk() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val rawStore = EncryptedApiKeyStore(context, keys)
        val asyncStore = AsyncApiKeyStore(rawStore, this, dispatcher)

        // Rapid keystrokes update RAM immediately and coalesce to one encrypted write after debounce
        asyncStore.updateDebounced(delayMs = 300L) { it.copy(openCellIdKey = "a") }
        asyncStore.updateDebounced(delayMs = 300L) { it.copy(openCellIdKey = "ab") }
        asyncStore.updateDebounced(delayMs = 300L) { it.copy(openCellIdKey = "abc-token") }
        assertEquals("abc-token", asyncStore.loadCached().openCellIdKey)
        assertEquals("", rawStore.load().openCellIdKey)

        advanceTimeBy(350L)
        advanceUntilIdle()
        assertEquals("abc-token", rawStore.load().openCellIdKey)
        assertEquals(ApiKeyLoadStatus.LOADED, asyncStore.status.value)

        // Clearing RAM cache on lock keeps disk ciphertext intact for next unlock
        asyncStore.clearRamCacheOnly()
        assertEquals("", asyncStore.loadCached().openCellIdKey)
        val reloaded = asyncStore.refreshFromDisk()
        assertEquals(ApiKeyLoadStatus.LOADED, reloaded.status)
        assertEquals("abc-token", asyncStore.loadCached().openCellIdKey)

        // clearAsync wipes both RAM and disk
        asyncStore.clearAsync()
        advanceUntilIdle()
        assertEquals("", asyncStore.loadCached().openCellIdKey)
        assertEquals("", rawStore.load().openCellIdKey)
        assertEquals(ApiKeyLoadStatus.EMPTY, asyncStore.status.value)
    }

    @Test
    fun emergencyContactNotifierCoversAllDeliveryAndConfigStates() {
        var online = true
        var shouldDispatch = true
        var dispatchedTo: String? = null
        val notifier = EmergencyContactNotifier(
            context = context,
            networkAvailable = { online },
            clockMs = { 123_456L },
            dispatcher = { recipient, _ ->
                dispatchedTo = recipient
                shouldDispatch
            }
        )

        // Disabled by default
        assertEquals(EmergencyDeliveryStatus.DISABLED, notifier.notifyIfEnabled(false).status)

        // Enabled with blank fields -> INVALID_CONFIG
        notifier.saveConfig(enabled = true, recipient = "  ", message = "")
        assertEquals(EmergencyDeliveryStatus.INVALID_CONFIG, notifier.notifyIfEnabled(true).status)

        // Enabled + offline -> OFFLINE_NO_NETWORK
        notifier.saveConfig(enabled = true, recipient = "+10000000001", message = "Help")
        online = false
        assertEquals(EmergencyDeliveryStatus.OFFLINE_NO_NETWORK, notifier.notifyIfEnabled(false).status)
        assertNull(dispatchedTo)

        // Enabled + online + success -> DISPATCHED
        online = true
        val ok = notifier.notifyIfEnabled(false)
        assertEquals(EmergencyDeliveryStatus.DISPATCHED, ok.status)
        assertEquals("+10000000001", dispatchedTo)
        assertEquals(123_456L, notifier.loadConfig().lastAttemptAtMs)

        // Enabled + online + dispatcher failure -> FAILED
        shouldDispatch = false
        assertEquals(EmergencyDeliveryStatus.FAILED, notifier.notifyIfEnabled(true).status)

        // Clear resets config
        assertTrue(notifier.clear())
        assertFalse(notifier.loadConfig().enabled)
    }

    @Test
    fun lockSessionOpenVerifiedPrimarySessionEnforcesPinForPinBoundJournalAndScrubsPin() = runTest {
        val lock = AppLockStore(context, keys)
        assertTrue(lock.configure("123456".toCharArray()))
        val base = EventLogger(context, keys)
        base.append("AUDIT", "before-pin-bind")

        // 1. Non-PIN-bound journal succeeds and scrubs pin
        val session1 = LockSession()
        val pin1 = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.Success, session1.openVerifiedPrimarySession(pin1, base))
        assertTrue(pin1.all { it == '\u0000' })
        session1.invalidate()

        // 2. PIN-bound journal still fails closed on wrong PIN and opens on right PIN
        base.enrollPinJournal("123456".toCharArray()).close()
        assertTrue(base.requiresPin())

        val sessionWrong = LockSession()
        val wrongPin = "999999".toCharArray()
        assertEquals(AppLockStore.VerifyResult.StorageError, sessionWrong.openVerifiedPrimarySession(wrongPin, base))
        assertTrue(wrongPin.all { it == '\u0000' })

        val sessionRight = LockSession()
        val rightPin = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.Success, sessionRight.openVerifiedPrimarySession(rightPin, base))
        assertTrue(rightPin.all { it == '\u0000' })
        assertEquals(1, sessionRight.logger(base).snapshot().size)
        sessionRight.invalidate()
    }

    @Test
    fun fanOutOverlappingPinPositionsSeparatesMultipleCoLocatedFakeBaseStations() {
        val anchor = Offset(200f, 150f)
        val pins = listOf(
            MapPin("bl_1", 55.75, 37.61, 150, MapPinKind.CELL_OBSERVATION, "Fake 1 [ЧС]", 1L, towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS) to anchor,
            MapPin("bl_2", 55.75, 37.61, 150, MapPinKind.CELL_OBSERVATION, "Fake 2 [ЧС]", 2L, towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS) to anchor,
            MapPin("bl_3", 55.75, 37.61, 150, MapPinKind.CELL_OBSERVATION, "Fake 3 [ЧС]", 3L, towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS) to anchor
        )
        val fanned = fanOutOverlappingPinPositions(pins)
        assertEquals(3, fanned.size)
        for (i in fanned.indices) {
            for (j in i + 1 until fanned.size) {
                val dx = fanned[i].second.x - fanned[j].second.x
                val dy = fanned[i].second.y - fanned[j].second.y
                val distSq = dx * dx + dy * dy
                assertTrue("Co-located pins $i and $j must be visually separated", distSq >= 14f * 14f)
            }
        }
    }

    @Test
    fun cellTowerDatabaseCreateReturnsSharedSingletonInstance() {
        val first = dev.sentinel.android.cell.data.local.CellTowerDatabase.create(context)
        val second = dev.sentinel.android.cell.data.local.CellTowerDatabase.create(context)
        assertTrue("CellTowerDatabase.create must reuse a single Room instance to avoid SQLite leaks", first === second)
    }

    @Test
    fun cellVerificationPolicyStorePersistsAutoScanIntervalAndHandoverToggle() {
        val store = CellVerificationPolicyStore(context, offlineOnly = false)
        val custom = dev.sentinel.android.cell.CellAutoVerifyConfig.Defaults.copy(
            autoScanNearbyCells = false,
            autoScanIntervalSeconds = 60,
            autoScanOnHandover = false
        )
        store.saveAutoVerify(custom)
        val loaded = store.loadAutoVerify()
        assertFalse(loaded.autoScanNearbyCells)
        assertEquals(60, loaded.autoScanIntervalSeconds)
        assertFalse(loaded.autoScanOnHandover)

        // Clamps out-of-bounds values cleanly
        store.saveAutoVerify(custom.copy(autoScanNearbyCells = true, autoScanIntervalSeconds = 5, autoScanOnHandover = true))
        val clamped = store.loadAutoVerify()
        assertTrue(clamped.autoScanNearbyCells)
        assertEquals(10, clamped.autoScanIntervalSeconds)
        assertTrue(clamped.autoScanOnHandover)
    }

    private fun buildIpv4UdpPacket(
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
        buf.putShort(0)
        buf.put(srcIp)
        buf.put(dstIp)
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0)
        buf.put(payload)
        return buf.array()
    }
}
