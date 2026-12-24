package dev.sentinel.android

import dev.sentinel.android.cell.ObservationConfidenceLevel
import java.util.Locale

enum class MapProvider(
    val id: String,
    val labelRu: String,
    val labelEn: String,
    val attribution: String,
    val supportsOfflineOsm: Boolean,
    val requiresUserApiKey: Boolean
) {
    OPEN_STREET_MAP(
        id = "osm",
        labelRu = "OpenStreetMap",
        labelEn = "OpenStreetMap",
        attribution = "© OpenStreetMap contributors · ODbL",
        supportsOfflineOsm = true,
        requiresUserApiKey = false
    ),
    GOOGLE_MAPS(
        id = "google",
        labelRu = "Google Карты",
        labelEn = "Google Maps",
        attribution = "Map data © Google",
        supportsOfflineOsm = false,
        requiresUserApiKey = true
    ),
    YANDEX_MAPS(
        id = "yandex",
        labelRu = "Яндекс Карты",
        labelEn = "Yandex Maps",
        attribution = "© Yandex",
        supportsOfflineOsm = false,
        requiresUserApiKey = true
    );

    fun next(): MapProvider = when (this) {
        OPEN_STREET_MAP -> GOOGLE_MAPS
        GOOGLE_MAPS -> YANDEX_MAPS
        YANDEX_MAPS -> OPEN_STREET_MAP
    }

    fun label(isRussian: Boolean): String = if (isRussian) labelRu else labelEn

    fun externalUrl(latitude: Double, longitude: Double, zoom: Int = 15): String {
        val lat = "%.6f".format(Locale.US, latitude.coerceIn(-90.0, 90.0))
        val lon = "%.6f".format(Locale.US, longitude.coerceIn(-180.0, 180.0))
        val z = zoom.coerceIn(3, 20)
        return when (this) {
            OPEN_STREET_MAP -> "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=$z/$lat/$lon"
            GOOGLE_MAPS -> "https://maps.google.com/?q=$lat,$lon&z=$z"
            YANDEX_MAPS -> "https://yandex.com/maps/?pt=$lon,$lat&z=$z&l=map"
        }
    }
}

enum class MapPinKind {
    CURRENT_LOCATION,
    CELL_OBSERVATION,
    USER_ANNOTATION
}

enum class MapTowerRisk {
    NONE,
    SAFE_VERIFIED,
    SUSPICIOUS_DANGEROUS
}

data class MapPin(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int? = null,
    val kind: MapPinKind,
    val label: String,
    val timestampMs: Long,
    val confidence: ObservationConfidenceLevel = ObservationConfidenceLevel.MEDIUM,
    val towerRisk: MapTowerRisk = MapTowerRisk.NONE
)

data class MapFilterState(
    val showSafeTowers: Boolean = true,
    val showDangerousTowers: Boolean = true,
    val showUserAnnotations: Boolean = true
) {
    fun matches(pin: MapPin): Boolean = when (pin.kind) {
        MapPinKind.CURRENT_LOCATION -> true
        MapPinKind.USER_ANNOTATION -> showUserAnnotations
        MapPinKind.CELL_OBSERVATION -> when (pin.towerRisk) {
            MapTowerRisk.SUSPICIOUS_DANGEROUS -> showDangerousTowers
            MapTowerRisk.SAFE_VERIFIED, MapTowerRisk.NONE -> showSafeTowers
        }
    }
}

data class MapBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
)

data class NormalizedMapPoint(
    val xFraction: Float,
    val yFraction: Float
)

object MapProjection {
    private const val MIN_SPAN_DEG = 0.01

