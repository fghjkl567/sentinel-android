package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sentinel.android.cell.BlacklistEvaluationInput
import dev.sentinel.android.cell.CellAutoVerifyConfig
import dev.sentinel.android.cell.CellBaselineTracker
import dev.sentinel.android.cell.CellBlacklistEvaluator
import dev.sentinel.android.cell.CellBlacklistRegistry
import dev.sentinel.android.cell.CellBlacklistRulesConfig
import dev.sentinel.android.cell.CellChangeTimeline
import dev.sentinel.android.cell.CellDumpParser
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellRepository
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellTowerCheckState
import dev.sentinel.android.cell.CellTowerCheckStatus
import dev.sentinel.android.cell.CellTowerKey
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import dev.sentinel.android.cell.FamiliarCellRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class SightingCoordinate(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int? = null,
    val sourceLabel: String = "LOCAL"
)

/**
 * Owns local cellular diagnostics, configurable per-BS provider verification (Room / BeaconDB /
 * OpenCellID / Unwired Labs), and on-device Cell Blacklist / Trusted registry across config changes.
 * Locking cancels in-flight operations, clears observations, RAM API keys and session cache, and invalidates late results.
 */
internal class CellularViewModel(
    private val readCells: suspend () -> CellularDiagnostics.Result,
    private val lookupCell: suspend (String, CellularDiagnostics.CellObservation) -> OpenCellIdLookup.Result,
    private val clearLookupCache: () -> Unit = { OpenCellIdLookup.clearCache() },
    private val hybridRepository: CellRepository? = null,
    private val countCachedTowers: suspend () -> Int = { 0 },
    private val clearCachedTowers: suspend () -> Unit = {},
    private val loadBaseline: () -> List<FamiliarCellRecord> = { emptyList() },
    private val saveBaseline: (String) -> Unit = {},
    private val limitsProvider: () -> StorageLimitsConfig = { StorageLimitsConfig.Defaults },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val persistApiKeys: Boolean = false,
    private val shouldPersistApiKeys: () -> Boolean = { persistApiKeys },
    private val shouldClearRamOnLock: () -> Boolean = { true },
    private val loadSavedApiKeys: () -> StoredApiKeys = { StoredApiKeys() },
    private val saveApiKeys: (StoredApiKeys) -> Unit = {},
    private val offlineOnly: Boolean = BuildConfig.OFFLINE_ONLY,
    private val openCellIdModuleEnabled: () -> Boolean = { true },
    private val loadAutoVerifyPolicy: () -> CellAutoVerifyConfig = { CellAutoVerifyConfig.Defaults },
    private val saveAutoVerifyPolicy: (CellAutoVerifyConfig) -> Unit = {},
    private val loadBlacklistRules: () -> CellBlacklistRulesConfig = { CellBlacklistRulesConfig.Defaults },
    private val saveBlacklistRules: (CellBlacklistRulesConfig) -> Unit = {},
    private val loadBlacklistRegistry: () -> CellBlacklistRegistry = { CellBlacklistRegistry() },
    private val saveBlacklistRegistry: (CellBlacklistRegistry) -> Unit = {},
    private val onBlacklistAlert: (String) -> Unit = {},
    private val shouldPersistOpenCellIdOffline: () -> Boolean = { true },
    private val findRoomTowerCoords: suspend (CellTowerKey) -> Triple<Double, Double, Int?>? = { null },
    private val resolveSightingLocation: suspend () -> SightingCoordinate? = { null },
    private val resolveLastResortAreaLocation: suspend () -> SightingCoordinate? = { null },
    private val lookupNearbyAreaCells: suspend (String, Double, Double, Int?, Int?) -> OpenCellIdLookup.AreaResult = { _, _, _, _, _ ->
        OpenCellIdLookup.AreaResult(emptyList(), "", false)
    }
) : ViewModel() {
    private val baselineTracker = CellBaselineTracker(
        initialRecords = loadBaseline(),
        maxEntries = limitsProvider().baselineMaxEntries,
        retentionMs = limitsProvider().baselineRetentionMs
    )
    private val changeTimeline = CellChangeTimeline(maxEntries = limitsProvider().baselineMaxEntries)
    private val blacklistRegistry = runCatching { loadBlacklistRegistry() }.getOrDefault(CellBlacklistRegistry())
    private val initialAutoVerify = runCatching { loadAutoVerifyPolicy() }
        .getOrDefault(CellAutoVerifyConfig.Defaults)
        .effectiveForOffline(offlineOnly)
    private val initialBlacklistRules = runCatching { loadBlacklistRules() }
        .getOrDefault(CellBlacklistRulesConfig.Defaults)

    private val state = MutableStateFlow(
        CellularUiState(
            trackedBaselineCount = baselineTracker.size,
            autoVerifyConfig = initialAutoVerify,
            blacklistRules = initialBlacklistRules,
            blacklistedCells = blacklistRegistry.blacklistedEntries,
            trustedCells = blacklistRegistry.trustedKeys
        )
    )
    val uiState: StateFlow<CellularUiState> = state.asStateFlow()

    @MainThread
    fun applyStorageLimits(config: StorageLimitsConfig) {
        val changed = baselineTracker.updateLimits(
            maxEntries = config.baselineMaxEntries,
            retentionMs = config.baselineRetentionMs,
            nowMs = clockMs()
        )
        changeTimeline.updateMaxEntries(config.baselineMaxEntries)
        if (changed) {
            saveBaseline(baselineTracker.serialize())
        }
        state.value = state.value.copy(
            trackedBaselineCount = baselineTracker.size,
            timeline = changeTimeline.snapshot()
        )
    }

    private var sessionToken = Any()
    private var lookupToken = Any()
    private var cellReadJob: Job? = null
    private var externalLookupJob: Job? = null
    private var hybridVerifyJob: Job? = null
    private var batchVerifyJob: Job? = null
    private var dumpImportJob: Job? = null
    private var areaLookupJob: Job? = null
    private var lastAutoAreaCenter: Pair<Double, Double>? = null
    private var previousServingRadio: CellRadioType? = null
    private var previousSnapshotCells: List<CellularDiagnostics.CellObservation> = emptyList()
    private var lastIsRussian: Boolean = true

    init {
        if (shouldPersistApiKeys()) {
            val saved = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            state.value = state.value.copy(
                openCellIdKey = saved.openCellIdKey,
                unwiredLabsToken = saved.unwiredLabsToken
            )
        }
        refreshCachedTowerCount()
    }

    @MainThread
    fun updateAutoVerifyConfig(config: CellAutoVerifyConfig) {
        val eff = config.effectiveForOffline(offlineOnly)
        saveAutoVerifyPolicy(eff)
        state.value = state.value.copy(autoVerifyConfig = eff)
    }

    @MainThread
    fun updateBlacklistRules(rules: CellBlacklistRulesConfig) {
        saveBlacklistRules(rules)
        val current = state.value
        val recomputed = recomputeFindings(
            cells = current.snapshot.cells,
            isRussian = lastIsRussian,
            regionProfile = current.activeRegion,
            openCellIdNotFound = current.snapshot.result?.notFoundInDatabase == true,
            hybridUnknownSuspicious = current.hybridResult is CellVerificationResult.UnknownSuspicious,
            statuses = current.cellCheckStatuses,
            rules = rules
        )
        state.value = current.copy(blacklistRules = rules, findings = recomputed)
    }

    @MainThread
    fun resetVerificationAndBlacklistPolicies() {
        val auto = CellAutoVerifyConfig.Defaults.effectiveForOffline(offlineOnly)
        val rules = CellBlacklistRulesConfig.Defaults
        saveAutoVerifyPolicy(auto)
        saveBlacklistRules(rules)
        val current = state.value
        val recomputed = recomputeFindings(
            cells = current.snapshot.cells,
            isRussian = lastIsRussian,
            regionProfile = current.activeRegion,
            openCellIdNotFound = current.snapshot.result?.notFoundInDatabase == true,
            hybridUnknownSuspicious = current.hybridResult is CellVerificationResult.UnknownSuspicious,
            statuses = current.cellCheckStatuses,
            rules = rules
        )
        state.value = current.copy(
            autoVerifyConfig = auto,
            blacklistRules = rules,
            findings = recomputed
        )
    }

    @MainThread
    fun addCellToBlacklist(
        key: CellTowerKey,
        reason: String? = null,
        isRussian: Boolean = lastIsRussian,
        onEvent: EventSink = EventSink { _, _ -> }
    ) {
        val summary = reason?.takeIf { it.isNotBlank() }
            ?: UiText.get(isRussian, "добавлена вручную в ЧС", "manually blacklisted")
        val existingStatus = state.value.cellCheckStatuses[key]
        val neighborCoord = state.value.cellCheckStatuses.values.firstOrNull {
            it.latitude != null && it.longitude != null
        }
        val initialLat = existingStatus?.latitude ?: neighborCoord?.latitude
        val initialLon = existingStatus?.longitude ?: neighborCoord?.longitude
        val initialAcc = if (existingStatus?.latitude != null) existingStatus.accuracyMeters else neighborCoord?.accuracyMeters
        val initialSrc = when {
            existingStatus?.latitude != null -> existingStatus.providerLabel ?: "BS"
            neighborCoord?.latitude != null -> "NEIGHBOR_BS"
            else -> null
        }
        blacklistRegistry.addOrUpdate(
            key = key,
            reasonCodes = setOf(CellBlacklistEvaluator.RULE_MANUAL),
            reasonSummary = summary,
            nowMs = clockMs(),
            manual = true,
            latitude = initialLat,
            longitude = initialLon,
            accuracyMeters = initialAcc,
            locationSource = initialSrc
        )
        saveBlacklistRegistry(blacklistRegistry)
        publishBlacklistChange(isRussian)
        if (existingStatus?.latitude == null) {
            val token = sessionToken
            viewModelScope.launch {
                val resolved = resolveBestFakeBsAnchor() ?: return@launch
                if (token !== sessionToken) return@launch
                if (blacklistRegistry.updateCoordinatesIfBetter(
                        key = key,
                        latitude = resolved.latitude,
                        longitude = resolved.longitude,
                        accuracyMeters = resolved.accuracyMeters,
                        locationSource = resolved.sourceLabel
                    )
                ) {
                    saveBlacklistRegistry(blacklistRegistry)
                    publishBlacklistChange(isRussian)
                }
            }
        }
        onEvent.record(
            "CELL",
            UiText.get(
                isRussian,
                "БС добавлена в чёрный список (ЧС): ${formatTowerKey(key)} ($summary)",
                "Base station added to Blacklist: ${formatTowerKey(key)} ($summary)"
            )
        )
    }

    @MainThread
    fun removeCellFromBlacklist(
        key: CellTowerKey,
        isRussian: Boolean = lastIsRussian,
        onEvent: EventSink = EventSink { _, _ -> }
    ) {
        if (!blacklistRegistry.removeFromBlacklist(key)) return
        saveBlacklistRegistry(blacklistRegistry)
        publishBlacklistChange(isRussian)
        onEvent.record(
            "CELL",
            UiText.get(
                isRussian,
                "БС удалена из чёрного списка (ЧС): ${formatTowerKey(key)}",
                "Base station removed from Blacklist: ${formatTowerKey(key)}"
            )
        )
    }

    @MainThread
    fun trustCell(
        key: CellTowerKey,
        isRussian: Boolean = lastIsRussian,
        onEvent: EventSink = EventSink { _, _ -> }
    ) {
        blacklistRegistry.markTrusted(key)
        saveBlacklistRegistry(blacklistRegistry)
        publishBlacklistChange(isRussian)
        onEvent.record(
            "CELL",
            UiText.get(
                isRussian,
                "БС помечена как доверенная (исключена из авто-ЧС): ${formatTowerKey(key)}",
                "Base station marked Trusted (exempt from auto-blacklist): ${formatTowerKey(key)}"
            )
        )
    }

    @MainThread
    fun untrustCell(
        key: CellTowerKey,
        isRussian: Boolean = lastIsRussian,
        onEvent: EventSink = EventSink { _, _ -> }
    ) {
        if (!blacklistRegistry.removeTrusted(key)) return
        saveBlacklistRegistry(blacklistRegistry)
        publishBlacklistChange(isRussian)
        onEvent.record(
            "CELL",
            UiText.get(
                isRussian,
                "С БС снята пометка «Доверенная»: ${formatTowerKey(key)}",
                "Trusted flag removed from base station: ${formatTowerKey(key)}"
            )
        )
    }

    @MainThread
    fun clearBlacklist(
        isRussian: Boolean = lastIsRussian,
        onEvent: EventSink = EventSink { _, _ -> }
    ) {
        blacklistRegistry.clearBlacklist()
        saveBlacklistRegistry(blacklistRegistry)
        publishBlacklistChange(isRussian)
        onEvent.record(
            "CELL",
            UiText.get(isRussian, "Чёрный список БС (ЧС) очищен", "Cell tower Blacklist cleared")
        )
    }

    fun isCellBlacklisted(key: CellTowerKey): Boolean =
        state.value.blacklistRules.blacklistEnabled && blacklistRegistry.isBlacklisted(key)

    @MainThread
    fun reloadSavedApiKeys() {
        if (!shouldPersistApiKeys()) return
        val saved = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
        state.value = state.value.copy(
            openCellIdKey = saved.openCellIdKey,
            unwiredLabsToken = saved.unwiredLabsToken
        )
    }

    @MainThread
    fun applySavedApiKeys(saved: StoredApiKeys) {
        val normalized = saved.normalized()
        state.value = state.value.copy(
            openCellIdKey = normalized.openCellIdKey,
            unwiredLabsToken = normalized.unwiredLabsToken
        )
        if (shouldPersistApiKeys()) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(
                current.copy(
                    openCellIdKey = normalized.openCellIdKey,
                    unwiredLabsToken = normalized.unwiredLabsToken
                )
            )
        }
    }

    @MainThread
    fun clearSavedApiKeys() {
        state.value = state.value.copy(
            openCellIdKey = "",
            unwiredLabsToken = ""
        )
        if (shouldPersistApiKeys()) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(current.copy(openCellIdKey = "", unwiredLabsToken = ""))
        }
    }

    @MainThread
    fun refreshCachedTowerCount() {
        val token = sessionToken
        viewModelScope.launch {
            val count = runCatching { countCachedTowers() }.getOrDefault(0)
            // Auto-heal stale non-manual provider-miss blacklist entries if the tower is already verified in Room.
            val staleCandidates = blacklistRegistry.blacklistedEntries.filter {
                !it.manual && it.reasonCodes.isNotEmpty() && it.reasonCodes.all { code -> code == CellBlacklistEvaluator.RULE_NOT_FOUND }
            }
            var healedAny = false
            for (entry in staleCandidates) {
                val inRoom = runCatching { findRoomTowerCoords(entry.key) }.getOrNull() != null
                if (inRoom && blacklistRegistry.clearAutoBlacklistIfOnlyProviderMiss(entry.key)) {
                    healedAny = true
                }
            }
            if (healedAny && token === sessionToken) {
                saveBlacklistRegistry(blacklistRegistry)
            }
            if (token === sessionToken) {
                state.value = state.value.copy(
                    cachedTowerCount = count,
                    blacklistedCells = blacklistRegistry.blacklistedEntries
                )
            }
        }
    }

    /**
     * Loads nearby real base stations in a ~1.7 km × 1.7 km area around the best non-GPS cellular
     * reference coordinate (verified serving tower -> offline triangulation -> cached Room tower ->
     * caller-provided map center) via OpenCellID `cell/getInArea` and stores them in Room DB for
     * immediate map display and offline triangulation.
     */
    @MainThread
    fun loadNearbyAreaTowersIntoRoom(
        unlocked: Boolean,
        isRussian: Boolean,
        fallbackCenterLat: Double? = null,
        fallbackCenterLon: Double? = null,
        onEvent: EventSink,
        onTowersLoaded: () -> Unit = {}
    ) {
        val current = state.value
        if (!unlocked || offlineOnly || current.isLoadingNearbyAreaTowers) return
        val key = current.openCellIdKey.trim()
        if (key.isEmpty()) {
            state.value = current.copy(
                nearbyAreaStatus = UiText.get(
                    isRussian,
                    "Для загрузки БС в радиусе укажите API-ключ OpenCellID в Настройках.",
                    "Configure an OpenCellID API key in Settings to load nearby area towers."
                )
            )
            return
        }
        val token = sessionToken
        state.value = current.copy(
            isLoadingNearbyAreaTowers = true,
            nearbyAreaStatus = UiText.get(
                isRussian,
                "Загрузка реальных БС в радиусе (~1.7 км) без GPS…",
                "Loading real nearby base stations (~1.7 km) without GPS…"
            )
        )
        areaLookupJob?.cancel()
        areaLookupJob = viewModelScope.launch {
            try {
                // Resolve reference center strictly cellular/offline-first (zero GPS dependency)
                val servingKey = current.snapshot.serving?.let(::toTowerKey)
                val servingStatus = servingKey?.let { current.cellCheckStatuses[it] }
                val sLat = servingStatus?.latitude
                val sLon = servingStatus?.longitude
                val oLat = current.snapshot.result?.latitude
                val oLon = current.snapshot.result?.longitude
                val centerPair: Pair<Double, Double>? = when {
                    sLat != null && sLon != null -> sLat to sLon
                    current.hybridResult is CellVerificationResult.Verified ->
                        current.hybridResult.latitude to current.hybridResult.longitude
                    oLat != null && oLon != null -> oLat to oLon
                    else -> {
                        val tri = runCatching { estimateTriangulatedPositionOffline() }.getOrNull()
                        if (tri != null) {
                            tri.latitude to tri.longitude
                        } else {
                            val roomFallback = runCatching { resolveLastResortAreaLocation() }.getOrNull()
                            when {
                                roomFallback != null -> roomFallback.latitude to roomFallback.longitude
                                fallbackCenterLat != null && fallbackCenterLon != null &&
                                    fallbackCenterLat.isFinite() && fallbackCenterLon.isFinite() &&
                                    !(fallbackCenterLat == 0.0 && fallbackCenterLon == 0.0) ->
                                    fallbackCenterLat to fallbackCenterLon
                                else -> null
                            }
                        }
                    }
                }
                if (token !== sessionToken) return@launch
                if (centerPair == null) {
                    state.value = state.value.copy(
                        isLoadingNearbyAreaTowers = false,
                        nearbyAreaStatus = UiText.get(
                            isRussian,
                            "Нет опорной координаты БС: обновите соты или импортируйте дамп.",
                            "No reference tower coordinates yet: refresh cells or import a dump first."
                        )
                    )
                    return@launch
                }

                val res = lookupNearbyAreaCells(key, centerPair.first, centerPair.second, null, null)
                if (token !== sessionToken) return@launch
                if (res.towers.isNotEmpty()) {
                    lastAutoAreaCenter = centerPair
                    runCatching { hybridRepository?.importArchiveDump(res.towers) }
                    // Auto-heal any stale provider-miss blacklist entry now confirmed by the area dump
                    var healed = false
                    for (t in res.towers) {
                        val k = CellTowerKey(
                            technology = when (t.radioType) {
                                CellRadioType.GSM -> "GSM"
                                CellRadioType.WCDMA -> "WCDMA"
                                CellRadioType.LTE -> "LTE"
                                CellRadioType.NR -> "NR (5G)"
                                CellRadioType.CDMA -> "CDMA"
                                CellRadioType.UNKNOWN -> "UNKNOWN"
                            },
                            mcc = t.mcc.toString(),
                            mnc = t.mnc.toString(),
                            areaCode = t.lac.toLong(),
                            cellId = t.cid
                        )
                        if (blacklistRegistry.clearAutoBlacklistIfOnlyProviderMiss(k)) {
                            healed = true
                        }
                    }
                    if (healed) saveBlacklistRegistry(blacklistRegistry)
                    val newCount = runCatching { countCachedTowers() }.getOrDefault(state.value.cachedTowerCount)
                    state.value = state.value.copy(
                        isLoadingNearbyAreaTowers = false,
                        cachedTowerCount = newCount,
                        blacklistedCells = blacklistRegistry.blacklistedEntries,
                        nearbyAreaStatus = res.message
                    )
                    onEvent.record(
                        "CELL",
                        UiText.get(
                            isRussian,
                            "Загружено БС в радиусе (~1.7 км) в базу Room: ${res.towers.size}",
                            "Loaded nearby area towers (~1.7 km) into Room DB: ${res.towers.size}"
                        )
                    )
                    onTowersLoaded()
                } else {
                    state.value = state.value.copy(
                        isLoadingNearbyAreaTowers = false,
                        nearbyAreaStatus = res.message
                    )
                }
            } catch (cancelled: CancellationException) {
                if (token === sessionToken) {
                    state.value = state.value.copy(isLoadingNearbyAreaTowers = false)
                }
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken) {
                    state.value = state.value.copy(
                        isLoadingNearbyAreaTowers = false,
                        nearbyAreaStatus = UiText.get(
                            isRussian,
                            "Не удалось загрузить БС в радиусе.",
                            "Could not load nearby area towers."
                        )
                    )
                }
            }
        }
    }

    /**
     * Automatically triggers a single GPS-free OpenCellID area preload (~1.7 km) when the user's
     * verified serving tower shifts by at least [AUTO_AREA_RELOAD_DISTANCE_METERS] from the last
     * preloaded square, preserving API quota while stationary.
     */
    @MainThread
    fun maybeAutoLoadNearbyAreaTowers(
        unlocked: Boolean,
        isRussian: Boolean,
        centerLat: Double,
        centerLon: Double,
        onEvent: EventSink,
        onTowersLoaded: () -> Unit = {}
    ) {
        val current = state.value
        val policy = current.autoVerifyConfig.effectiveForOffline(offlineOnly)
        if (!unlocked || offlineOnly || !policy.autoLoadNearbyAreaTowers || !openCellIdModuleEnabled()) return
        if (current.isLoadingNearbyAreaTowers || current.openCellIdKey.isBlank()) return
        if (!centerLat.isFinite() || !centerLon.isFinite() || (centerLat == 0.0 && centerLon == 0.0)) return
        val prev = lastAutoAreaCenter
        if (prev != null) {
            val movedMeters = CellTriangulationEngine.haversineMeters(prev.first, prev.second, centerLat, centerLon)
            if (movedMeters < AUTO_AREA_RELOAD_DISTANCE_METERS) return
        }
        // Mark candidate center up front so rapid state recompositions don't duplicate requests
        lastAutoAreaCenter = centerLat to centerLon
        loadNearbyAreaTowersIntoRoom(
            unlocked = true,
            isRussian = isRussian,
            fallbackCenterLat = centerLat,
            fallbackCenterLon = centerLon,
            onEvent = onEvent,
            onTowersLoaded = onTowersLoaded
        )
    }

    @MainThread
    fun onUnwiredLabsTokenChanged(value: String) {
        if (state.value.isVerifyingHybrid) return
        val trimmed = value.take(MAX_API_KEY_LENGTH)
        state.value = state.value.copy(unwiredLabsToken = trimmed)
        if (shouldPersistApiKeys()) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(current.copy(openCellIdKey = state.value.openCellIdKey, unwiredLabsToken = trimmed))
        }
    }

    @MainThread
    fun onPermissionGrantChanged(granted: Boolean) {
        if (state.value.permissionGranted != granted) {
            state.value = state.value.copy(permissionGranted = granted)
        }
    }

    @MainThread
    fun onOpenCellIdKeyChanged(value: String) {
        if (state.value.isLookingUpOpenCellId) return
        val trimmed = value.take(MAX_API_KEY_LENGTH)
        state.value = state.value.copy(openCellIdKey = trimmed)
        if (shouldPersistApiKeys()) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(current.copy(openCellIdKey = trimmed, unwiredLabsToken = state.value.unwiredLabsToken))
        }
    }

    @MainThread
    fun onPermissionResult(
        fineGranted: Boolean,
        approximateGranted: Boolean,
        unlocked: Boolean,
        isRussian: Boolean,
        regionPreference: String = ModuleConfig.REGION_AUTO,
        onEvent: EventSink
    ) {
        state.value = state.value.copy(permissionGranted = fineGranted)
        if (!unlocked) return
        if (fineGranted) {
            refreshCells(
                unlocked = true,
                isRussian = isRussian,
                regionPreference = regionPreference,
                onEvent = onEvent
            )
        } else {
            val status = if (approximateGranted) {
                UiText.get(
                    isRussian,
                    "Предоставлена только приблизительная геолокация. Для чтения доступных сведений о сотах требуется точная геолокация.",
                    "Only approximate location was granted. Precise location is required to read available cell information."
                )
            } else {
                UiText.get(
                    isRussian,
                    "Разрешение не предоставлено. Сведения о сотах недоступны.",
                    "Permission was not granted. Cellular information is unavailable."
                )
            }
            state.value = state.value.copy(
                snapshot = CellSnapshot(),
                findings = emptyList(),
                cipherAssessment = CellularCipherAssessment.unknown(),
                cellStatus = status,
                openCellIdStatus = null,
                cellCheckStatuses = emptyMap(),
                batchVerifySummary = null
            )
        }
    }

    @MainThread
    fun onRegionPreferenceChanged(regionPreference: String, isRussian: Boolean) {
        lastIsRussian = isRussian
        val cells = state.value.snapshot.cells
        val servingMcc = cells.firstOrNull { it.registered }?.mcc
        val profile = ModuleConfig(regionPreference = regionPreference).resolveRegion(servingMcc)
        val findings = if (cells.isEmpty()) state.value.findings else recomputeFindings(
            cells = cells,
            isRussian = isRussian,
            regionProfile = profile,
            openCellIdNotFound = state.value.snapshot.result?.notFoundInDatabase == true,
            hybridUnknownSuspicious = state.value.hybridResult is CellVerificationResult.UnknownSuspicious,
            statuses = state.value.cellCheckStatuses,
            rules = state.value.blacklistRules
        )
        state.value = state.value.copy(activeRegion = profile, findings = findings)
    }

    @MainThread
    fun refreshCells(
        unlocked: Boolean,
        isRussian: Boolean,
        regionPreference: String = ModuleConfig.REGION_AUTO,
        onEvent: EventSink
    ) {
        if (!unlocked || state.value.isReadingCells) return
        lastIsRussian = isRussian
        val token = sessionToken
        val previous = state.value.snapshot.cells
        previousSnapshotCells = previous
        batchVerifyJob?.cancel()
        batchVerifyJob = null
        state.value = state.value.copy(
            isReadingCells = true,
            isBatchVerifyingCells = false,
            cellStatus = UiText.get(isRussian, "Чтение сведений о сотах…", "Reading cell information…")
        )
        onEvent.record(
            "CELL",
            UiText.get(isRussian, "Запрошено обновление снимка сотовой сети", "Cell snapshot refresh requested")
        )
        cellReadJob = viewModelScope.launch {
            try {
                val result = readCells()
                if (token !== sessionToken) return@launch
                val servingMcc = result.cells.firstOrNull { it.registered }?.mcc
                val regionProfile = ModuleConfig(regionPreference = regionPreference).resolveRegion(servingMcc)
                val prevServing = previous.firstOrNull { it.registered }
                if (prevServing != null) {
                    previousServingRadio = toCellRadioType(prevServing.technology)
                }
                val observedAtMs = clockMs()
                val currentServing = result.cells.firstOrNull { it.registered }
                val cipherAssessment = CellularCipherAssessment.unknown(
                    observedTechnology = currentServing?.technology,
                    source = "Android TelephonyManager (public API)",
                    observedAtMs = observedAtMs
                )
                val baselineAssessment = currentServing?.let(::toTowerKey)?.let { key ->
                    val assessed = baselineTracker.observe(
                        key = key,
                        signalDbm = currentServing.signalDbm,
                        nowMs = observedAtMs,
                        ageSeconds = currentServing.ageSeconds
                    )
                    saveBaseline(baselineTracker.serialize())
                    assessed
                }
                if (currentServing != null) {
                    val decoded = RadioChannelDecoder.decode(
                        currentServing.technology,
                        currentServing.channelNumber,
                        regionProfile?.ituRegion
                    )
                    changeTimeline.record(
                        timestampMs = observedAtMs,
                        technology = currentServing.technology,
                        mcc = currentServing.mcc,
                        mnc = currentServing.mnc,
                        areaCode = currentServing.areaCode,
                        cellId = currentServing.cellId,
                        channelNumber = currentServing.channelNumber,
                        bandLabel = decoded?.band,
                        signalDbm = currentServing.signalDbm
                    )
                }
                val findings = recomputeFindings(
                    cells = result.cells,
                    isRussian = isRussian,
                    regionProfile = regionProfile,
                    openCellIdNotFound = false,
                    hybridUnknownSuspicious = false,
                    statuses = emptyMap(),
                    rules = state.value.blacklistRules
                )
                val newSnapshot = CellSnapshot(result.cells)
                state.value = state.value.copy(
                    cellStatus = result.status,
                    snapshot = newSnapshot,
                    findings = findings,
                    cipherAssessment = cipherAssessment,
                    activeRegion = regionProfile,
                    baselineAssessment = baselineAssessment,
                    trackedBaselineCount = baselineTracker.size,
                    timeline = changeTimeline.snapshot(),
                    openCellIdStatus = null,
                    hybridResult = null,
                    hybridStatus = null,
                    cellCheckStatuses = emptyMap(),
                    batchVerifySummary = null,
                    isReadingCells = false
                )
                onEvent.record(
                    "CELL",
                    UiText.get(
                        isRussian,
                        "Снимок обновлён; доступных наблюдений: ${result.cells.size}",
                        "Snapshot updated; available observations: ${result.cells.size}"
                    )
                )

                // Evaluate immediate local-rule blacklist hits (e.g. 2G downgrade / strong 2G / spike / already-blacklisted)
                // and kick off automatic per-BS provider verification when enabled.
                val policy = state.value.autoVerifyConfig.effectiveForOffline(offlineOnly)
                val canAutoCheckProviders = policy.autoVerifyEachCell && result.cells.isNotEmpty() && hasAnyProviderBackend(policy)
                if (canAutoCheckProviders) {
                    launchBatchCellVerification(
                        snapshot = newSnapshot,
                        isRussian = isRussian,
                        onEvent = onEvent
                    )
                } else if (result.cells.isNotEmpty()) {
                    evaluateLocalBlacklistRulesWithoutNetwork(
                        cells = result.cells,
                        findings = findings,
                        observedAtMs = observedAtMs,
                        isRussian = isRussian,
                        onEvent = onEvent
                    )
                }
            } catch (cancelled: CancellationException) {
                if (token === sessionToken) {
                    state.value = state.value.copy(isReadingCells = false)
                }
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken) {
                    state.value = state.value.copy(
                        isReadingCells = false,
                        cellStatus = UiText.get(
                            isRussian,
                            "Не удалось прочитать сведения о сотах.",
                            "Could not read cell information."
                        )
                    )
                }
            }
        }
    }

    @MainThread
    fun verifyAllObservedCellsNow(
        unlocked: Boolean,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        val current = state.value
        if (!unlocked || current.isReadingCells || current.isBatchVerifyingCells) return
        if (current.snapshot.cells.isEmpty()) {
            state.value = current.copy(
                batchVerifySummary = UiText.get(
                    isRussian,
                    "Нет наблюдаемых БС. Сначала обновите сведения о сотах.",
                    "No observed towers yet. Refresh cell information first."
                )
            )
            return
        }
        lastIsRussian = isRussian
        launchBatchCellVerification(
            snapshot = current.snapshot,
            isRussian = isRussian,
            onEvent = onEvent
        )
    }

    private fun hasAnyProviderBackend(policy: CellAutoVerifyConfig): Boolean {
        val hasHybrid = hybridRepository != null &&
            (policy.useLocalRoomCache || policy.useBeaconDb || (policy.useUnwiredLabs && state.value.unwiredLabsToken.isNotBlank()))
        val hasOpenCellId = policy.useOpenCellId &&
            !offlineOnly &&
            openCellIdModuleEnabled() &&
            state.value.openCellIdKey.isNotBlank()
        return hasHybrid || hasOpenCellId
    }

    private fun launchBatchCellVerification(
        snapshot: CellSnapshot,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        val token = sessionToken
        val activeLookupToken = lookupToken
        val policy = state.value.autoVerifyConfig.effectiveForOffline(offlineOnly)
        val rules = state.value.blacklistRules
        val ocidKey = state.value.openCellIdKey.trim()
        val unwiredToken = state.value.unwiredLabsToken.trim().takeIf { it.isNotEmpty() }
        val allowOcid = policy.useOpenCellId && !offlineOnly && openCellIdModuleEnabled() && ocidKey.isNotEmpty()
        val allowHybridNetwork = !offlineOnly && (policy.useBeaconDb || (policy.useUnwiredLabs && unwiredToken != null))
        val prevRadio = previousServingRadio
        val initialFindings = state.value.findings
        val findingCodes = initialFindings.mapTo(mutableSetOf()) { it.code }

        val orderedCells = buildList {
            addAll(snapshot.cells.filter { it.registered })
            if (policy.verifyNeighborCells) {
                addAll(snapshot.cells.filterNot { it.registered })
            }
        }
        val cap = policy.safeMaxCellsPerRefresh
        val cellsToInspect = if (cap != null) orderedCells.take(cap) else orderedCells

        state.value = state.value.copy(
            isBatchVerifyingCells = true,
            batchVerifySummary = UiText.get(
                isRussian,
                "Автопроверка БС (${cellsToInspect.size}): ${policy.activeProviderSummary(true, offlineOnly)}…",
                "Verifying towers (${cellsToInspect.size}): ${policy.activeProviderSummary(false, offlineOnly)}…"
            )
        )

        batchVerifyJob?.cancel()
        batchVerifyJob = viewModelScope.launch {
            try {
                val statuses = LinkedHashMap<CellTowerKey, CellTowerCheckStatus>()
                var servingHybridResult: CellVerificationResult? = null
                var servingOcidResult: OpenCellIdLookup.Result? = null
                var servingOcidNotFound = false
                var servingHybridUnknown = false
                var verifiedCount = 0
                var unverifiedCount = 0
                var newlyBlacklistedCount = 0
                var blacklistHitCount = 0
                var externalOcidCalls = 0
                var registryDirty = false
                val batchOsLocation: SightingCoordinate? = runCatching { resolveSightingLocation() }.getOrNull()
                val batchGpsLocation: SightingCoordinate? = batchOsLocation?.takeIf { it.sourceLabel.equals("GPS", ignoreCase = true) }
                val scanBlacklistedWithoutOwnCoords = linkedSetOf<CellTowerKey>()

                for (cell in cellsToInspect) {
                    if (token !== sessionToken || activeLookupToken !== lookupToken) return@launch
                    val key = toTowerKey(cell) ?: continue
                    val tower = toCellTower(cell)
                    val now = clockMs()
                    if (tower == null) {
                        statuses[key] = CellTowerCheckStatus(
                            key = key,
                            state = CellTowerCheckState.INCOMPLETE_ID,
                            checkedAtMs = now
                        )
                        continue
                    }

                    val checkedProviders = mutableListOf<String>()
                    var resolvedStatus: CellTowerCheckStatus? = null
                    var cellHybridResult: CellVerificationResult? = null
                    var cellOcidResult: OpenCellIdLookup.Result? = null
                    var downgrade2GForCell = false

                    // 1. Local Room / Encrypted cache -> BeaconDB -> Unwired Labs
                    val repo = hybridRepository
                    if (repo != null && (policy.useLocalRoomCache || allowHybridNetwork)) {
                        if (policy.useLocalRoomCache) checkedProviders += "Room"
                        if (!offlineOnly && policy.useBeaconDb) checkedProviders += "BeaconDB"
                        if (!offlineOnly && policy.useUnwiredLabs && unwiredToken != null) checkedProviders += "Unwired Labs"

                        val hybrid = repo.verifyTowerWithProviders(
                            tower = tower,
                            previousRadioType = if (cell.registered) prevRadio else null,
                            unwiredLabsToken = if (policy.useUnwiredLabs) unwiredToken else null,
                            allowNetwork = allowHybridNetwork,
                            useLocalCache = policy.useLocalRoomCache,
                            useBeaconDb = policy.useBeaconDb,
                            useUnwiredLabs = policy.useUnwiredLabs
                        )
                        if (token !== sessionToken || activeLookupToken !== lookupToken) return@launch
                        cellHybridResult = hybrid
                        when (hybrid) {
                            is CellVerificationResult.Verified -> {
                                resolvedStatus = CellTowerCheckStatus(
                                    key = key,
                                    state = CellTowerCheckState.VERIFIED,
                                    providerLabel = sourceLabel(hybrid.source),
                                    latitude = hybrid.latitude,
                                    longitude = hybrid.longitude,
                                    accuracyMeters = hybrid.accuracyMeters,
                                    checkedProviders = checkedProviders.toList(),
                                    checkedAtMs = now
                                )
                            }
                            is CellVerificationResult.Downgrade2GAlert -> {
                                downgrade2GForCell = true
                                val underlying = hybrid.underlyingResult
                                if (underlying is CellVerificationResult.Verified) {
                                    resolvedStatus = CellTowerCheckStatus(
                                        key = key,
                                        state = CellTowerCheckState.DOWNGRADE_2G,
                                        providerLabel = sourceLabel(underlying.source),
                                        latitude = underlying.latitude,
                                        longitude = underlying.longitude,
                                        accuracyMeters = underlying.accuracyMeters,
                                        checkedProviders = checkedProviders.toList(),
                                        checkedAtMs = now,
                                        detail = "${hybrid.previousRadioType} → GSM"
                                    )
                                }
                            }
                            is CellVerificationResult.UnknownSuspicious -> Unit
                        }
                    }

                    // 2. OpenCellID (when enabled and API key is configured, if tower not yet verified)
                    if (resolvedStatus == null && allowOcid && cell.databaseRadio != null) {
                        if (externalOcidCalls > 0 && policy.minProviderIntervalMs > 0L) {
                            delay(policy.minProviderIntervalMs)
                        }
                        if (token !== sessionToken || activeLookupToken !== lookupToken) return@launch
                        checkedProviders += "OpenCellID"
                        val ocid = runCatching { lookupCell(ocidKey, cell) }.getOrNull()
                        if (ocid != null && !ocid.fromCache) {
                            externalOcidCalls++
                        }
                        cellOcidResult = ocid
                        if (ocid != null && ocid.latitude != null && ocid.longitude != null) {
                            persistOpenCellIdHitToRoom(tower, ocid, now)
                            resolvedStatus = CellTowerCheckStatus(
                                key = key,
                                state = if (downgrade2GForCell) CellTowerCheckState.DOWNGRADE_2G else CellTowerCheckState.VERIFIED,
                                providerLabel = "OpenCellID",
                                latitude = ocid.latitude,
                                longitude = ocid.longitude,
                                accuracyMeters = ocid.rangeMeters,
                                checkedProviders = checkedProviders.toList(),
                                checkedAtMs = now,
                                detail = ocid.message
                            )
                        }
                    }

                    val notFoundInChecked = resolvedStatus == null && checkedProviders.isNotEmpty()
                    val finalStatus = resolvedStatus ?: CellTowerCheckStatus(
                        key = key,
                        state = when {
                            downgrade2GForCell -> CellTowerCheckState.DOWNGRADE_2G
                            checkedProviders.isEmpty() -> CellTowerCheckState.SKIPPED_OFFLINE
                            else -> CellTowerCheckState.NOT_FOUND
                        },
                        checkedProviders = checkedProviders.toList(),
                        checkedAtMs = now,
                        detail = cellOcidResult?.message
                            ?: (cellHybridResult as? CellVerificationResult.UnknownSuspicious)?.reason
                            ?: ""
                    )
                    statuses[key] = finalStatus

                    if (finalStatus.state == CellTowerCheckState.VERIFIED) {
                        verifiedCount++
                        if (blacklistRegistry.missCount(key) > 0 ||
                            blacklistRegistry.clearAutoBlacklistIfOnlyProviderMiss(key)
                        ) {
                            blacklistRegistry.clearProviderMisses(key)
                            registryDirty = true
                        }
                    } else if (notFoundInChecked) {
                        unverifiedCount++
                        blacklistRegistry.recordProviderMiss(key)
                        registryDirty = true
                    }

                    if (cell.registered) {
                        if (cellHybridResult != null) {
                            servingHybridResult = cellHybridResult
                            servingHybridUnknown = cellHybridResult is CellVerificationResult.UnknownSuspicious &&
                                finalStatus.state != CellTowerCheckState.VERIFIED
                        }
                        if (cellOcidResult != null) {
                            servingOcidResult = cellOcidResult
                            servingOcidNotFound = cellOcidResult.notFoundInDatabase &&
                                finalStatus.state != CellTowerCheckState.VERIFIED
                        }
                    }

                    // 3. Evaluate Blacklist rules for this BS
                    val decision = CellBlacklistEvaluator.evaluate(
                        input = BlacklistEvaluationInput(
                            key = key,
                            technology = cell.technology,
                            signalDbm = cell.signalDbm,
                            isServing = cell.registered,
                            notFoundInCheckedProviders = notFoundInChecked,
                            downgrade2GDetected = downgrade2GForCell || (cell.registered && "RAT_DOWNGRADE_TO_2G" in findingCodes),
                            signalSpikeOrIsolationDetected = cell.registered &&
                                ("SIGNAL_SPIKE_ON_SWITCH" in findingCodes || "NEIGHBOR_ISOLATION_ANOMALY" in findingCodes),
                            unexpected2GInRegionDetected = cell.registered && "UNEXPECTED_2G_IN_REGION" in findingCodes,
                            consecutiveProviderMisses = blacklistRegistry.missCount(key)
                        ),
                        rules = rules,
                        alreadyBlacklisted = blacklistRegistry.isBlacklisted(key),
                        isTrusted = blacklistRegistry.isTrusted(key),
                        isRussian = isRussian
                    )
                    val hasOwnTowerCoords = finalStatus.latitude != null && finalStatus.longitude != null
                    val cellAnchor: SightingCoordinate? = when {
                        hasOwnTowerCoords -> SightingCoordinate(
                            latitude = finalStatus.latitude!!,
                            longitude = finalStatus.longitude!!,
                            accuracyMeters = finalStatus.accuracyMeters,
                            sourceLabel = finalStatus.providerLabel ?: "BS"
                        )
                        batchGpsLocation != null -> batchGpsLocation
                        else -> null
                    }
                    if (decision.newlyBlacklisted) {
                        blacklistRegistry.addOrUpdate(
                            key = key,
                            reasonCodes = decision.matchedRuleCodes,
                            reasonSummary = decision.reasonSummary,
                            nowMs = now,
                            manual = false,
                            latitude = cellAnchor?.latitude,
                            longitude = cellAnchor?.longitude,
                            accuracyMeters = cellAnchor?.accuracyMeters,
                            locationSource = cellAnchor?.sourceLabel
                        )
                        if (!hasOwnTowerCoords) scanBlacklistedWithoutOwnCoords += key
                        registryDirty = true
                        newlyBlacklistedCount++
                        val msg = UiText.get(
                            isRussian,
                            "Авто-ЧС: БС ${formatTowerKey(key)} добавлена (${decision.reasonSummary})",
                            "Auto-Blacklist: BS ${formatTowerKey(key)} added (${decision.reasonSummary})"
                        )
                        onEvent.record("CELL", msg)
                        if (rules.notifyOnBlacklistHit) {
                            onBlacklistAlert(msg)
                        }
                    } else if (decision.isBlacklistedNow) {
                        blacklistRegistry.recordHit(
                            key = key,
                            nowMs = now,
                            extraReasons = decision.matchedRuleCodes,
                            extraSummary = decision.reasonSummary,
                            latitude = cellAnchor?.latitude,
                            longitude = cellAnchor?.longitude,
                            accuracyMeters = cellAnchor?.accuracyMeters,
                            locationSource = cellAnchor?.sourceLabel
                        )
                        if (!hasOwnTowerCoords) scanBlacklistedWithoutOwnCoords += key
                        registryDirty = true
                        blacklistHitCount++
                        val msg = UiText.get(
                            isRussian,
                            "Обнаружена БС из чёрного списка (ЧС): ${formatTowerKey(key)}",
                            "Blacklisted base station detected: ${formatTowerKey(key)}"
                        )
                        onEvent.record("CELL", msg)
                        if (rules.notifyOnBlacklistHit) {
                            onBlacklistAlert(msg)
                        }
                    }
                }

                // Resolve the best sighting coordinate AFTER verifying all serving + neighbor cells in this scan:
                // GPS (if active) -> GPS-free offline RSSI triangulation across verified neighbors -> OS Network -> Room area fallback.
                val bestScanAnchor = resolveBestFakeBsAnchor(
                    cellsOverride = snapshot.cells,
                    statusesOverride = statuses,
                    cachedOsLocation = batchOsLocation
                )
                if (bestScanAnchor != null) {
                    // 1. Attach sighting coordinate to ALL NOT_FOUND / DOWNGRADE_2G statuses without own coordinates
                    //    so every suspicious/fake BS in this scan is plotted on the map immediately (even without GPS).
                    for ((k, st) in statuses.entries.toList()) {
                        if (st.latitude == null &&
                            (st.state == CellTowerCheckState.NOT_FOUND || st.state == CellTowerCheckState.DOWNGRADE_2G)
                        ) {
                            statuses[k] = st.copy(
                                latitude = bestScanAnchor.latitude,
                                longitude = bestScanAnchor.longitude,
                                accuracyMeters = bestScanAnchor.accuracyMeters,
                                providerLabel = st.providerLabel ?: bestScanAnchor.sourceLabel
                            )
                        }
                    }
                    // 2. Persist/upgrade sighting coordinates for ALL blacklisted BS seen in this scan without own tower coords.
                    for (key in scanBlacklistedWithoutOwnCoords) {
                        if (blacklistRegistry.updateCoordinatesIfBetter(
                                key = key,
                                latitude = bestScanAnchor.latitude,
                                longitude = bestScanAnchor.longitude,
                                accuracyMeters = bestScanAnchor.accuracyMeters,
                                locationSource = bestScanAnchor.sourceLabel
                            )
                        ) {
                            registryDirty = true
                        }
                    }
                }

                if (token !== sessionToken || activeLookupToken !== lookupToken) return@launch
                if (registryDirty) {
                    saveBlacklistRegistry(blacklistRegistry)
                }

                val updatedSnapshot = servingOcidResult?.let { ocidRes ->
                    state.value.snapshot.complete(snapshot, ocidRes)
                } ?: state.value.snapshot
                val updatedCount = runCatching { countCachedTowers() }.getOrDefault(state.value.cachedTowerCount)
                val finalFindings = recomputeFindings(
                    cells = updatedSnapshot.cells,
                    isRussian = isRussian,
                    regionProfile = state.value.activeRegion,
                    openCellIdNotFound = servingOcidNotFound || updatedSnapshot.result?.notFoundInDatabase == true,
                    hybridUnknownSuspicious = servingHybridUnknown,
                    statuses = statuses,
                    rules = rules
                )

                val summary = UiText.get(
                    isRussian,
                    "Проверено БС: ${statuses.size} · подтверждено: $verifiedCount · не найдено: $unverifiedCount" +
                        (if (newlyBlacklistedCount > 0) " · новых в ЧС: $newlyBlacklistedCount" else "") +
                        (if (blacklistHitCount > 0) " · совпадений с ЧС: $blacklistHitCount" else ""),
                    "Verified towers: ${statuses.size} · confirmed: $verifiedCount · not found: $unverifiedCount" +
                        (if (newlyBlacklistedCount > 0) " · newly blacklisted: $newlyBlacklistedCount" else "") +
                        (if (blacklistHitCount > 0) " · blacklist hits: $blacklistHitCount" else "")
                )

                state.value = state.value.copy(
                    snapshot = updatedSnapshot,
                    findings = finalFindings,
                    hybridResult = servingHybridResult ?: state.value.hybridResult,
                    hybridStatus = servingHybridResult?.let { formatHybridStatus(it, isRussian) } ?: state.value.hybridStatus,
                    openCellIdStatus = servingOcidResult?.message ?: state.value.openCellIdStatus,
                    cachedTowerCount = updatedCount,
                    cellCheckStatuses = statuses,
                    isBatchVerifyingCells = false,
                    batchVerifySummary = summary,
                    blacklistedCells = blacklistRegistry.blacklistedEntries,
                    trustedCells = blacklistRegistry.trustedKeys
                )
            } catch (cancelled: CancellationException) {
                if (token === sessionToken) {
                    state.value = state.value.copy(isBatchVerifyingCells = false)
                }
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken) {
                    state.value = state.value.copy(
                        isBatchVerifyingCells = false,
                        batchVerifySummary = UiText.get(
                            isRussian,
                            "Автопроверка БС завершилась с ошибкой.",
                            "Automatic tower verification failed."
                        )
                    )
                }
            }
        }
    }

    private fun evaluateLocalBlacklistRulesWithoutNetwork(
        cells: List<CellularDiagnostics.CellObservation>,
        findings: List<CellularRiskAnalyzer.Finding>,
        observedAtMs: Long,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        val rules = state.value.blacklistRules
        if (!rules.blacklistEnabled) return
        val findingCodes = findings.mapTo(mutableSetOf()) { it.code }
        var dirty = false
        for (cell in cells) {
            val key = toTowerKey(cell) ?: continue
            val decision = CellBlacklistEvaluator.evaluate(
                input = BlacklistEvaluationInput(
                    key = key,
                    technology = cell.technology,
                    signalDbm = cell.signalDbm,
                    isServing = cell.registered,
                    notFoundInCheckedProviders = false,
                    downgrade2GDetected = cell.registered && "RAT_DOWNGRADE_TO_2G" in findingCodes,
                    signalSpikeOrIsolationDetected = cell.registered &&
                        ("SIGNAL_SPIKE_ON_SWITCH" in findingCodes || "NEIGHBOR_ISOLATION_ANOMALY" in findingCodes),
                    unexpected2GInRegionDetected = cell.registered && "UNEXPECTED_2G_IN_REGION" in findingCodes,
                    consecutiveProviderMisses = blacklistRegistry.missCount(key)
                ),
                rules = rules,
                alreadyBlacklisted = blacklistRegistry.isBlacklisted(key),
                isTrusted = blacklistRegistry.isTrusted(key),
                isRussian = isRussian
            )
            if (decision.newlyBlacklisted) {
                blacklistRegistry.addOrUpdate(
                    key = key,
                    reasonCodes = decision.matchedRuleCodes,
                    reasonSummary = decision.reasonSummary,
                    nowMs = observedAtMs,
                    manual = false
                )
                dirty = true
                val msg = UiText.get(
                    isRussian,
                    "Авто-ЧС: БС ${formatTowerKey(key)} добавлена (${decision.reasonSummary})",
                    "Auto-Blacklist: BS ${formatTowerKey(key)} added (${decision.reasonSummary})"
                )
                onEvent.record("CELL", msg)
                if (rules.notifyOnBlacklistHit) onBlacklistAlert(msg)
            } else if (decision.isBlacklistedNow) {
                blacklistRegistry.recordHit(key, observedAtMs, decision.matchedRuleCodes, decision.reasonSummary)
                dirty = true
                val msg = UiText.get(
                    isRussian,
                    "Обнаружена БС из чёрного списка (ЧС): ${formatTowerKey(key)}",
                    "Blacklisted base station detected: ${formatTowerKey(key)}"
                )
                onEvent.record("CELL", msg)
                if (rules.notifyOnBlacklistHit) onBlacklistAlert(msg)
            }
        }
        if (dirty) {
            saveBlacklistRegistry(blacklistRegistry)
            publishBlacklistChange(isRussian)
            val missingCoordKeys = blacklistRegistry.blacklistedEntries
                .filter { !it.hasCoordinates || it.locationSource == "ROOM_AREA" || it.locationSource == "NEIGHBOR_BS" }
                .map { it.key }
            if (missingCoordKeys.isNotEmpty()) {
                val token = sessionToken
                viewModelScope.launch {
                    val anchor = resolveBestFakeBsAnchor(cellsOverride = cells) ?: return@launch
                    if (token !== sessionToken) return@launch
                    var updatedAny = false
                    for (k in missingCoordKeys) {
                        if (blacklistRegistry.updateCoordinatesIfBetter(
                                key = k,
                                latitude = anchor.latitude,
                                longitude = anchor.longitude,
                                accuracyMeters = anchor.accuracyMeters,
                                locationSource = anchor.sourceLabel
                            )
                        ) {
                            updatedAny = true
                        }
                    }
                    if (updatedAny) {
                        saveBlacklistRegistry(blacklistRegistry)
                        publishBlacklistChange(isRussian)
                    }
                }
            }
        }
    }

    private fun publishBlacklistChange(isRussian: Boolean) {
        val current = state.value
        val recomputed = recomputeFindings(
            cells = current.snapshot.cells,
            isRussian = isRussian,
            regionProfile = current.activeRegion,
            openCellIdNotFound = current.snapshot.result?.notFoundInDatabase == true,
            hybridUnknownSuspicious = current.hybridResult is CellVerificationResult.UnknownSuspicious,
            statuses = current.cellCheckStatuses,
            rules = current.blacklistRules
        )
        state.value = current.copy(
            findings = recomputed,
            blacklistedCells = blacklistRegistry.blacklistedEntries,
            trustedCells = blacklistRegistry.trustedKeys
        )
    }

    private fun recomputeFindings(
        cells: List<CellularDiagnostics.CellObservation>,
        isRussian: Boolean,
        regionProfile: CountryRadioProfile?,
        openCellIdNotFound: Boolean,
        hybridUnknownSuspicious: Boolean,
        statuses: Map<CellTowerKey, CellTowerCheckStatus>,
        rules: CellBlacklistRulesConfig
    ): List<CellularRiskAnalyzer.Finding> {
        val servingKeys = cells.filter { it.registered }.mapNotNull(::toTowerKey)
        val neighborKeys = cells.filterNot { it.registered }.mapNotNull(::toTowerKey)
        val blServing = rules.blacklistEnabled && servingKeys.any { blacklistRegistry.isBlacklisted(it) }
        val blNeighbors = if (rules.blacklistEnabled) neighborKeys.count { blacklistRegistry.isBlacklisted(it) } else 0
        val unverifiedNeighbors = neighborKeys.count { key ->
            statuses[key]?.state == CellTowerCheckState.NOT_FOUND
        }
        return CellularRiskAnalyzer.evaluate(
            current = cells.map(::toSample),
            previous = previousSnapshotCells.map(::toSample),
            isRussian = isRussian,
            regionProfile = regionProfile,
            openCellIdNotFound = openCellIdNotFound,
            hybridUnknownSuspicious = hybridUnknownSuspicious,
            blacklistedServingCell = blServing,
            blacklistedNeighborCount = blNeighbors,
            unverifiedNeighborCount = unverifiedNeighbors
        )
    }

    @MainThread
    fun lookupOpenCellId(
        unlocked: Boolean,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        val current = state.value
        if (!unlocked || current.isReadingCells || current.isLookingUpOpenCellId || current.openCellIdKey.isBlank()) {
            return
        }
        val request = current.snapshot
        val cell = request.serving
        if (cell == null) {
            state.value = current.copy(
                openCellIdStatus = UiText.get(
                    isRussian,
                    "Нет зарегистрированной соты с полным набором идентификаторов для запроса.",
                    "No registered cell has the complete set of identifiers required for a lookup."
                )
            )
            return
        }
        val token = sessionToken
        val activeLookupToken = lookupToken
        val submittedKey = current.openCellIdKey
        lastIsRussian = isRussian
        state.value = current.copy(
            openCellIdKey = if (shouldPersistApiKeys()) current.openCellIdKey else "",
            isLookingUpOpenCellId = true,
            openCellIdStatus = UiText.get(isRussian, "Запрос отправляется в OpenCellID…", "Sending request to OpenCellID…")
        )
        onEvent.record(
            "NETWORK",
            UiText.get(
                isRussian,
                "Пользователь запросил внешнюю сверку OpenCellID",
                "User requested an external OpenCellID lookup"
            )
        )
        externalLookupJob = viewModelScope.launch {
            try {
                val result = lookupCell(submittedKey, cell)
                if (token !== sessionToken || activeLookupToken !== lookupToken) return@launch
                val updatedSnapshot = state.value.snapshot.complete(request, result)
                val key = toTowerKey(cell)
                val updatedStatuses = state.value.cellCheckStatuses.toMutableMap()
                if (key != null && updatedSnapshot.result === result) {
                    if (result.latitude != null && result.longitude != null) {
                        toCellTower(cell)?.let { tower ->
                            persistOpenCellIdHitToRoom(tower, result, clockMs())
                        }
                        updatedStatuses[key] = CellTowerCheckStatus(
                            key = key,
                            state = CellTowerCheckState.VERIFIED,
                            providerLabel = "OpenCellID",
                            latitude = result.latitude,
                            longitude = result.longitude,
                            accuracyMeters = result.rangeMeters,
                            checkedProviders = listOf("OpenCellID"),
                            checkedAtMs = clockMs(),
                            detail = result.message
                        )
                        if (blacklistRegistry.clearAutoBlacklistIfOnlyProviderMiss(key)) {
                            saveBlacklistRegistry(blacklistRegistry)
                        }
                        blacklistRegistry.clearProviderMisses(key)
                    } else if (result.notFoundInDatabase) {
                        val anchor = resolveBestFakeBsAnchor(statusesOverride = updatedStatuses)
                        updatedStatuses[key] = CellTowerCheckStatus(
                            key = key,
                            state = CellTowerCheckState.NOT_FOUND,
                            providerLabel = anchor?.sourceLabel,
                            latitude = anchor?.latitude,
                            longitude = anchor?.longitude,
                            accuracyMeters = anchor?.accuracyMeters,
                            checkedProviders = listOf("OpenCellID"),
                            checkedAtMs = clockMs(),
                            detail = result.message
                        )
                        val misses = blacklistRegistry.recordProviderMiss(key)
                        val rules = state.value.blacklistRules
                        val decision = CellBlacklistEvaluator.evaluate(
                            input = BlacklistEvaluationInput(
                                key = key,
                                technology = cell.technology,
                                signalDbm = cell.signalDbm,
                                isServing = true,
                                notFoundInCheckedProviders = true,
                                consecutiveProviderMisses = misses
                            ),
                            rules = rules,
                            alreadyBlacklisted = blacklistRegistry.isBlacklisted(key),
                            isTrusted = blacklistRegistry.isTrusted(key),
                            isRussian = isRussian
                        )
                        if (decision.newlyBlacklisted) {
                            blacklistRegistry.addOrUpdate(
                                key = key,
                                reasonCodes = decision.matchedRuleCodes,
                                reasonSummary = decision.reasonSummary,
                                nowMs = clockMs(),
                                manual = false,
                                latitude = anchor?.latitude,
                                longitude = anchor?.longitude,
                                accuracyMeters = anchor?.accuracyMeters,
                                locationSource = anchor?.sourceLabel
                            )
                            saveBlacklistRegistry(blacklistRegistry)
                        } else if (decision.isBlacklistedNow) {
                            blacklistRegistry.recordHit(
                                key = key,
                                nowMs = clockMs(),
                                extraReasons = decision.matchedRuleCodes,
                                extraSummary = decision.reasonSummary,
                                latitude = anchor?.latitude,
                                longitude = anchor?.longitude,
                                accuracyMeters = anchor?.accuracyMeters,
                                locationSource = anchor?.sourceLabel
                            )
                            saveBlacklistRegistry(blacklistRegistry)
                        }
                    }
                }
                val updatedFindings = if (updatedSnapshot.result === result && updatedSnapshot.cells.isNotEmpty()) {
                    recomputeFindings(
                        cells = updatedSnapshot.cells,
                        isRussian = isRussian,
                        regionProfile = state.value.activeRegion,
                        openCellIdNotFound = result.notFoundInDatabase,
                        hybridUnknownSuspicious = state.value.hybridResult is CellVerificationResult.UnknownSuspicious,
                        statuses = updatedStatuses,
                        rules = state.value.blacklistRules
                    )
                } else {
                    state.value.findings
                }
                state.value = state.value.copy(
                    snapshot = updatedSnapshot,
                    findings = updatedFindings,
                    cellCheckStatuses = updatedStatuses,
                    blacklistedCells = blacklistRegistry.blacklistedEntries,
                    trustedCells = blacklistRegistry.trustedKeys,
                    openCellIdStatus = if (updatedSnapshot.result === result) result.message else state.value.openCellIdStatus,
                    isLookingUpOpenCellId = false
                )
                if (updatedSnapshot.result === result && result.notFoundInDatabase) {
                    onEvent.record(
                        "CELL",
                        UiText.get(
                            isRussian,
                            "Сота не найдена в OpenCellID (фактор сомнительной БС): ${cell.technology} CID=${cell.cellId ?: "?"}",
                            "Cell not found in OpenCellID (suspicious BS factor): ${cell.technology} CID=${cell.cellId ?: "?"}"
                        )
                    )
                }
            } catch (cancelled: CancellationException) {
                if (token === sessionToken && activeLookupToken === lookupToken) {
                    state.value = state.value.copy(isLookingUpOpenCellId = false)
                }
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken && activeLookupToken === lookupToken) {
                    state.value = state.value.copy(
                        isLookingUpOpenCellId = false,
                        openCellIdStatus = UiText.get(
                            isRussian,
                            "Не удалось связаться с OpenCellID. Проверьте сеть, ключ и лимит запросов.",
                            "Could not reach OpenCellID. Check the network, API key and request limit."
                        )
                    )
                }
            }
        }
    }

    @MainThread
    fun onOpenCellIdDisabled() {
        lookupToken = Any()
        externalLookupJob?.cancel()
        externalLookupJob = null
        batchVerifyJob?.cancel()
        batchVerifyJob = null
        clearLookupCache()
        val current = state.value
        val recomputedFindings = if (current.snapshot.cells.isEmpty()) {
            current.findings
        } else {
            recomputeFindings(
                cells = current.snapshot.cells,
                isRussian = lastIsRussian,
                regionProfile = current.activeRegion,
                openCellIdNotFound = false,
                hybridUnknownSuspicious = current.hybridResult is CellVerificationResult.UnknownSuspicious,
                statuses = current.cellCheckStatuses,
                rules = current.blacklistRules
            )
        }
        state.value = current.copy(
            snapshot = CellSnapshot(current.snapshot.cells),
            findings = recomputedFindings,
            openCellIdKey = if (shouldPersistApiKeys()) current.openCellIdKey else "",
            openCellIdStatus = null,
            isLookingUpOpenCellId = false,
            isBatchVerifyingCells = false
        )
    }

    @MainThread
    fun verifyServingTowerHybrid(
        unlocked: Boolean,
        isRussian: Boolean,
        allowNetwork: Boolean,
        onEvent: EventSink
    ) {
        val repo = hybridRepository ?: return
        val current = state.value
        if (!unlocked || current.isReadingCells || current.isVerifyingHybrid) return
        val serving = current.snapshot.serving
        val tower = serving?.let(::toCellTower)
        if (tower == null) {
            state.value = current.copy(
                hybridResult = null,
                hybridStatus = UiText.get(
                    isRussian,
                    "Нет обслуживающей соты с полными MCC/MNC/LAC/CID для гибридной проверки.",
                    "No serving cell with complete MCC/MNC/LAC/CID is available for hybrid verification."
                )
            )
            return
        }
        val token = sessionToken
        val submittedUnwiredToken = current.unwiredLabsToken.trim().takeIf { it.isNotEmpty() }
        val prevRadio = previousServingRadio
        val policy = current.autoVerifyConfig.effectiveForOffline(offlineOnly)
        lastIsRussian = isRussian
        state.value = current.copy(
            unwiredLabsToken = if (shouldPersistApiKeys()) current.unwiredLabsToken else "",
            isVerifyingHybrid = true,
            hybridStatus = UiText.get(
                isRussian,
                if (allowNetwork) "Проверка соты: Room → BeaconDB → Unwired Labs…" else "Проверка соты в локальной базе Room…",
                if (allowNetwork) "Verifying cell: Room → BeaconDB → Unwired Labs…" else "Verifying cell in local Room cache…"
            )
        )
        onEvent.record(
            "CELL",
            UiText.get(
                isRussian,
                if (allowNetwork) "Запрошена гибридная проверка соты (Room/BeaconDB/Unwired Labs)" else "Запрошена офлайн-проверка соты по базе Room",
                if (allowNetwork) "Hybrid cell verification requested (Room/BeaconDB/Unwired Labs)" else "Offline Room cell verification requested"
            )
        )
        hybridVerifyJob = viewModelScope.launch {
            try {
                val result = repo.verifyTowerWithProviders(
                    tower = tower,
                    previousRadioType = prevRadio,
                    unwiredLabsToken = if (policy.useUnwiredLabs) submittedUnwiredToken else null,
                    allowNetwork = allowNetwork && !offlineOnly,
                    useLocalCache = policy.useLocalRoomCache,
                    useBeaconDb = policy.useBeaconDb,
                    useUnwiredLabs = policy.useUnwiredLabs
                )
                if (token !== sessionToken) return@launch
                val updatedCount = runCatching { countCachedTowers() }.getOrDefault(state.value.cachedTowerCount)
                val updatedStatuses = state.value.cellCheckStatuses.toMutableMap()
                val servingKey = toTowerKey(serving)
                if (servingKey != null) {
                    val now = clockMs()
                    when (result) {
                        is CellVerificationResult.Verified -> {
                            updatedStatuses[servingKey] = CellTowerCheckStatus(
                                key = servingKey,
                                state = CellTowerCheckState.VERIFIED,
                                providerLabel = sourceLabel(result.source),
                                latitude = result.latitude,
                                longitude = result.longitude,
                                accuracyMeters = result.accuracyMeters,
                                checkedProviders = listOf(sourceLabel(result.source)),
                                checkedAtMs = now
                            )
                            if (blacklistRegistry.clearAutoBlacklistIfOnlyProviderMiss(servingKey)) {
                                saveBlacklistRegistry(blacklistRegistry)
                            }
                            blacklistRegistry.clearProviderMisses(servingKey)
                        }
                        is CellVerificationResult.UnknownSuspicious -> {
                            val anchor = resolveBestFakeBsAnchor(statusesOverride = updatedStatuses)
                            updatedStatuses[servingKey] = CellTowerCheckStatus(
                                key = servingKey,
                                state = CellTowerCheckState.NOT_FOUND,
                                providerLabel = anchor?.sourceLabel,
                                latitude = anchor?.latitude,
                                longitude = anchor?.longitude,
                                accuracyMeters = anchor?.accuracyMeters,
                                checkedProviders = listOf("Hybrid"),
                                checkedAtMs = now,
                                detail = result.reason
                            )
                            val misses = blacklistRegistry.recordProviderMiss(servingKey)
                            val rules = state.value.blacklistRules
                            val decision = CellBlacklistEvaluator.evaluate(
                                input = BlacklistEvaluationInput(
                                    key = servingKey,
                                    technology = serving.technology,
                                    signalDbm = serving.signalDbm,
                                    isServing = true,
                                    notFoundInCheckedProviders = true,
                                    consecutiveProviderMisses = misses
                                ),
                                rules = rules,
                                alreadyBlacklisted = blacklistRegistry.isBlacklisted(servingKey),
                                isTrusted = blacklistRegistry.isTrusted(servingKey),
                                isRussian = isRussian
                            )
                            if (decision.newlyBlacklisted) {
                                blacklistRegistry.addOrUpdate(
                                    key = servingKey,
                                    reasonCodes = decision.matchedRuleCodes,
                                    reasonSummary = decision.reasonSummary,
                                    nowMs = now,
                                    manual = false,
                                    latitude = anchor?.latitude,
                                    longitude = anchor?.longitude,
                                    accuracyMeters = anchor?.accuracyMeters,
                                    locationSource = anchor?.sourceLabel
                                )
                                saveBlacklistRegistry(blacklistRegistry)
                            } else if (decision.isBlacklistedNow) {
                                blacklistRegistry.recordHit(
                                    key = servingKey,
                                    nowMs = now,
                                    extraReasons = decision.matchedRuleCodes,
                                    extraSummary = decision.reasonSummary,
                                    latitude = anchor?.latitude,
                                    longitude = anchor?.longitude,
                                    accuracyMeters = anchor?.accuracyMeters,
                                    locationSource = anchor?.sourceLabel
                                )
                                saveBlacklistRegistry(blacklistRegistry)
                            }
                        }
                        is CellVerificationResult.Downgrade2GAlert -> {
                            val underlying = result.underlyingResult as? CellVerificationResult.Verified
                            val anchor = if (underlying != null) {
                                SightingCoordinate(
                                    latitude = underlying.latitude,
                                    longitude = underlying.longitude,
                                    accuracyMeters = underlying.accuracyMeters,
                                    sourceLabel = sourceLabel(underlying.source)
                                )
                            } else {
                                resolveBestFakeBsAnchor(statusesOverride = updatedStatuses)
                            }
                            updatedStatuses[servingKey] = CellTowerCheckStatus(
                                key = servingKey,
                                state = CellTowerCheckState.DOWNGRADE_2G,
                                providerLabel = anchor?.sourceLabel,
                                latitude = anchor?.latitude,
                                longitude = anchor?.longitude,
                                accuracyMeters = anchor?.accuracyMeters,
                                checkedProviders = listOf("Hybrid"),
                                checkedAtMs = now,
                                detail = "${result.previousRadioType} → GSM"
                            )
                        }
                    }
                }
                val updatedFindings = if (state.value.snapshot.cells.isNotEmpty()) {
                    recomputeFindings(
                        cells = state.value.snapshot.cells,
                        isRussian = isRussian,
                        regionProfile = state.value.activeRegion,
                        openCellIdNotFound = state.value.snapshot.result?.notFoundInDatabase == true,
                        hybridUnknownSuspicious = result is CellVerificationResult.UnknownSuspicious,
                        statuses = updatedStatuses,
                        rules = state.value.blacklistRules
                    )
                } else {
                    state.value.findings
                }
                state.value = state.value.copy(
                    hybridResult = result,
                    hybridStatus = formatHybridStatus(result, isRussian),
                    findings = updatedFindings,
                    cellCheckStatuses = updatedStatuses,
                    blacklistedCells = blacklistRegistry.blacklistedEntries,
                    trustedCells = blacklistRegistry.trustedKeys,
                    cachedTowerCount = updatedCount,
                    isVerifyingHybrid = false
                )
            } catch (cancelled: CancellationException) {
                if (token === sessionToken) {
                    state.value = state.value.copy(isVerifyingHybrid = false)
                }
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken) {
                    state.value = state.value.copy(
                        isVerifyingHybrid = false,
                        hybridStatus = UiText.get(
                            isRussian,
                            "Не удалось выполнить гибридную проверку соты.",
                            "Could not complete hybrid cell verification."
                        )
                    )
                }
            }
        }
    }

    @MainThread
    fun importCellDump(
        unlocked: Boolean,
        isRussian: Boolean,
        readLines: suspend () -> Sequence<String>,
        onEvent: EventSink
    ) {
        val repo = hybridRepository ?: return
        if (!unlocked || state.value.isImportingDump) return
        val token = sessionToken
        state.value = state.value.copy(
            isImportingDump = true,
            importStatus = UiText.get(isRussian, "Импорт дампа OpenCelliD / MLS в Room…", "Importing OpenCelliD / MLS dump into Room…")
        )
        dumpImportJob = viewModelScope.launch {
            try {
                val maxRows = limitsProvider().roomImportMaxRows
                val parsed = CellDumpParser.parseOpenCellIdCsv(
                    lines = readLines(),
                    importedAtMs = System.currentTimeMillis(),
                    maxRows = maxRows
                )
                if (parsed.records.isNotEmpty()) {
                    repo.importArchiveDump(parsed.records)
                }
                if (token !== sessionToken) return@launch
                val total = runCatching { countCachedTowers() }.getOrDefault(parsed.records.size)
                val status = if (parsed.records.isEmpty()) {
                    UiText.get(
                        isRussian,
                        "В файле не найдено корректных записей OpenCelliD/MLS (пропущено строк: ${parsed.skippedLines}).",
                        "No valid OpenCelliD/MLS records found in file (skipped lines: ${parsed.skippedLines})."
                    )
                } else {
                    val truncNote = if (parsed.truncated && maxRows != null) {
                        UiText.get(isRussian, " (достигнут лимит $maxRows)", " (capped at $maxRows)")
                    } else ""
                    UiText.get(
                        isRussian,
                        "Импортировано вышек: ${parsed.records.size}$truncNote · всего в Room: $total",
                        "Imported towers: ${parsed.records.size}$truncNote · total in Room: $total"
                    )
                }
                state.value = state.value.copy(
                    cachedTowerCount = total,
                    importStatus = status,
                    isImportingDump = false
                )
                onEvent.record(
                    "CELL",
                    UiText.get(isRussian, "Импорт офлайн-дампа сот: ${parsed.records.size}", "Offline cell dump imported: ${parsed.records.size}")
                )
            } catch (cancelled: CancellationException) {
                if (token === sessionToken) {
                    state.value = state.value.copy(isImportingDump = false)
                }
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken) {
                    state.value = state.value.copy(
                        isImportingDump = false,
                        importStatus = UiText.get(
                            isRussian,
                            "Не удалось импортировать файл дампа.",
                            "Could not import the dump file."
                        )
                    )
                }
            }
        }
    }

    @MainThread
    fun clearLocalCellCaches(
        unlocked: Boolean,
        isRussian: Boolean,
        onEvent: EventSink
    ) {
        if (!unlocked || state.value.isImportingDump || state.value.isVerifyingHybrid) return
        val token = sessionToken
        baselineTracker.clear()
        changeTimeline.clear()
        saveBaseline("")
        clearLookupCache()
        viewModelScope.launch {
            runCatching { clearCachedTowers() }
            if (token === sessionToken) {
                state.value = state.value.copy(
                    baselineAssessment = null,
                    trackedBaselineCount = 0,
                    timeline = emptyList(),
                    cachedTowerCount = 0,
                    hybridResult = null,
                    hybridStatus = null,
                    cellCheckStatuses = emptyMap(),
                    batchVerifySummary = null,
                    importStatus = UiText.get(
                        isRussian,
                        "Локальный кэш сот, база Room и история знакомых БС очищены.",
                        "Local cell cache, Room database and familiar-tower baseline cleared."
                    )
                )
                onEvent.record(
                    "CELL",
                    UiText.get(isRussian, "Пользователь очистил локальный кэш сот и базу знакомых БС", "User cleared local cell cache and familiar-tower baseline")
                )
            }
        }
    }

    @MainThread
    fun onLocked() {
        sessionToken = Any()
        lookupToken = Any()
        cellReadJob?.cancel()
        cellReadJob = null
        externalLookupJob?.cancel()
        externalLookupJob = null
        hybridVerifyJob?.cancel()
        hybridVerifyJob = null
        batchVerifyJob?.cancel()
        batchVerifyJob = null
        dumpImportJob?.cancel()
        dumpImportJob = null
        areaLookupJob?.cancel()
        areaLookupJob = null
        lastAutoAreaCenter = null
        previousServingRadio = null
        previousSnapshotCells = emptyList()
        changeTimeline.clear()
        clearLookupCache()
        val keepKeysInRam = !shouldClearRamOnLock()
        state.value = CellularUiState(
            permissionGranted = state.value.permissionGranted,
            openCellIdKey = if (keepKeysInRam) state.value.openCellIdKey else "",
            unwiredLabsToken = if (keepKeysInRam) state.value.unwiredLabsToken else "",
            cachedTowerCount = state.value.cachedTowerCount,
            trackedBaselineCount = baselineTracker.size,
            autoVerifyConfig = state.value.autoVerifyConfig,
            blacklistRules = state.value.blacklistRules,
            blacklistedCells = blacklistRegistry.blacklistedEntries,
            trustedCells = blacklistRegistry.trustedKeys
        )
    }

    override fun onCleared() {
        sessionToken = Any()
        lookupToken = Any()
        clearLookupCache()
        state.value = CellularUiState()
        super.onCleared()
    }

    internal fun toTowerKey(cell: CellularDiagnostics.CellObservation): CellTowerKey? {
        val mcc = cell.mcc?.takeIf { it.isNotBlank() } ?: return null
        val mnc = cell.mnc?.takeIf { it.isNotBlank() } ?: return null
        val area = cell.areaCode?.takeIf { it >= 0L } ?: return null
        val cid = cell.cellId?.takeIf { it >= 0L } ?: return null
        return CellTowerKey(
            technology = cell.technology,
            mcc = mcc,
            mnc = mnc,
            areaCode = area,
            cellId = cid
        )
    }

    private suspend fun resolveBestFakeBsAnchor(
        cellsOverride: List<CellularDiagnostics.CellObservation>? = null,
        statusesOverride: Map<CellTowerKey, CellTowerCheckStatus>? = null,
        cachedOsLocation: SightingCoordinate? = null
    ): SightingCoordinate? {
        // 1. Primary GPS-free mode: offline RSSI-weighted cell triangulation across verified cells + Room cache
        val tri = runCatching {
            estimateTriangulatedPositionOffline(
                statusesOverride = statusesOverride,
                cellsOverride = cellsOverride
            )
        }.getOrNull()
        if (tri != null) {
            return SightingCoordinate(
                latitude = tri.latitude,
                longitude = tri.longitude,
                accuracyMeters = tri.accuracyMeters,
                sourceLabel = "TRIANGULATION"
            )
        }
        // 2. Verified neighbor BS in the same scan (purely cellular, zero GPS)
        val activeStatuses = statusesOverride ?: state.value.cellCheckStatuses
        activeStatuses.values.firstOrNull {
            it.state == CellTowerCheckState.VERIFIED && it.latitude != null && it.longitude != null
        }?.let { nb ->
            return SightingCoordinate(
                latitude = nb.latitude!!,
                longitude = nb.longitude!!,
                accuracyMeters = nb.accuracyMeters,
                sourceLabel = "NEIGHBOR_BS"
            )
        }
        // 3. Optional OS network/GPS fallback if enabled by user
        val osLoc = cachedOsLocation ?: runCatching { resolveSightingLocation() }.getOrNull()
        if (osLoc != null) {
            return osLoc
        }
        // 4. Last-resort purely offline Room area fallback
        return runCatching { resolveLastResortAreaLocation() }.getOrNull()
    }

    suspend fun estimateTriangulatedPositionOffline(
        statusesOverride: Map<CellTowerKey, CellTowerCheckStatus>? = null,
        cellsOverride: List<CellularDiagnostics.CellObservation>? = null
    ): TriangulatedFix? {
        val current = state.value
        val activeCells = cellsOverride ?: current.snapshot.cells
        val activeStatuses = statusesOverride ?: current.cellCheckStatuses
        val anchors = mutableListOf<ObservedTowerAnchor>()
        for (cell in activeCells) {
            val key = toTowerKey(cell) ?: continue
            val status = activeStatuses[key]
            // Exclude unverified/fake/blacklisted towers from triangulation geometry anchors
            if (status?.state == CellTowerCheckState.NOT_FOUND || blacklistRegistry.isBlacklisted(key)) {
                continue
            }
            val statusLat = status?.latitude
            val statusLon = status?.longitude
            val ocidRes = current.snapshot.result
            val ocidLat = ocidRes?.latitude
            val ocidLon = ocidRes?.longitude
            val coords: Triple<Double, Double, Int?>? = when {
                statusLat != null && statusLon != null ->
                    Triple(statusLat, statusLon, status.accuracyMeters)
                cell.registered && current.hybridResult is CellVerificationResult.Verified -> {
                    val v = current.hybridResult
                    Triple(v.latitude, v.longitude, v.accuracyMeters)
                }
                cell.registered && ocidLat != null && ocidLon != null ->
                    Triple(ocidLat, ocidLon, ocidRes.rangeMeters)
                else -> runCatching { findRoomTowerCoords(key) }.getOrNull()
            }
            if (coords != null) {
                anchors += ObservedTowerAnchor(
                    key = key,
                    latitude = coords.first,
                    longitude = coords.second,
                    signalDbm = cell.signalDbm,
                    accuracyMeters = coords.third,
                    isServing = cell.registered
                )
            }
        }
        return CellTriangulationEngine.estimatePosition(anchors)
    }

    private suspend fun persistOpenCellIdHitToRoom(
        tower: CellTower,
        result: OpenCellIdLookup.Result,
        nowMs: Long
    ) {
        val repo = hybridRepository ?: return
        if (!shouldPersistOpenCellIdOffline()) return
        val lat = result.latitude ?: return
        val lon = result.longitude ?: return
        runCatching {
            repo.importArchiveDump(
                listOf(
                    dev.sentinel.android.cell.CachedCellTowerRecord(
                        mcc = tower.mcc,
                        mnc = tower.mnc,
                        lac = tower.lac,
                        cid = tower.cid,
                        radioType = tower.radioType,
                        latitude = lat,
                        longitude = lon,
                        accuracyMeters = result.rangeMeters,
                        source = "OPEN_CELL_ID",
                        updatedAtMs = nowMs
                    )
                )
            )
        }
    }

    private fun toCellTower(cell: CellularDiagnostics.CellObservation): CellTower? {
        val mcc = cell.mcc?.toIntOrNull()?.takeIf { it in 0..999 } ?: return null
        val mnc = cell.mnc?.toIntOrNull()?.takeIf { it in 0..999 } ?: return null
        val lac = cell.areaCode?.takeIf { it in 0..Int.MAX_VALUE }?.toInt() ?: return null
        val cid = cell.cellId?.takeIf { it >= 0L } ?: return null
        return CellTower(
            mcc = mcc,
            mnc = mnc,
            lac = lac,
            cid = cid,
            radioType = toCellRadioType(cell.technology),
            dbm = cell.signalDbm
        )
    }

    private fun toCellRadioType(technology: String): CellRadioType = when (technology.uppercase()) {
        "GSM" -> CellRadioType.GSM
        "WCDMA", "UMTS", "TD-SCDMA" -> CellRadioType.WCDMA
        "LTE" -> CellRadioType.LTE
        "NR (5G)", "NR" -> CellRadioType.NR
        "CDMA" -> CellRadioType.CDMA
        else -> CellRadioType.UNKNOWN
    }

    private fun sourceLabel(source: CellVerificationSource): String = when (source) {
        CellVerificationSource.LOCAL_ROOM_CACHE -> "Room"
        CellVerificationSource.BEACON_DB -> "BeaconDB"
        CellVerificationSource.UNWIRED_LABS -> "Unwired Labs"
    }

    private fun formatTowerKey(key: CellTowerKey): String =
        "${key.technology} ${key.mcc}/${key.mnc} LAC=${key.areaCode} CID=${key.cellId}"

    private fun formatHybridStatus(result: CellVerificationResult, isRussian: Boolean): String = when (result) {
        is CellVerificationResult.Verified -> {
            val sourceLabel = when (result.source) {
                CellVerificationSource.LOCAL_ROOM_CACHE -> UiText.get(isRussian, "локальный кэш Room", "local Room cache")
                CellVerificationSource.BEACON_DB -> "BeaconDB"
                CellVerificationSource.UNWIRED_LABS -> "Unwired Labs"
            }
            val acc = result.accuracyMeters?.let { "±$it ${if (isRussian) "м" else "m"}" } ?: ""
            UiText.get(
                isRussian,
                "Подтверждено ($sourceLabel): ${"%.4f".format(java.util.Locale.US, result.latitude)}, ${"%.4f".format(java.util.Locale.US, result.longitude)} $acc".trim(),
                "Verified ($sourceLabel): ${"%.4f".format(java.util.Locale.US, result.latitude)}, ${"%.4f".format(java.util.Locale.US, result.longitude)} $acc".trim()
            )
        }
        is CellVerificationResult.UnknownSuspicious -> UiText.get(
            isRussian,
            "Неизвестная базовая станция (требует внимания): ${result.reason}",
            "Unknown / suspicious tower: ${result.reason}"
        )
        is CellVerificationResult.Downgrade2GAlert -> UiText.get(
            isRussian,
            "Тревога сброса в 2G: переход ${result.previousRadioType} → GSM!",
            "2G downgrade alert: ${result.previousRadioType} → GSM!"
        )
    }

    private fun toSample(cell: CellularDiagnostics.CellObservation) = CellularRiskAnalyzer.CellSample(
        technology = cell.technology,
        registered = cell.registered,
        identity = cell.identity,
        signalDbm = cell.signalDbm,
        mcc = cell.mcc,
        mnc = cell.mnc,
        areaCode = cell.areaCode,
        cellId = cell.cellId,
        ageSeconds = cell.ageSeconds,
        channelNumber = cell.channelNumber
    )

    companion object {
        private const val MAX_API_KEY_LENGTH = 256
        internal const val AUTO_AREA_RELOAD_DISTANCE_METERS = 1_200.0
    }
}
