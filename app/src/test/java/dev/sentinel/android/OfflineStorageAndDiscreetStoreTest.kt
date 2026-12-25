package dev.sentinel.android

import android.app.Notification
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.sentinel.android.cell.CachedCellTowerRecord
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellRepository
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineStorageAndDiscreetStoreTest {

    @Test
    fun offlineMapTileStoreHonorsDiskCacheTtlAndSizeCap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var now = 1_000_000L
        val store = OfflineMapTileStore(context, clockMs = { now })
        store.clearAll()

        val tile1 = ByteArray(2_048) { 1 }
        val tile2 = ByteArray(2_048) { 2 }
        store.writeDiskTile("osm", 14, 100, 200, tile1, maxBytes = 3_000L)
        assertArrayEquals(tile1, store.readDiskTile("osm", 14, 100, 200, ttlMs = 60_000L))

        // Writing tile2 exceeds 3,000 byte cap -> evicts older tile1
        now += 5_000L
        store.writeDiskTile("osm", 14, 101, 200, tile2, maxBytes = 3_000L)
        assertNull(store.readDiskTile("osm", 14, 100, 200, ttlMs = 60_000L))
        assertArrayEquals(tile2, store.readDiskTile("osm", 14, 101, 200, ttlMs = 60_000L))

        // TTL expiry removes stale tile
        now += 120_000L
        assertNull(store.readDiskTile("osm", 14, 101, 200, ttlMs = 60_000L))

        store.clearAll()
        assertEquals(0, store.computeStats().mapTileCount)
    }

    @Test
    fun offlineConfigAndDiscreetStorePersistAndResetCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val offlineStore = OfflineStorageConfigStore(context)
        val updated = OfflineStorageConfig(
            mapDiskCacheEnabled = true,
            mapCacheMaxMb = 250,
            mapCacheTtlDays = null,
            persistOpenCellIdToRoom = true,
            positioningFallback = PositioningFallbackConfig(
                preferGps = false,
                allowOsNetworkFallback = false,
                allowOfflineCellTriangulation = true
            )
        )
        offlineStore.save(updated)
        val loaded = offlineStore.load()
        assertEquals(250, loaded.mapCacheMaxMb)
        assertNull(loaded.mapCacheTtlDays)
        assertFalse(loaded.positioningFallback.preferGps)
        assertTrue(loaded.positioningFallback.allowOfflineCellTriangulation)

        val discreetStore = DiscreetModeStore(context)
        discreetStore.save(
            DiscreetModeConfig(
                enabled = true,
                notificationPreset = DiscreetNotificationPreset.NOTES_REMINDER,
                lockscreenVisibility = LockscreenNotificationVisibility.SECRET,
                launcherAlias = DiscreetLauncherAlias.NOTES
            )
        )
        val loadedDiscreet = discreetStore.load()
        assertTrue(loadedDiscreet.enabled)
        assertEquals(DiscreetNotificationPreset.NOTES_REMINDER, loadedDiscreet.notificationPreset)
        assertEquals(Notification.VISIBILITY_SECRET, DiscreetModeStore.androidNotificationVisibility(loadedDiscreet.lockscreenVisibility))

        discreetStore.resetDefaults()
        assertFalse(discreetStore.load().enabled)
    }

    @Test
    fun cellularViewModelPersistsOpenCellIdToRoomAndTriangulatesWithoutGps() = runBlocking {
        val importedRecords = mutableListOf<CachedCellTowerRecord>()
        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult = when (tower.cid) {
                1L -> CellVerificationResult.Verified(tower, 52.5200, 13.4000, 300, CellVerificationSource.LOCAL_ROOM_CACHE)
                2L -> CellVerificationResult.Verified(tower, 52.5300, 13.4000, 300, CellVerificationSource.BEACON_DB)
                else -> CellVerificationResult.UnknownSuspicious(tower, "miss")
            }

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) {
                importedRecords += towers
            }
        }

        val cells = listOf(
            CellularDiagnostics.CellObservation("LTE", true, "262/01 CID=1", -72, 1L, "262", "01", 10L, 1L, "LTE", 2L),
            CellularDiagnostics.CellObservation("LTE", false, "262/01 CID=2", -78, 1L, "262", "01", 10L, 2L, "LTE", 2L),
            CellularDiagnostics.CellObservation("LTE", false, "262/01 CID=3", -75, 1L, "262", "01", 10L, 3L, "LTE", 2L)
        )

        val vm = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", cells) },
            lookupCell = { _, obs ->
                if (obs.cellId == 3L) {
                    OpenCellIdLookup.Result(52.5250, 13.4150, 350, 5, "LTE", "OpenCellID hit", false)
                } else {
                    OpenCellIdLookup.Result(null, null, null, null, null, "miss", false, notFoundInDatabase = true)
                }
            },
            clearLookupCache = {},
            hybridRepository = repo,
            persistApiKeys = true,
            loadSavedApiKeys = { StoredApiKeys(openCellIdKey = "ocid-key") },
            loadAutoVerifyPolicy = { dev.sentinel.android.cell.CellAutoVerifyConfig.Defaults.copy(minProviderIntervalMs = 0L) },
            shouldPersistOpenCellIdOffline = { true }
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        vm.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Tower #3 resolved via OpenCellID was persisted offline into Room!
        assertTrue(importedRecords.any { it.cid == 3L && it.source == "OPEN_CELL_ID" })

        // GPS-free offline triangulation uses all 3 resolved towers!
        val fix = vm.estimateTriangulatedPositionOffline()
        assertNotNull(fix)
        assertEquals(FallbackLocationMethod.CELL_TRILATERATION_3PLUS, fix!!.method)
        assertEquals(3, fix.towersUsed)
    }
}