    fun computeBounds(pins: List<MapPin>): MapBounds? {
        if (pins.isEmpty()) return null
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (p in pins) {
            if (p.latitude < minLat) minLat = p.latitude
            if (p.latitude > maxLat) maxLat = p.latitude
            if (p.longitude < minLon) minLon = p.longitude
            if (p.longitude > maxLon) maxLon = p.longitude
        }
        val latSpan = (maxLat - minLat).coerceAtLeast(MIN_SPAN_DEG)
        val lonSpan = (maxLon - minLon).coerceAtLeast(MIN_SPAN_DEG)
        val latPad = latSpan * 0.2
        val lonPad = lonSpan * 0.2
        val centerLat = (minLat + maxLat) / 2.0
        val centerLon = (minLon + maxLon) / 2.0
        return MapBounds(
            minLat = (centerLat - latSpan / 2.0 - latPad).coerceAtLeast(-90.0),
            maxLat = (centerLat + latSpan / 2.0 + latPad).coerceAtMost(90.0),
            minLon = (centerLon - lonSpan / 2.0 - lonPad).coerceAtLeast(-180.0),
            maxLon = (centerLon + lonSpan / 2.0 + lonPad).coerceAtMost(180.0)
        )
    }

    fun project(latitude: Double, longitude: Double, bounds: MapBounds): NormalizedMapPoint {
        val lonSpan = (bounds.maxLon - bounds.minLon).coerceAtLeast(1e-6)
        val latSpan = (bounds.maxLat - bounds.minLat).coerceAtLeast(1e-6)
        val x = ((longitude - bounds.minLon) / lonSpan).coerceIn(0.05, 0.95).toFloat()
        // Higher latitude is toward the top (y = 0)
        val y = (1.0 - (latitude - bounds.minLat) / latSpan).coerceIn(0.05, 0.95).toFloat()
        return NormalizedMapPoint(x, y)
    }
}

object MapGeoJsonCodec {
    private val coordRegex = Regex(
        "\"coordinates\"\\s*:\\s*\\[\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*]"
    )
    private val nameRegex = Regex("\"label\"\\s*:\\s*\"([^\"]{1,120})\"")

    fun exportGeoJson(pins: List<MapPin>): String = buildString {
        appendLine("{")
        appendLine("  \"type\": \"FeatureCollection\",")
        appendLine("  \"features\": [")
        pins.forEachIndexed { index, pin ->
            val safeLabel = pin.label.replace("\\", "\\\\").replace("\"", "\\\"")
            val comma = if (index < pins.lastIndex) "," else ""
            appendLine("    {")
            appendLine("      \"type\": \"Feature\",")
            appendLine("      \"geometry\": { \"type\": \"Point\", \"coordinates\": [${"%.6f".format(Locale.US, pin.longitude)}, ${"%.6f".format(Locale.US, pin.latitude)}] },")
            appendLine("      \"properties\": { \"kind\": \"${pin.kind.name}\", \"label\": \"$safeLabel\", \"accuracyMeters\": ${pin.accuracyMeters ?: "null"}, \"confidence\": \"${pin.confidence.name}\" }")
            appendLine("    }$comma")
        }
        appendLine("  ]")
        appendLine("}")
    }

    fun importGeoJsonPoints(
        rawText: String,
        importedAtMs: Long,
        maxPoints: Int? = 200
    ): List<MapPin> {
        val coords = coordRegex.findAll(rawText).toList()
        val labels = nameRegex.findAll(rawText).map { it.groupValues[1] }.toList()
        val result = mutableListOf<MapPin>()
        for ((idx, match) in coords.withIndex()) {
            if (maxPoints != null && result.size >= maxPoints) break
            val lon = match.groupValues[1].toDoubleOrNull()?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: continue
            val lat = match.groupValues[2].toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: continue
            val label = labels.getOrNull(idx) ?: "OSM/GeoJSON #${idx + 1}"
            result += MapPin(
                id = "import_${importedAtMs}_$idx",
                latitude = lat,
                longitude = lon,
                kind = MapPinKind.USER_ANNOTATION,
                label = label,
                timestampMs = importedAtMs
            )
        }
        return result
    }
}
