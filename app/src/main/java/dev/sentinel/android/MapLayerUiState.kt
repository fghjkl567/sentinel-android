package dev.sentinel.android

internal data class MapLayerUiState(
    val provider: MapProvider = MapProvider.OPEN_STREET_MAP,
    val offlineFallbackActive: Boolean = BuildConfig.OFFLINE_ONLY,
    val userProviderApiKey: String = "",
    val pins: List<MapPin> = emptyList(),
    val currentLocationPin: MapPin? = null,
    val filters: MapFilterState = MapFilterState(),
    val maxAnnotations: Int? = DEFAULT_MAX_ANNOTATIONS,
    val status: String? = null,
    val isRequestingFix: Boolean = false
) {
    val allPins: List<MapPin>
        get() = buildList {
            currentLocationPin?.let { add(it) }
            addAll(pins)
        }

    val visiblePins: List<MapPin>
        get() = allPins.filter { filters.matches(it) }

    val safeTowerCount: Int
        get() = pins.count {
            it.kind == MapPinKind.CELL_OBSERVATION &&
                !it.isEstimatedNeighbor &&
                it.towerRisk != MapTowerRisk.SUSPICIOUS_DANGEROUS
        }

    val dangerousTowerCount: Int
        get() = pins.count {
            it.kind == MapPinKind.CELL_OBSERVATION &&
                !it.isEstimatedNeighbor &&
                it.towerRisk == MapTowerRisk.SUSPICIOUS_DANGEROUS
        }

    val estimatedNeighborCount: Int
        get() = pins.count { it.isEstimatedNeighbor }

    companion object {
        const val DEFAULT_MAX_ANNOTATIONS = 100
        val ANNOTATION_CAP_OPTIONS: List<Int?> = listOf(25, 100, 500, null)
    }
}
