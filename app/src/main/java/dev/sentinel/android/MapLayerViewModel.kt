package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.sentinel.android.cell.ObservationConfidenceLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class MapLayerViewModel(
    private val fetchSingleFix: suspend () -> MapPin?,
    private val loadRoomTowers: suspend (Int?) -> List<MapPin> = { emptyList() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val persistApiKeys: Boolean = false,
    private val shouldPersistApiKeys: () -> Boolean = { persistApiKeys },
    private val shouldClearRamOnLock: () -> Boolean = { true },
    private val loadSavedApiKeys: () -> StoredApiKeys = { StoredApiKeys() },
    private val saveApiKeys: (StoredApiKeys) -> Unit = {}
) : ViewModel() {
    private val state = MutableStateFlow(
        MapLayerUiState(
            userProviderApiKey = if (shouldPersistApiKeys()) {
                runCatching { loadSavedApiKeys().mapProviderApiKey }.getOrDefault("")
            } else ""
        )
    )
    val uiState: StateFlow<MapLayerUiState> = state.asStateFlow()
    private var fixJob: Job? = null
    private var sessionToken = Any()

    @MainThread
    fun reloadSavedApiKey() {
        if (!shouldPersistApiKeys()) return
        val key = runCatching { loadSavedApiKeys().mapProviderApiKey }.getOrDefault("")
        state.value = state.value.copy(userProviderApiKey = key)
    }

    @MainThread
    fun applySavedApiKey(value: String) {
        val trimmed = value.trim().take(256)
        state.value = state.value.copy(userProviderApiKey = trimmed)
        if (shouldPersistApiKeys()) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(current.copy(mapProviderApiKey = trimmed))
        }
    }

    @MainThread
    fun selectProvider(provider: MapProvider) {
        state.value = state.value.copy(
            provider = provider,
            userProviderApiKey = if (shouldPersistApiKeys()) state.value.userProviderApiKey else ""
        )
    }

    @MainThread
    fun cycleProvider() {
        selectProvider(state.value.provider.next())
    }

    @MainThread
    fun onUserProviderApiKeyChanged(value: String) {
        val trimmed = value.take(256)
        state.value = state.value.copy(userProviderApiKey = trimmed)
        if (shouldPersistApiKeys()) {
            val current = runCatching { loadSavedApiKeys() }.getOrDefault(StoredApiKeys())
            saveApiKeys(current.copy(mapProviderApiKey = trimmed))
        }
    }

    @MainThread
    fun cycleMaxAnnotations() {
        val options = MapLayerUiState.ANNOTATION_CAP_OPTIONS
        val idx = options.indexOf(state.value.maxAnnotations)
        val nextCap = if (idx < 0) options.first() else options[(idx + 1) % options.size]
        val trimmed = if (nextCap != null) state.value.pins.takeLast(nextCap) else state.value.pins
        state.value = state.value.copy(maxAnnotations = nextCap, pins = trimmed)
    }

    @MainThread
    fun requestSingleLocationFix(unlocked: Boolean, isRussian: Boolean, onEvent: EventSink) {
        if (!unlocked || state.value.isRequestingFix) return
        val token = sessionToken
        state.value = state.value.copy(
            isRequestingFix = true,
            status = UiText.get(isRussian, "Запрос разовой координаты (без фонового слежения)…", "Requesting single location fix (no background tracking)…")
        )
        fixJob = viewModelScope.launch {
            try {
                val fix = fetchSingleFix()
                if (token !== sessionToken) return@launch
                if (fix == null) {
                    state.value = state.value.copy(
                        isRequestingFix = false,
                        status = UiText.get(
                            isRussian,
                            "Координаты недоступны (нет разрешения или последний фикс отсутствует).",
                            "Location unavailable (missing permission or no cached provider fix)."
                        )
                    )
                } else {
                    state.value = state.value.copy(
                        isRequestingFix = false,
                        currentLocationPin = fix,
                        status = UiText.get(
                            isRussian,
                            "Точка обновлена (точность ±${fix.accuracyMeters ?: "?"} м). Фоновое слежение выключено.",
                            "Location updated (accuracy ±${fix.accuracyMeters ?: "?"} m). Background tracking remains off."
                        )
                    )
                    onEvent.record(
                        "MAP",
                        UiText.get(isRussian, "Пользователь запросил разовую координату для слоя карты", "User requested a single location fix for the map layer")
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token === sessionToken) {
                    state.value = state.value.copy(
                        isRequestingFix = false,
                        status = UiText.get(isRussian, "Не удалось получить координату.", "Could not read location.")
                    )
                }
            }
        }
    }

    @MainThread
    fun setShowSafeTowers(enabled: Boolean) {
        state.value = state.value.copy(filters = state.value.filters.copy(showSafeTowers = enabled))
    }

    @MainThread
    fun setShowDangerousTowers(enabled: Boolean) {
        state.value = state.value.copy(filters = state.value.filters.copy(showDangerousTowers = enabled))
    }

    @MainThread
    fun setShowUserAnnotations(enabled: Boolean) {
        state.value = state.value.copy(filters = state.value.filters.copy(showUserAnnotations = enabled))
    }

    @MainThread
    fun loadCachedTowersFromRoom(unlocked: Boolean, isRussian: Boolean, silent: Boolean = false) {
        if (!unlocked) return
        val token = sessionToken
        viewModelScope.launch {
            val loaded = runCatching { loadRoomTowers(state.value.maxAnnotations) }.getOrDefault(emptyList())
            if (token !== sessionToken) return@launch
            if (loaded.isEmpty()) {
                if (!silent) {
                    state.value = state.value.copy(
                        status = UiText.get(
                            isRussian,
                            "В локальной базе Room пока нет сохранённых координат БС.",
                            "No cached tower coordinates found in local Room database yet."
                        )
                    )
                }
            } else {
                val loadedById = loaded.associateBy { it.id }
                val loadedRoomNormKeys = loaded.mapNotNull { pin ->
                    if (pin.id.startsWith("room_")) pin.id.removePrefix("room_") else null
                }.toHashSet()
                val retainedExisting = state.value.pins.filterNot { existing ->
                    existing.id in loadedById ||
                        (existing.id.startsWith("bl_") && existing.id.removePrefix("bl_") in loadedRoomNormKeys)
                }
                val cap = state.value.maxAnnotations
                val merged = (retainedExisting + loaded)
                    .let { if (cap != null) it.takeLast(cap) else it }
                val nextStatus = if (silent) {
                    state.value.status
                } else {
                    UiText.get(
                        isRussian,
                        "Загружено БС на карту: ${loaded.size} (неопасных: ${loaded.count { it.towerRisk != MapTowerRisk.SUSPICIOUS_DANGEROUS }}, опасных/ЧС/2G: ${loaded.count { it.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS }}).",
                        "Loaded towers to map: ${loaded.size} (safe: ${loaded.count { it.towerRisk != MapTowerRisk.SUSPICIOUS_DANGEROUS }}, dangerous/BL/2G: ${loaded.count { it.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS }})."
                    )
                }
                state.value = state.value.copy(
                    pins = merged,
                    status = nextStatus
                )
            }
        }
    }

    @MainThread
    fun attachCellObservationPin(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Int?,
        label: String,
        risk: MapTowerRisk = MapTowerRisk.SAFE_VERIFIED,
        pinId: String = "cell_${clockMs()}"
    ) {
        val pin = MapPin(
            id = pinId,
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters,
            kind = MapPinKind.CELL_OBSERVATION,
            label = label,
            timestampMs = clockMs(),
            confidence = if (risk == MapTowerRisk.SUSPICIOUS_DANGEROUS) {
                ObservationConfidenceLevel.LOW
            } else {
                ObservationConfidenceLevel.MEDIUM
            },
            towerRisk = risk
        )
        val withoutDup = state.value.pins.filterNot { it.id == pinId }
        val cap = state.value.maxAnnotations
        val updated = (withoutDup + pin).let { if (cap != null) it.takeLast(cap) else it }
        state.value = state.value.copy(pins = updated)
    }

    /**
     * Replaces live estimated PCI/PSC radio-neighbor pins (cells without modem CID/TAC) without
     * touching or evicting real verified/blacklisted/Room/user pins.
     */
    @MainThread
    fun replaceEstimatedNeighborPins(estimatedPins: List<MapPin>) {
        val realPins = state.value.pins.filterNot { it.isEstimatedNeighbor }
        val cap = state.value.maxAnnotations
        val boundedEstimated = if (cap != null) {
            val roomLeft = (cap - realPins.size).coerceAtLeast(0)
            estimatedPins.take(roomLeft)
        } else {
            estimatedPins
        }
        val next = realPins + boundedEstimated
        if (next != state.value.pins) {
            state.value = state.value.copy(pins = next)
        }
    }

    @MainThread
    fun addAnnotationAtCurrentFix(label: String, isRussian: Boolean) {
        val fix = state.value.currentLocationPin
        if (fix == null) {
            state.value = state.value.copy(
                status = UiText.get(isRussian, "Сначала запросите разовую координату или импортируйте GeoJSON.", "Request a single location fix or import GeoJSON first.")
            )
            return
        }
        val pin = MapPin(
            id = "note_${clockMs()}",
            latitude = fix.latitude,
            longitude = fix.longitude,
            accuracyMeters = fix.accuracyMeters,
            kind = MapPinKind.USER_ANNOTATION,
            label = label.ifBlank { if (isRussian) "Метка" else "Pin" },
            timestampMs = clockMs(),
            confidence = fix.confidence
        )
        appendPin(pin)
        state.value = state.value.copy(
            status = UiText.get(isRussian, "Метка добавлена на локальный слой карты.", "Annotation added to local map layer.")
        )
    }

    @MainThread
    fun importGeoJson(rawText: String, isRussian: Boolean) {
        val imported = MapGeoJsonCodec.importGeoJsonPoints(
            rawText = rawText,
            importedAtMs = clockMs(),
            maxPoints = state.value.maxAnnotations
        )
        if (imported.isEmpty()) {
            state.value = state.value.copy(
                status = UiText.get(isRussian, "В GeoJSON не найдено корректных точек.", "No valid GeoJSON points found.")
            )
            return
        }
        val cap = state.value.maxAnnotations
        val merged = (state.value.pins + imported).let { if (cap != null) it.takeLast(cap) else it }
        state.value = state.value.copy(
            pins = merged,
            status = UiText.get(
                isRussian,
                "Импортировано точек OSM/GeoJSON: ${imported.size} (всего на слое: ${merged.size}).",
                "Imported OSM/GeoJSON points: ${imported.size} (total on layer: ${merged.size})."
            )
        )
    }

    @MainThread
    fun clearPins(isRussian: Boolean) {
        state.value = state.value.copy(
            pins = emptyList(),
            currentLocationPin = null,
            status = UiText.get(isRussian, "Локальные метки карты очищены.", "Local map pins cleared.")
        )
    }

    @MainThread
    fun focusJournalEventPin(pin: MapPin, isRussian: Boolean) {
        val withoutPrev = state.value.pins.filterNot { it.id == pin.id }
        val updated = listOf(pin) + withoutPrev
        val cap = state.value.maxAnnotations
        state.value = state.value.copy(
            pins = if (cap != null) updated.take(cap) else updated,
            currentLocationPin = pin,
            status = UiText.get(
                isRussian,
                "На карте отмечена точка события из журнала: ${pin.label}",
                "Focused map on journal event: ${pin.label}"
            )
        )
    }

    @MainThread
    fun resetDefaults(isRussian: Boolean) {
        fixJob?.cancel()
        fixJob = null
        MapTileLoader.clearCache()
        state.value = MapLayerUiState(
            userProviderApiKey = if (shouldPersistApiKeys()) state.value.userProviderApiKey else "",
            status = UiText.get(isRussian, "Настройки карты сброшены по умолчанию.", "Map settings reset to defaults.")
        )
    }

    @MainThread
    fun onLocked() {
        sessionToken = Any()
        fixJob?.cancel()
        fixJob = null
        state.value = state.value.copy(
            currentLocationPin = null,
            userProviderApiKey = if (shouldClearRamOnLock()) "" else state.value.userProviderApiKey,
            isRequestingFix = false,
            status = null
        )
    }

    private fun appendPin(pin: MapPin) {
        val cap = state.value.maxAnnotations
        val updated = (state.value.pins + pin).let { if (cap != null) it.takeLast(cap) else it }
        state.value = state.value.copy(pins = updated)
    }

    override fun onCleared() {
        sessionToken = Any()
        fixJob?.cancel()
        fixJob = null
        super.onCleared()
    }
}
