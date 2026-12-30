package dev.sentinel.android

import android.os.Looper
import dev.sentinel.android.cell.CachedCellTowerRecord
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellRepository
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CellularViewModelTest {

    @Test
    fun refreshCellsUpdatesObservationsFindingsAndIgnoresDuplicateCall() {
        val pending = CompletableDeferred<CellularDiagnostics.Result>()
        val calls = AtomicInteger(0)
        val events = mutableListOf<Pair<String, String>>()
        val gsm = cell(technology = "GSM", cellId = 42L)

        val viewModel = CellularViewModel(
            readCells = {
                calls.incrementAndGet()
                pending.await()
            },
            lookupCell = { _, _ -> error("Unexpected network lookup") },
            clearLookupCache = {}
        )

        viewModel.refreshCells(unlocked = true, isRussian = false) { cat, msg -> events += cat to msg }
        viewModel.refreshCells(unlocked = true, isRussian = false) { cat, msg -> events += cat to msg }
        idleMainLooper()

        assertEquals(1, calls.get())
        assertTrue(viewModel.uiState.value.isReadingCells)
        assertEquals(listOf("CELL"), events.map { it.first })

        pending.complete(CellularDiagnostics.Result("Observations received: 1", listOf(gsm)))
        idleMainLooper()

        val state = viewModel.uiState.value
        assertFalse(state.isReadingCells)
        assertEquals("Observations received: 1", state.cellStatus)
        assertEquals(listOf(gsm), state.snapshot.cells)
        assertTrue(state.findings.any { it.code == "LEGACY_2G" })
        assertEquals(2, events.size)
    }

    @Test
    fun lookupClearsKeyImmediatelyAndAttachesResultToMatchingSnapshot() {
        val lookupPending = CompletableDeferred<OpenCellIdLookup.Result>()
        val serving = cell(technology = "LTE", cellId = 7L)
        var capturedKey: String? = null
        val events = mutableListOf<Pair<String, String>>()

        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(serving)) },
            lookupCell = { key, _ ->
                capturedKey = key
                lookupPending.await()
            },
            clearLookupCache = {}
        )

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        viewModel.onOpenCellIdKeyChanged("secret-token")
        assertEquals("secret-token", viewModel.uiState.value.openCellIdKey)

        viewModel.lookupOpenCellId(unlocked = true, isRussian = false) { cat, msg -> events += cat to msg }
        idleMainLooper()

        assertEquals("", viewModel.uiState.value.openCellIdKey)
        assertTrue(viewModel.uiState.value.isLookingUpOpenCellId)
        assertEquals("secret-token", capturedKey)
        assertEquals(listOf("NETWORK"), events.map { it.first })

        val answer = OpenCellIdLookup.Result(55.75, 37.61, 400, 3, "LTE", "Estimate", false)
        lookupPending.complete(answer)
        idleMainLooper()

        val state = viewModel.uiState.value
        assertFalse(state.isLookingUpOpenCellId)
        assertEquals(answer, state.snapshot.result)
        assertEquals("Estimate", state.openCellIdStatus)
    }

    @Test
    fun lockingCancelsInFlightOperationsClearsStateAndDiscardsLateResults() {
        val readPending = CompletableDeferred<CellularDiagnostics.Result>()
        val lookupPending = CompletableDeferred<OpenCellIdLookup.Result>()
        val cacheClears = AtomicInteger(0)
        val calls = AtomicInteger(0)
        val serving = cell(technology = "LTE", cellId = 10L)

        val viewModel = CellularViewModel(
            readCells = {
                if (calls.incrementAndGet() == 1) CellularDiagnostics.Result("first", listOf(serving))
                else readPending.await()
            },
            lookupCell = { _, _ -> lookupPending.await() },
            clearLookupCache = { cacheClears.incrementAndGet() }
        )

        viewModel.onPermissionGrantChanged(true)
        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        viewModel.onOpenCellIdKeyChanged("api-key")
        viewModel.lookupOpenCellId(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isLookingUpOpenCellId)

        viewModel.onLocked()
        idleMainLooper()

        assertEquals(1, cacheClears.get())
        assertTrue(viewModel.uiState.value.permissionGranted)
        assertTrue(viewModel.uiState.value.snapshot.cells.isEmpty())
        assertNull(viewModel.uiState.value.snapshot.result)
        assertTrue(viewModel.uiState.value.findings.isEmpty())
        assertEquals("", viewModel.uiState.value.openCellIdKey)
        assertFalse(viewModel.uiState.value.isLookingUpOpenCellId)
        assertFalse(viewModel.uiState.value.isReadingCells)

        lookupPending.complete(OpenCellIdLookup.Result(1.0, 2.0, 10, 1, "LTE", "late", false))
        idleMainLooper()
        assertNull(viewModel.uiState.value.snapshot.result)

        // Start a second read and lock before it finishes
        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isReadingCells)

        viewModel.onLocked()
        readPending.complete(CellularDiagnostics.Result("late read", listOf(serving)))
        idleMainLooper()

        assertTrue(viewModel.uiState.value.snapshot.cells.isEmpty())
        assertNull(viewModel.uiState.value.cellStatus)
        assertEquals(2, cacheClears.get())
    }

    @Test
    fun permissionDenialDistinguishesApproximateLocationFromNoPermission() {
        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(cell("LTE", 1L))) },
            lookupCell = { _, _ -> error("Unexpected network lookup") },
            clearLookupCache = {}
        )

        viewModel.onPermissionResult(
            fineGranted = false,
            approximateGranted = true,
            unlocked = true,
            isRussian = false
        ) { _, _ -> }
        assertFalse(viewModel.uiState.value.permissionGranted)
        assertTrue(viewModel.uiState.value.cellStatus!!.contains("approximate location"))

        viewModel.onPermissionResult(
            fineGranted = false,
            approximateGranted = false,
            unlocked = true,
            isRussian = true
        ) { _, _ -> }
        assertTrue(viewModel.uiState.value.cellStatus!!.contains("Разрешение не предоставлено"))

        viewModel.onPermissionResult(
            fineGranted = true,
            approximateGranted = true,
            unlocked = true,
            isRussian = false
        ) { _, _ -> }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.permissionGranted)
        assertEquals(1, viewModel.uiState.value.snapshot.cells.size)
    }

    @Test
    fun lookupWithoutServingCellDoesNotInvokeNetworkAndReportsStatus() {
        val networkCalls = AtomicInteger(0)
        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("empty", emptyList()) },
            lookupCell = { _, _ ->
                networkCalls.incrementAndGet()
                error("Should not be called")
            },
            clearLookupCache = {}
        )

        viewModel.onOpenCellIdKeyChanged("key-123")
        viewModel.lookupOpenCellId(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        assertEquals(0, networkCalls.get())
        assertTrue(viewModel.uiState.value.openCellIdStatus!!.contains("No registered cell"))
        assertFalse(viewModel.uiState.value.isLookingUpOpenCellId)
    }

    @Test
    fun disablingOpenCellIdCancelsLookupClearsCacheAndPreservesLocalCells() {
        val lookupPending = CompletableDeferred<OpenCellIdLookup.Result>()
        val cacheClears = AtomicInteger(0)
        val serving = cell(technology = "LTE", cellId = 55L)

        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("Observations received: 1", listOf(serving)) },
            lookupCell = { _, _ -> lookupPending.await() },
            clearLookupCache = { cacheClears.incrementAndGet() }
        )

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(listOf(serving), viewModel.uiState.value.snapshot.cells)

        viewModel.onOpenCellIdKeyChanged("secret-key")
        viewModel.lookupOpenCellId(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertTrue(viewModel.uiState.value.isLookingUpOpenCellId)

        viewModel.onOpenCellIdDisabled()
        idleMainLooper()

        assertEquals(1, cacheClears.get())
        assertFalse(viewModel.uiState.value.isLookingUpOpenCellId)
        assertEquals("", viewModel.uiState.value.openCellIdKey)
        assertNull(viewModel.uiState.value.openCellIdStatus)
        assertNull(viewModel.uiState.value.snapshot.result)
        assertEquals(listOf(serving), viewModel.uiState.value.snapshot.cells)
        assertEquals("Observations received: 1", viewModel.uiState.value.cellStatus)

        lookupPending.complete(OpenCellIdLookup.Result(55.0, 37.0, 500, 5, "LTE", "Late", false))
        idleMainLooper()

        assertNull(viewModel.uiState.value.snapshot.result)
        assertNull(viewModel.uiState.value.openCellIdStatus)
        assertEquals(listOf(serving), viewModel.uiState.value.snapshot.cells)
    }

    @Test
    fun regionalPreferenceResolvesAutoByMccAndRecalculatesFindingsOnManualOverride() {
        val uaeGsm = CellularDiagnostics.CellObservation(
            technology = "GSM",
            registered = true,
            identity = "424/02, CID=1",
            signalDbm = -78,
            timestampNanos = 1_000_000_000L,
            mcc = "424",
            mnc = "02",
            areaCode = 10L,
            cellId = 1L,
            databaseRadio = "GSM",
            ageSeconds = 3L,
            channelNumber = 50
        )
        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(uaeGsm)) },
            lookupCell = { _, _ -> error("No network") },
            clearLookupCache = {}
        )

        viewModel.refreshCells(unlocked = true, isRussian = false, regionPreference = ModuleConfig.REGION_AUTO) { _, _ -> }
        idleMainLooper()

        assertEquals("AE", viewModel.uiState.value.activeRegion?.iso2)
        assertTrue(viewModel.uiState.value.findings.any { it.code == "UNEXPECTED_2G_IN_REGION" })

        viewModel.onRegionPreferenceChanged(ModuleConfig.REGION_OFF, isRussian = false)
        assertNull(viewModel.uiState.value.activeRegion)
        assertTrue(viewModel.uiState.value.findings.none { it.code == "UNEXPECTED_2G_IN_REGION" })

        viewModel.onRegionPreferenceChanged("TR", isRussian = false)
        assertEquals("TR", viewModel.uiState.value.activeRegion?.iso2)
        assertTrue(viewModel.uiState.value.findings.none { it.code == "UNEXPECTED_2G_IN_REGION" })
    }

    @Test
    fun hybridVerifyTracksPreviousRadioClearsTokenAndImportsCsvDump() {
        var snapshotCells = listOf(cell(technology = "LTE", cellId = 500L))
        var cachedCount = 0
        val imported = mutableListOf<CachedCellTowerRecord>()
        var capturedPrevious: CellRadioType? = null
        var capturedToken: String? = null
        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult {
                capturedPrevious = previousRadioType
                capturedToken = unwiredLabsToken
                return if (previousRadioType == CellRadioType.LTE && tower.radioType == CellRadioType.GSM) {
                    CellVerificationResult.Downgrade2GAlert(tower, previousRadioType)
                } else {
                    cachedCount++
                    CellVerificationResult.Verified(tower, 52.52, 13.40, 200, CellVerificationSource.BEACON_DB)
                }
            }

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) {
                imported += towers
                cachedCount += towers.size
            }
        }

        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", snapshotCells) },
            lookupCell = { _, _ -> error("Not used") },
            clearLookupCache = {},
            hybridRepository = repo,
            countCachedTowers = { cachedCount }
        )

        viewModel.importCellDump(
            unlocked = true,
            isRussian = false,
            readLines = {
                sequenceOf(
                    "radio,mcc,net,area,cell,unit,lon,lat,range",
                    "LTE,262,1,100,500,0,13.4050,52.5200,250"
                )
            }
        ) { _, _ -> }
        idleMainLooper()

        assertEquals(1, imported.size)
        assertEquals(1, viewModel.uiState.value.cachedTowerCount)

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        snapshotCells = listOf(cell(technology = "GSM", cellId = 501L))
        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        viewModel.onUnwiredLabsTokenChanged("secret-ul-token")
        viewModel.verifyServingTowerHybrid(unlocked = true, isRussian = false, allowNetwork = true) { _, _ -> }
        idleMainLooper()

        assertEquals("", viewModel.uiState.value.unwiredLabsToken)
        assertEquals("secret-ul-token", capturedToken)
        assertEquals(CellRadioType.LTE, capturedPrevious)
        assertTrue(viewModel.uiState.value.hybridResult is CellVerificationResult.Downgrade2GAlert)
    }

    @Test
    fun familiarCellBaselineTracksRepeatedObservationsAndManualClearResetsCaches() {
        val serving = cell(technology = "LTE", cellId = 777L)
        var savedBaseline = ""
        var roomCleared = 0
        var openCellCleared = 0
        var now = 10_000L

        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(serving)) },
            lookupCell = { _, _ -> error("No network") },
            clearLookupCache = { openCellCleared++ },
            countCachedTowers = { if (roomCleared == 0) 42 else 0 },
            clearCachedTowers = { roomCleared++ },
            saveBaseline = { savedBaseline = it },
            clockMs = { now }
        )
        idleMainLooper()
        assertEquals(42, viewModel.uiState.value.cachedTowerCount)

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(dev.sentinel.android.cell.CellFamiliarity.NEW_CELL, viewModel.uiState.value.baselineAssessment?.familiarity)
        assertEquals(1, viewModel.uiState.value.trackedBaselineCount)
        assertTrue(savedBaseline.isNotBlank())

        now += 5_000L
        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(dev.sentinel.android.cell.CellFamiliarity.FAMILIAR_CELL, viewModel.uiState.value.baselineAssessment?.familiarity)
        assertEquals(dev.sentinel.android.cell.ObservationConfidenceLevel.MEDIUM, viewModel.uiState.value.baselineAssessment?.confidence)

        viewModel.clearLocalCellCaches(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(1, roomCleared)
        assertEquals(1, openCellCleared)
        assertEquals("", savedBaseline)
        assertEquals(0, viewModel.uiState.value.trackedBaselineCount)
        assertEquals(0, viewModel.uiState.value.cachedTowerCount)
        assertNull(viewModel.uiState.value.baselineAssessment)
    }

    @Test
    fun openCellIdNotFoundAddsModerateFindingAndPersistentKeysSurviveLookupAndReload() {
        val serving = cell(technology = "LTE", cellId = 888L)
        var persisted = StoredApiKeys(openCellIdKey = "saved-ocid-key", unwiredLabsToken = "saved-ul-tok")
        val events = mutableListOf<Pair<String, String>>()
        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(serving)) },
            lookupCell = { _, _ ->
                OpenCellIdLookup.Result(
                    latitude = null,
                    longitude = null,
                    rangeMeters = null,
                    samples = null,
                    radio = null,
                    message = "Cell was not found",
                    fromCache = false,
                    notFoundInDatabase = true
                )
            },
            clearLookupCache = {},
            persistApiKeys = true,
            loadSavedApiKeys = { persisted },
            saveApiKeys = { persisted = it }
        )
        idleMainLooper()

        assertEquals("saved-ocid-key", viewModel.uiState.value.openCellIdKey)
        assertEquals("saved-ul-tok", viewModel.uiState.value.unwiredLabsToken)

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        viewModel.lookupOpenCellId(unlocked = true, isRussian = false) { cat, msg -> events += cat to msg }
        idleMainLooper()

        // Persistent key is NOT wiped after lookup
        assertEquals("saved-ocid-key", viewModel.uiState.value.openCellIdKey)
        // Missing OpenCellID entry produces a MODERATE suspicious BS finding and journal event
        assertTrue(viewModel.uiState.value.findings.any {
            it.code == "OPEN_CELL_ID_NOT_FOUND" && it.severity == CellularRiskAnalyzer.Severity.MODERATE
        })
        assertTrue(events.any { it.first == "CELL" && it.second.contains("OpenCellID") })

        // Lock clears RAM, unlock reloads from encrypted store
        viewModel.onLocked()
        assertEquals("", viewModel.uiState.value.openCellIdKey)
        viewModel.reloadSavedApiKeys()
        assertEquals("saved-ocid-key", viewModel.uiState.value.openCellIdKey)

        // Explicit clear empties store
        viewModel.clearSavedApiKeys()
        assertEquals("", viewModel.uiState.value.openCellIdKey)
        assertEquals("", persisted.openCellIdKey)
    }

    @Test
    fun refreshAttachesCipherSourceAndTimestampWithoutInferringGsmAlgorithmAndLockResetsIt() {
        val gsmServing = cell(technology = "GSM", cellId = 555L)
        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(gsmServing)) },
            lookupCell = { _, _ -> error("No network") },
            clearLookupCache = {},
            clockMs = { 1_700_000_123_000L }
        )
        idleMainLooper()

        viewModel.refreshCells(unlocked = true, isRussian = true) { _, _ -> }
        idleMainLooper()

        val cipher = viewModel.uiState.value.cipherAssessment
        assertEquals(CellularCipherAssessment.Status.UNKNOWN, cipher.status)
        assertEquals(CellularCipherAssessment.Availability.NOT_EXPOSED_BY_ANDROID, cipher.availability)
        assertNull(cipher.algorithm)
        assertEquals("GSM", cipher.observedTechnology)
        assertEquals("Android TelephonyManager (public API)", cipher.source)
        assertEquals(1_700_000_123_000L, cipher.observedAtMs)

        viewModel.onLocked()
        val lockedCipher = viewModel.uiState.value.cipherAssessment
        assertEquals(CellularCipherAssessment.Status.UNKNOWN, lockedCipher.status)
        assertNull(lockedCipher.observedAtMs)
        assertNull(lockedCipher.observedTechnology)
        assertNull(lockedCipher.source)
    }

    @Test
    fun refreshCellsAutoVerifiesServingAndNeighborsAndAutoBlacklistsAfterMissThreshold() {
        val serving = cell(technology = "LTE", cellId = 1001L)
        val neighbor = cell(technology = "LTE", cellId = 1002L, registered = false)
        val verifiedCids = mutableListOf<Long>()
        val ocidCids = mutableListOf<Long>()
        val alerts = mutableListOf<String>()
        var savedRegistryText = ""

        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult {
                verifiedCids += tower.cid
                return if (tower.cid == 1001L) {
                    CellVerificationResult.Verified(tower, 52.52, 13.40, 150, CellVerificationSource.BEACON_DB)
                } else {
                    CellVerificationResult.UnknownSuspicious(tower, "Not in BeaconDB")
                }
            }

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) = Unit
        }

        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(serving, neighbor)) },
            lookupCell = { _, obs ->
                ocidCids += (obs.cellId ?: -1L)
                OpenCellIdLookup.Result(null, null, null, null, null, "Not found", false, notFoundInDatabase = true)
            },
            clearLookupCache = {},
            hybridRepository = repo,
            persistApiKeys = true,
            loadSavedApiKeys = { StoredApiKeys(openCellIdKey = "ocid-test-key") },
            loadAutoVerifyPolicy = {
                dev.sentinel.android.cell.CellAutoVerifyConfig.Defaults.copy(minProviderIntervalMs = 0L)
            },
            loadBlacklistRules = {
                dev.sentinel.android.cell.CellBlacklistRulesConfig.Defaults.copy(minMissesBeforeBlacklist = 2)
            },
            saveBlacklistRegistry = { savedRegistryText = it.serialize() },
            onBlacklistAlert = { alerts += it }
        )
        idleMainLooper()

        // First refresh: both serving (1001) and neighbor (1002) are auto-verified; 1002 falls back to OpenCellID and misses once
        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        assertEquals(listOf(1001L, 1002L), verifiedCids)
        assertEquals(listOf(1002L), ocidCids)
        val s1 = viewModel.uiState.value
        assertEquals(2, s1.cellCheckStatuses.size)
        assertTrue(s1.findings.any { it.code == "UNVERIFIED_NEIGHBOR_CELLS" })
        assertEquals(0, s1.blacklistedCells.size) // 1 miss < threshold 2

        // Second refresh: neighbor 1002 misses a 2nd time -> automatically added to Blacklist (ЧС) + alert fired
        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()

        val s2 = viewModel.uiState.value
        assertEquals(1, s2.blacklistedCells.size)
        assertEquals(1002L, s2.blacklistedCells.first().key.cellId)
        assertTrue(s2.findings.any { it.code == "BLACKLISTED_NEIGHBOR_CELLS" })
        assertTrue(alerts.isNotEmpty())
        assertTrue(savedRegistryText.contains("1002"))

        // Trusting the tower removes it from blacklist and prevents re-blacklisting on 3rd refresh
        val neighborKey = s2.blacklistedCells.first().key
        viewModel.trustCell(neighborKey, isRussian = false)
        assertEquals(0, viewModel.uiState.value.blacklistedCells.size)
        assertTrue(neighborKey in viewModel.uiState.value.trustedCells)

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(0, viewModel.uiState.value.blacklistedCells.size)
    }

    @Test
    fun disablingAutoVerifySkipsAutomaticProviderCallsAndAllowsManualBlacklistControls() {
        val serving = cell(technology = "LTE", cellId = 2001L)
        val calls = AtomicInteger(0)
        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult {
                calls.incrementAndGet()
                return CellVerificationResult.Verified(tower, 50.0, 10.0, 100, CellVerificationSource.BEACON_DB)
            }

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) = Unit
        }

        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(serving)) },
            lookupCell = { _, _ -> error("Should not run automatically") },
            clearLookupCache = {},
            hybridRepository = repo,
            loadAutoVerifyPolicy = {
                dev.sentinel.android.cell.CellAutoVerifyConfig.Defaults.copy(autoVerifyEachCell = false)
            }
        )
        idleMainLooper()

        viewModel.refreshCells(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(0, calls.get())

        // Manual verify all still runs on demand
        viewModel.verifyAllObservedCellsNow(unlocked = true, isRussian = false) { _, _ -> }
        idleMainLooper()
        assertEquals(1, calls.get())

        // Manual blacklist add & remove updates findings immediately
        val key = viewModel.toTowerKey(serving)!!
        viewModel.addCellToBlacklist(key, reason = "manual check", isRussian = false)
        assertTrue(viewModel.uiState.value.findings.any { it.code == "BLACKLISTED_SERVING_CELL" })
        viewModel.removeCellFromBlacklist(key, isRussian = false)
        assertFalse(viewModel.uiState.value.findings.any { it.code == "BLACKLISTED_SERVING_CELL" })
    }

    @Test
    fun multipleFakeTowersWithoutGpsPersistTriangulatedCoordinatesAndIgnoreStaleRoomArea() {
        val fakeServing = cell(technology = "LTE", cellId = 9001L, registered = true)
        val fakeNeighbor = cell(technology = "LTE", cellId = 9002L, registered = false)
        val validA = cell(technology = "LTE", cellId = 3001L, registered = false).copy(signalDbm = -72)
        val validB = cell(technology = "LTE", cellId = 3002L, registered = false).copy(signalDbm = -80)
        val validC = cell(technology = "LTE", cellId = 3003L, registered = false).copy(signalDbm = -88)
        val validCoords = mapOf(
            3001L to Triple(55.7520, 37.6150, 300),
            3002L to Triple(55.7580, 37.6240, 350),
            3003L to Triple(55.7470, 37.6270, 400)
        )
        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult {
                val c = validCoords[tower.cid]
                return if (c != null) {
                    CellVerificationResult.Verified(tower, c.first, c.second, c.third, CellVerificationSource.LOCAL_ROOM_CACHE)
                } else {
                    CellVerificationResult.UnknownSuspicious(tower, "Not in DB")
                }
            }

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) = Unit
        }

        var serializedBlacklist = ""
        val rules = dev.sentinel.android.cell.CellBlacklistRulesConfig.Defaults.copy(
            blacklistEnabled = true,
            autoBlacklistEnabled = true,
            ruleNotFoundInProviders = true,
            minMissesBeforeBlacklist = 1
        )
        val viewModel = CellularViewModel(
            readCells = { CellularDiagnostics.Result("ok", listOf(fakeServing, fakeNeighbor, validA, validB, validC)) },
            lookupCell = { _, _ -> error("OpenCellID disabled in this test") },
            clearLookupCache = {},
            hybridRepository = repo,
            offlineOnly = false,
            loadAutoVerifyPolicy = {
                dev.sentinel.android.cell.CellAutoVerifyConfig.Defaults.copy(
                    autoVerifyEachCell = true,
                    verifyNeighborCells = true,
                    useLocalRoomCache = true,
                    useBeaconDb = true,
                    useOpenCellId = false,
                    useUnwiredLabs = false
                )
            },
            loadBlacklistRules = { rules },
            saveBlacklistRegistry = { serializedBlacklist = it.serialize() },
            resolveSightingLocation = { null }, // GPS & OS location completely OFF
            resolveLastResortAreaLocation = { SightingCoordinate(40.0, 70.0, 5000, "ROOM_AREA") } // Stale fallback far away
        )
        idleMainLooper()

        viewModel.refreshCells(unlocked = true, isRussian = true) { _, _ -> }
        idleMainLooper()

        val st = viewModel.uiState.value
        assertEquals(2, st.blacklistedCells.size)
        val byCid = st.blacklistedCells.associateBy { it.key.cellId }
        val bl1 = byCid[9001L]!!
        val bl2 = byCid[9002L]!!
        assertEquals("TRIANGULATION", bl1.locationSource)
        assertEquals("TRIANGULATION", bl2.locationSource)
        assertTrue(bl1.latitude!! in 55.74..55.77 && bl1.longitude!! in 37.60..37.64)
        assertTrue(bl2.latitude!! in 55.74..55.77 && bl2.longitude!! in 37.60..37.64)

        // Both NOT_FOUND statuses also get triangulated coordinates for immediate map plotting
        val st1 = st.cellCheckStatuses[bl1.key]!!
        val st2 = st.cellCheckStatuses[bl2.key]!!
        assertTrue(st1.latitude!! in 55.74..55.77)
        assertTrue(st2.latitude!! in 55.74..55.77)

        // Reloading from encrypted blacklist storage restores BOTH fake BS with triangulated coords
        val restored = dev.sentinel.android.cell.CellBlacklistRegistry.deserialize(serializedBlacklist)
        assertEquals(2, restored.blacklistedEntries.size)
        assertTrue(restored.blacklistedEntries.all { it.hasCoordinates && it.locationSource == "TRIANGULATION" })
    }

    @Test
    fun loadNearbyAreaTowersImportsToRoomWithoutGpsAndAutoHealsStaleMissBlacklist() {
        val imported = mutableListOf<CachedCellTowerRecord>()
        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult = CellVerificationResult.UnknownSuspicious(tower, "unused")

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) {
                imported += towers
            }
        }
        val staleKey = dev.sentinel.android.cell.CellTowerKey("LTE", "250", "1", 100L, 5001L)
        val initialRegistry = dev.sentinel.android.cell.CellBlacklistRegistry().apply {
            addOrUpdate(
                key = staleKey,
                reasonCodes = setOf(dev.sentinel.android.cell.CellBlacklistEvaluator.RULE_NOT_FOUND),
                reasonSummary = "not found",
                nowMs = 1_000L,
                manual = false
            )
        }
        var reloadedMap = false
        val vm = CellularViewModel(
            readCells = { CellularDiagnostics.Result("empty", emptyList()) },
            lookupCell = { _, _ -> error("not used") },
            hybridRepository = repo,
            countCachedTowers = { imported.size },
            offlineOnly = false,
            persistApiKeys = true,
            loadSavedApiKeys = { StoredApiKeys(openCellIdKey = "test-ocid-key") },
            loadBlacklistRegistry = { initialRegistry },
            resolveLastResortAreaLocation = { SightingCoordinate(55.7558, 37.6173, 500, "ROOM_AREA") },
            lookupNearbyAreaCells = { _, lat, lon, _, _ ->
                assertEquals(55.7558, lat, 0.001)
                assertEquals(37.6173, lon, 0.001)
                OpenCellIdLookup.AreaResult(
                    towers = listOf(
                        CachedCellTowerRecord(250, 1, 100, 5001L, CellRadioType.LTE, 55.756, 37.618, 400, "OPEN_CELL_ID_AREA", 2_000L),
                        CachedCellTowerRecord(250, 2, 100, 5002L, CellRadioType.LTE, 55.758, 37.620, 450, "OPEN_CELL_ID_AREA", 2_000L)
                    ),
                    message = "Loaded 2",
                    fromCache = false
                )
            }
        )
        idleMainLooper()

        vm.loadNearbyAreaTowersIntoRoom(
            unlocked = true,
            isRussian = true,
            onEvent = { _, _ -> },
            onTowersLoaded = { reloadedMap = true }
        )
        idleMainLooper()

        assertEquals(2, imported.size)
        assertEquals(2, vm.uiState.value.cachedTowerCount)
        assertTrue(vm.uiState.value.blacklistedCells.isEmpty())
        assertTrue(reloadedMap)
    }

    @Test
    fun maybeAutoLoadNearbyAreaTowersSkipsWhenStationaryAndReloadsAfterMoving1200m() {
        var areaFetchCalls = 0
        val repo = object : CellRepository {
            override suspend fun verifyTower(
                tower: CellTower,
                previousRadioType: CellRadioType?,
                unwiredLabsToken: String?,
                allowNetwork: Boolean
            ): CellVerificationResult = CellVerificationResult.UnknownSuspicious(tower, "unused")

            override suspend fun importArchiveDump(towers: List<CachedCellTowerRecord>) = Unit
        }
        val vm = CellularViewModel(
            readCells = { CellularDiagnostics.Result("empty", emptyList()) },
            lookupCell = { _, _ -> error("not used") },
            hybridRepository = repo,
            offlineOnly = false,
            persistApiKeys = true,
            loadSavedApiKeys = { StoredApiKeys(openCellIdKey = "test-ocid-key") },
            lookupNearbyAreaCells = { _, lat, lon, _, _ ->
                areaFetchCalls++
                OpenCellIdLookup.AreaResult(
                    towers = listOf(
                        CachedCellTowerRecord(250, 1, 100, 7000L + areaFetchCalls, CellRadioType.LTE, lat, lon, 400, "OPEN_CELL_ID_AREA", 2_000L)
                    ),
                    message = "ok",
                    fromCache = false
                )
            }
        )
        idleMainLooper()

        // First call loads the initial area
        vm.maybeAutoLoadNearbyAreaTowers(true, true, 55.7500, 37.6100, { _, _ -> })
        idleMainLooper()
        assertEquals(1, areaFetchCalls)

        // Small shift (~220 m < 1200 m): must NOT hit OpenCellID again
        vm.maybeAutoLoadNearbyAreaTowers(true, true, 55.7520, 37.6100, { _, _ -> })
        idleMainLooper()
        assertEquals(1, areaFetchCalls)

        // Larger shift (~2.2 km >= 1200 m): loads the new square
        vm.maybeAutoLoadNearbyAreaTowers(true, true, 55.7700, 37.6100, { _, _ -> })
        idleMainLooper()
        assertEquals(2, areaFetchCalls)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun cell(technology: String, cellId: Long, registered: Boolean = true) = CellularDiagnostics.CellObservation(
        technology = technology,
        registered = registered,
        identity = "250/01, CI=$cellId",
        signalDbm = -85,
        timestampNanos = 1_000_000_000L,
        mcc = "250",
        mnc = "01",
        areaCode = 100L,
        cellId = cellId,
        databaseRadio = if (technology == "GSM") "GSM" else "LTE",
        ageSeconds = 5L
    )
}
