package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sentinel.android.cell.CellBaselineTracker
import dev.sentinel.android.cell.CellChangeTimeline
import dev.sentinel.android.cell.CellDumpParser
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellRepository
import dev.sentinel.android.cell.CellTower
import dev.sentinel.android.cell.CellTowerKey
import dev.sentinel.android.cell.CellVerificationResult
import dev.sentinel.android.cell.CellVerificationSource
import dev.sentinel.android.cell.FamiliarCellRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns local cellular diagnostics and optional OpenCellID / hybrid lookup state across configuration changes.
 * Locking cancels in-flight operations, clears observations, API keys and cache, and invalidates late results.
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
    private val loadSavedApiKeys: () -> StoredApiKeys = { StoredApiKeys() },
    private val saveApiKeys: (StoredApiKeys) -> Unit = {}
) : ViewModel() {
    private val baselineTracker = CellBaselineTracker(
        initialRecords = loadBaseline(),
        maxEntries = limitsProvider().baselineMaxEntries,
        retentionMs = limitsProvider().baselineRetentionMs
    )
    private val changeTimeline = CellChangeTimeline(maxEntries = limitsProvider().baselineMaxEntries)
    private val state = MutableStateFlow(CellularUiState(trackedBaselineCount = baselineTracker.size))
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
    private var dumpImportJob: Job? = null
    private var previousServingRadio: CellRadioType? = null
    private var previousSnapshotCells: List<CellularDiagnostics.CellObservation> = emptyList()
    private var lastIsRussian: Boolean = true

    init {
        if (persistApiKeys) {
            val saved = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            state.value = state.value.copy(
                openCellIdKey = saved.openCellIdKey,
                unwiredLabsToken = saved.unwiredLabsToken
            )
        }
        refreshCachedTowerCount()
    }

    @MainThread
    fun reloadSavedApiKeys() {
        if (!persistApiKeys) return
        val saved = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
        state.value = state.value.copy(
            openCellIdKey = saved.openCellIdKey,
            unwiredLabsToken = saved.unwiredLabsToken
        )
    }

    @MainThread
    fun clearSavedApiKeys() {
        state.value = state.value.copy(
            openCellIdKey = "",
            unwiredLabsToken = ""
        )
        if (persistApiKeys) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(current.copy(openCellIdKey = "", unwiredLabsToken = ""))
        }
    }

    @MainThread
    fun refreshCachedTowerCount() {
        val token = sessionToken
        viewModelScope.launch {
            val count = runCatching { countCachedTowers() }.getOrDefault(0)
            if (token === sessionToken) {
                state.value = state.value.copy(cachedTowerCount = count)
            }
        }
    }

    @MainThread
    fun onUnwiredLabsTokenChanged(value: String) {
        if (state.value.isVerifyingHybrid) return
        val trimmed = value.take(MAX_API_KEY_LENGTH)
        state.value = state.value.copy(unwiredLabsToken = trimmed)
        if (persistApiKeys) {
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
        if (persistApiKeys) {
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
                openCellIdStatus = null
            )
        }
    }

    @MainThread
    fun onRegionPreferenceChanged(regionPreference: String, isRussian: Boolean) {
        lastIsRussian = isRussian
        val cells = state.value.snapshot.cells
        val servingMcc = cells.firstOrNull { it.registered }?.mcc
        val profile = ModuleConfig(regionPreference = regionPreference).resolveRegion(servingMcc)
        val findings = if (cells.isEmpty()) state.value.findings else CellularRiskAnalyzer.evaluate(
            current = cells.map(::toSample),
            previous = previousSnapshotCells.map(::toSample),
            isRussian = isRussian,
            regionProfile = profile,
            openCellIdNotFound = state.value.snapshot.result?.notFoundInDatabase == true,
            hybridUnknownSuspicious = state.value.hybridResult is CellVerificationResult.UnknownSuspicious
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
        state.value = state.value.copy(
            isReadingCells = true,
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
                val findings = CellularRiskAnalyzer.evaluate(
                    current = result.cells.map(::toSample),
                    previous = previous.map(::toSample),
                    isRussian = isRussian,
                    regionProfile = regionProfile
                )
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
                state.value = state.value.copy(
                    cellStatus = result.status,
                    snapshot = CellSnapshot(result.cells),
                    findings = findings,
                    cipherAssessment = cipherAssessment,
                    activeRegion = regionProfile,
                    baselineAssessment = baselineAssessment,
                    trackedBaselineCount = baselineTracker.size,
                    timeline = changeTimeline.snapshot(),
                    openCellIdStatus = null,
                    hybridResult = null,
                    hybridStatus = null,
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
            openCellIdKey = if (persistApiKeys) current.openCellIdKey else "",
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
                val updatedFindings = if (updatedSnapshot.result === result && updatedSnapshot.cells.isNotEmpty()) {
                    CellularRiskAnalyzer.evaluate(
                        current = updatedSnapshot.cells.map(::toSample),
                        previous = previousSnapshotCells.map(::toSample),
                        isRussian = isRussian,
                        regionProfile = state.value.activeRegion,
                        openCellIdNotFound = result.notFoundInDatabase,
                        hybridUnknownSuspicious = state.value.hybridResult is CellVerificationResult.UnknownSuspicious
                    )
                } else {
                    state.value.findings
                }
                state.value = state.value.copy(
                    snapshot = updatedSnapshot,
                    findings = updatedFindings,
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
        clearLookupCache()
        val current = state.value
        val recomputedFindings = if (current.snapshot.cells.isEmpty()) {
            current.findings
        } else {
            CellularRiskAnalyzer.evaluate(
                current = current.snapshot.cells.map(::toSample),
                previous = previousSnapshotCells.map(::toSample),
                isRussian = lastIsRussian,
                regionProfile = current.activeRegion,
                openCellIdNotFound = false,
                hybridUnknownSuspicious = current.hybridResult is CellVerificationResult.UnknownSuspicious
            )
        }
        state.value = current.copy(
            snapshot = CellSnapshot(current.snapshot.cells),
            findings = recomputedFindings,
            openCellIdKey = if (persistApiKeys) current.openCellIdKey else "",
            openCellIdStatus = null,
            isLookingUpOpenCellId = false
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
        lastIsRussian = isRussian
        state.value = current.copy(
            unwiredLabsToken = if (persistApiKeys) current.unwiredLabsToken else "",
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
                val result = repo.verifyTower(
                    tower = tower,
                    previousRadioType = prevRadio,
                    unwiredLabsToken = submittedUnwiredToken,
                    allowNetwork = allowNetwork
                )
                if (token !== sessionToken) return@launch
                val updatedCount = runCatching { countCachedTowers() }.getOrDefault(state.value.cachedTowerCount)
                val updatedFindings = if (state.value.snapshot.cells.isNotEmpty()) {
                    CellularRiskAnalyzer.evaluate(
                        current = state.value.snapshot.cells.map(::toSample),
                        previous = previousSnapshotCells.map(::toSample),
                        isRussian = isRussian,
                        regionProfile = state.value.activeRegion,
                        openCellIdNotFound = state.value.snapshot.result?.notFoundInDatabase == true,
                        hybridUnknownSuspicious = result is CellVerificationResult.UnknownSuspicious
                    )
                } else {
                    state.value.findings
                }
                state.value = state.value.copy(
                    hybridResult = result,
                    hybridStatus = formatHybridStatus(result, isRussian),
                    findings = updatedFindings,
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
        dumpImportJob?.cancel()
        dumpImportJob = null
        previousServingRadio = null
        previousSnapshotCells = emptyList()
        changeTimeline.clear()
        clearLookupCache()
        state.value = CellularUiState(
            permissionGranted = state.value.permissionGranted,
            cachedTowerCount = state.value.cachedTowerCount,
            trackedBaselineCount = baselineTracker.size
        )
    }

    override fun onCleared() {
        sessionToken = Any()
        lookupToken = Any()
        clearLookupCache()
        state.value = CellularUiState()
        super.onCleared()
    }

    private fun toTowerKey(cell: CellularDiagnostics.CellObservation): CellTowerKey? {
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
    }
}
