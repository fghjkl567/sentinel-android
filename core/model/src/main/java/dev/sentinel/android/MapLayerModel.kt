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
    val towerRisk: MapTowerRisk = MapTowerRisk.NONE,
    val isEstimatedNeighbor: Boolean = false
)

/**
 * Projects live modem-observed neighbor cells that lack global CID/TAC (common on Android LTE/5G,
 * where modems report only PCI/PSC + channel + RSRP dBm) onto a deterministic radar ring around
 * the active tower or offline anchor so the map reflects the live radio neighborhood without GPS.
 */
object CellNeighborRadar {
    data class NeighborSignalSample(
        val technology: String,
        val physicalCellId: Int?,
        val channelNumber: Int?,
        val signalDbm: Int
    )

    fun buildEstimatedPins(
        anchorLat: Double,
        anchorLon: Double,
        neighbors: List<NeighborSignalSample>,
        timestampMs: Long,
        isRussian: Boolean,
        maxNeighbors: Int = 12
    ): List<MapPin> {
        if (!anchorLat.isFinite() || !anchorLon.isFinite() ||
            anchorLat !in -90.0..90.0 || anchorLon !in -180.0..180.0 ||
            (anchorLat == 0.0 && anchorLon == 0.0) ||
            neighbors.isEmpty()
        ) {
            return emptyList()
        }
        val cosLat = kotlin.math.cos(Math.toRadians(anchorLat)).coerceAtLeast(0.15)
        val result = ArrayList<MapPin>(minOf(neighbors.size, maxNeighbors))
        for ((idx, nb) in neighbors.take(maxNeighbors).withIndex()) {
            val dbmValid = nb.signalDbm in -150..-30
            val distMeters = if (dbmValid) {
                // -60 dBm -> ~160 m, -120 dBm -> ~820 m
                val norm = ((-nb.signalDbm - 60).coerceIn(0, 60)) / 60.0
                160.0 + norm * 660.0
            } else {
                460.0
            }
            val seed = nb.physicalCellId?.takeIf { it >= 0 } ?: (idx + 1)
            val angleRad = Math.toRadians((seed * 137.508 + idx * 19.0) % 360.0)
            val dLat = (distMeters * kotlin.math.cos(angleRad)) / 111_320.0
            val dLon = (distMeters * kotlin.math.sin(angleRad)) / (111_320.0 * cosLat)
            val lat = (anchorLat + dLat).coerceIn(-89.9999, 89.9999)
            val lon = (anchorLon + dLon).coerceIn(-179.9999, 179.9999)
            val isStrong2g = nb.technology.equals("GSM", ignoreCase = true) && nb.signalDbm in -55..-10
            val pciPart = nb.physicalCellId?.let { "PCI=$it" } ?: "#${idx + 1}"
            val dbmPart = if (dbmValid) " · ${nb.signalDbm} dBm" else ""
            val chPart = nb.channelNumber?.let { " · ch $it" } ?: ""
            val label = if (isRussian) {
                "Сосед ~${nb.technology} $pciPart$dbmPart$chPart (без CID)"
            } else {
                "Neighbor ~${nb.technology} $pciPart$dbmPart$chPart (no CID)"
            }
            result += MapPin(
                id = "pci_${nb.technology}_${nb.physicalCellId ?: idx}_${nb.channelNumber ?: 0}",
                latitude = lat,
                longitude = lon,
                accuracyMeters = distMeters.toInt(),
                kind = MapPinKind.CELL_OBSERVATION,
                label = label,
                timestampMs = timestampMs,
                confidence = ObservationConfidenceLevel.LOW,
                towerRisk = if (isStrong2g) MapTowerRisk.SUSPICIOUS_DANGEROUS else MapTowerRisk.SAFE_VERIFIED,
                isEstimatedNeighbor = true
            )
        }
        return result
    }
}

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
