package dev.sentinel.android.cell

import dev.sentinel.android.cell.data.HybridCellRepository
import dev.sentinel.android.cell.data.local.CellTowerDao
import dev.sentinel.android.cell.data.local.CellTowerEntity
import dev.sentinel.android.cell.data.remote.BeaconDbApi
import dev.sentinel.android.cell.data.remote.BeaconDbLocation
import dev.sentinel.android.cell.data.remote.BeaconDbResponse
import dev.sentinel.android.cell.data.remote.UnwiredLabsApi
import dev.sentinel.android.cell.data.remote.UnwiredLabsResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class HybridCellRepositoryTest {

    private lateinit var dao: CellTowerDao
    private lateinit var beaconDbApi: BeaconDbApi
    private lateinit var unwiredLabsApi: UnwiredLabsApi
    private lateinit var repository: HybridCellRepository

    private val lteTower = CellTower(
        mcc = 262,
        mnc = 1,
        lac = 12345,
        cid = 678901L,
        radioType = CellRadioType.LTE,
        dbm = -82
    )

    private val gsmTower = CellTower(
        mcc = 262,
        mnc = 1,
        lac = 5432,
        cid = 1099L,
        radioType = CellRadioType.GSM,
        dbm = -61
    )

    @Before
    fun setUp() {
        dao = mockk(relaxed = true)
        beaconDbApi = mockk()
        unwiredLabsApi = mockk()
        repository = HybridCellRepository(
            cellTowerDao = dao,
            beaconDbApi = beaconDbApi,
            unwiredLabsApi = unwiredLabsApi,
            clockMs = { 1_700_000_000_000L }
        )
    }

    @Test
    fun localRoomCacheHitReturnsVerifiedWithoutCallingNetwork() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns CellTowerEntity(
            mcc = 262,
            mnc = 1,
            lac = 12345,
            cid = 678901L,
            radioType = "LTE",
            latitude = 52.5200,
            longitude = 13.4050,
            accuracyMeters = 250,
            source = "MLS_ARCHIVE",
            updatedAtMs = 1_699_000_000_000L
        )

        val result = repository.verifyTower(lteTower, unwiredLabsToken = "test-token")

        assertTrue(result is CellVerificationResult.Verified)
        val verified = result as CellVerificationResult.Verified
        assertEquals(CellVerificationSource.LOCAL_ROOM_CACHE, verified.source)
        assertEquals(52.5200, verified.latitude, 0.0001)
        assertEquals(13.4050, verified.longitude, 0.0001)
        assertEquals(250, verified.accuracyMeters)
        coVerify(exactly = 0) { beaconDbApi.geolocate(any(), any()) }
        coVerify(exactly = 0) { unwiredLabsApi.process(any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun localMissFallsBackToBeaconDbAndCachesInRoom() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns null
        coEvery { beaconDbApi.geolocate(any(), any()) } returns Response.success(
            BeaconDbResponse(
                location = BeaconDbLocation(lat = 48.1351, lng = 11.5820),
                accuracy = 420.4
            )
        )
        val cachedSlot = slot<CellTowerEntity>()
        coEvery { dao.upsert(capture(cachedSlot)) } returns Unit

        val result = repository.verifyTower(lteTower, unwiredLabsToken = "test-token")

        assertTrue(result is CellVerificationResult.Verified)
        val verified = result as CellVerificationResult.Verified
        assertEquals(CellVerificationSource.BEACON_DB, verified.source)
        assertEquals(48.1351, verified.latitude, 0.0001)
        assertEquals(11.5820, verified.longitude, 0.0001)
        assertEquals(420, verified.accuracyMeters)

        coVerify(exactly = 1) { beaconDbApi.geolocate(match { !it.considerIp && it.cellTowers.single().cellId == 678901L }, any()) }
        coVerify(exactly = 0) { unwiredLabsApi.process(any()) }
        coVerify(exactly = 1) { dao.upsert(any()) }
        assertEquals(262, cachedSlot.captured.mcc)
        assertEquals(678901L, cachedSlot.captured.cid)
        assertEquals("BEACON_DB", cachedSlot.captured.source)
        assertEquals(1_700_000_000_000L, cachedSlot.captured.updatedAtMs)
    }

    @Test
    fun beaconDbMissFallsBackToUnwiredLabsAndCachesInRoom() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns null
        coEvery { beaconDbApi.geolocate(any(), any()) } returns Response.error(
            404,
            """{"error":{"code":404}}""".toResponseBody("application/json".toMediaType())
        )
        coEvery { unwiredLabsApi.process(any()) } returns Response.success(
            UnwiredLabsResponse(
                status = "ok",
                lat = 25.2048,
                lon = 55.2708,
                accuracy = 310
            )
        )
        val cachedSlot = slot<CellTowerEntity>()
        coEvery { dao.upsert(capture(cachedSlot)) } returns Unit

        val result = repository.verifyTower(lteTower, unwiredLabsToken = "ul-key-123")

        assertTrue(result is CellVerificationResult.Verified)
        val verified = result as CellVerificationResult.Verified
        assertEquals(CellVerificationSource.UNWIRED_LABS, verified.source)
        assertEquals(25.2048, verified.latitude, 0.0001)
        assertEquals(55.2708, verified.longitude, 0.0001)
        assertEquals(310, verified.accuracyMeters)

        coVerify(exactly = 1) { beaconDbApi.geolocate(any(), any()) }
        coVerify(exactly = 1) { unwiredLabsApi.process(match { it.token == "ul-key-123" && it.address == 0 && it.cells.single().cid == 678901L }) }
        coVerify(exactly = 1) { dao.upsert(any()) }
        assertEquals("UNWIRED_LABS", cachedSlot.captured.source)
    }

    @Test
    fun missInLocalAndBothProvidersReturnsUnknownSuspiciousWithoutCaching() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns null
        coEvery { beaconDbApi.geolocate(any(), any()) } throws RuntimeException("timeout")
        coEvery { unwiredLabsApi.process(any()) } returns Response.success(
            UnwiredLabsResponse(status = "error", lat = null, lon = null, accuracy = null, message = "No matches found")
        )

        val result = repository.verifyTower(lteTower, unwiredLabsToken = "ul-key-123")

        assertTrue(result is CellVerificationResult.UnknownSuspicious)
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun offlineModeSkipsAllNetworkCallsAndFlagsUnknownTower() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns null

        val result = repository.verifyTower(lteTower, unwiredLabsToken = "ul-key-123", allowNetwork = false)

        assertTrue(result is CellVerificationResult.UnknownSuspicious)
        coVerify(exactly = 0) { beaconDbApi.geolocate(any(), any()) }
        coVerify(exactly = 0) { unwiredLabsApi.process(any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun downgradeFromLteOrNrToGsmEmitsDowngrade2GAlertWithUnderlyingLookup() = runTest {
        coEvery { dao.findTower(262, 1, 5432, 1099L) } returns null
        coEvery { beaconDbApi.geolocate(any(), any()) } returns Response.error(
            404,
            "{}".toResponseBody("application/json".toMediaType())
        )

        val result = repository.verifyTower(
            tower = gsmTower,
            previousRadioType = CellRadioType.LTE,
            unwiredLabsToken = null
        )

        assertTrue(result is CellVerificationResult.Downgrade2GAlert)
        val alert = result as CellVerificationResult.Downgrade2GAlert
        assertEquals(gsmTower, alert.tower)
        assertEquals(CellRadioType.LTE, alert.previousRadioType)
        assertTrue(alert.underlyingResult is CellVerificationResult.UnknownSuspicious)
    }

    @Test
    fun downgradeFrom5gToKnownGsmStillTriggersDowngrade2GAlert() = runTest {
        coEvery { dao.findTower(262, 1, 5432, 1099L) } returns CellTowerEntity(
            mcc = 262,
            mnc = 1,
            lac = 5432,
            cid = 1099L,
            radioType = "GSM",
            latitude = 50.1109,
            longitude = 8.6821,
            accuracyMeters = 600,
            source = "OPENCELLID_DUMP",
            updatedAtMs = 1_699_000_000_000L
        )

        val result = repository.verifyTower(
            tower = gsmTower,
            previousRadioType = CellRadioType.NR
        )

        assertTrue(result is CellVerificationResult.Downgrade2GAlert)
        val alert = result as CellVerificationResult.Downgrade2GAlert
        assertEquals(CellRadioType.NR, alert.previousRadioType)
        assertTrue(alert.underlyingResult is CellVerificationResult.Verified)
        assertEquals(
            CellVerificationSource.LOCAL_ROOM_CACHE,
            (alert.underlyingResult as CellVerificationResult.Verified).source
        )
    }

    @Test
    fun importArchiveDumpBatchesIntoRoomDao() = runTest {
        val records = listOf(
            CachedCellTowerRecord(
                mcc = 310,
                mnc = 410,
                lac = 7033,
                cid = 17811L,
                radioType = CellRadioType.LTE,
                latitude = 37.7749,
                longitude = -122.4194,
                accuracyMeters = 500,
                source = "OPENCELLID_MLS",
                updatedAtMs = 1_700_000_000_000L
            )
        )
        val entitiesSlot = slot<List<CellTowerEntity>>()
        coEvery { dao.upsertAll(capture(entitiesSlot)) } returns Unit

        repository.importArchiveDump(records)

        coVerify(exactly = 1) { dao.upsertAll(any()) }
        assertEquals(1, entitiesSlot.captured.size)
        assertEquals("OPENCELLID_MLS", entitiesSlot.captured.single().source)
        assertEquals(17811L, entitiesSlot.captured.single().cid)
    }

    @Test
    fun rejectsInvalidRemoteCoordinatesWithoutCaching() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns null
        coEvery { beaconDbApi.geolocate(any(), any()) } returns Response.success(
            BeaconDbResponse(
                location = BeaconDbLocation(lat = 95.0, lng = 200.0),
                accuracy = 100.0
            )
        )

        val result = repository.verifyTower(lteTower, unwiredLabsToken = null)

        assertTrue(result is CellVerificationResult.UnknownSuspicious)
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun roomReadFailureFallsBackToBeaconDbAndRoomWriteFailureStillReturnsVerified() = runTest {
        coEvery { dao.findTower(262, 1, 12345, 678901L) } throws RuntimeException("SQLite I/O error")
        coEvery { beaconDbApi.geolocate(any(), any()) } returns Response.success(
            BeaconDbResponse(
                location = BeaconDbLocation(lat = 51.5074, lng = -0.1278),
                accuracy = 280.0
            )
        )
        coEvery { dao.upsert(any()) } throws RuntimeException("Disk full")

        val result = repository.verifyTower(lteTower, unwiredLabsToken = null)

        assertTrue(result is CellVerificationResult.Verified)
        val verified = result as CellVerificationResult.Verified
        assertEquals(CellVerificationSource.BEACON_DB, verified.source)
        assertEquals(51.5074, verified.latitude, 0.0001)
        assertEquals(-0.1278, verified.longitude, 0.0001)
    }

    @Test
    fun emptyArchiveDumpIsNoOpAndNullIslandRemoteCoordinatesRejected() = runTest {
        repository.importArchiveDump(emptyList())
        coVerify(exactly = 0) { dao.upsertAll(any()) }

        coEvery { dao.findTower(262, 1, 12345, 678901L) } returns null
        coEvery { beaconDbApi.geolocate(any(), any()) } returns Response.success(
            BeaconDbResponse(
                location = BeaconDbLocation(lat = 0.0, lng = 0.0),
                accuracy = 500.0
            )
        )

        val result = repository.verifyTower(lteTower, unwiredLabsToken = null)
        assertTrue(result is CellVerificationResult.UnknownSuspicious)
        coVerify(exactly = 0) { dao.upsert(any()) }
    }
}
