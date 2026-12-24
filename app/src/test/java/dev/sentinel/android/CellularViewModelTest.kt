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

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun cell(technology: String, cellId: Long) = CellularDiagnostics.CellObservation(
        technology = technology,
        registered = true,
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
