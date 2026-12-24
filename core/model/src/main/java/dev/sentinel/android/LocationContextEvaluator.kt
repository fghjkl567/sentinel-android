package dev.sentinel.android

import dev.sentinel.android.cell.ObservationConfidenceLevel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val latitude: Double, val longitude: Double)

data class LocationContextInput(
    val cellAvailable: Boolean,
    val cellAgeSeconds: Long? = null,
    val cellTowerPoint: GeoPoint? = null,
    val wifiEnabled: Boolean = false,
    val wifiVisibleNetworks: Int = 0,
    val gnssProviderEnabled: Boolean = false,
    val gnssLastKnownAgeSeconds: Long? = null,
    val gnssLastKnownPoint: GeoPoint? = null
)

data class LocationContextAssessment(
    val activeSources: Int,
    val confidence: ObservationConfidenceLevel,
    val cellToGnssDistanceKm: Double?,
    val hasLargeDiscrepancy: Boolean,
    val hasStaleSource: Boolean
) {
    fun summary(isRussian: Boolean): String {
        val confText = when (confidence) {
            ObservationConfidenceLevel.HIGH -> if (isRussian) "высокая" else "high"
            ObservationConfidenceLevel.MEDIUM -> if (isRussian) "средняя" else "medium"
            ObservationConfidenceLevel.LOW -> if (isRussian) "низкая" else "low"
        }
        val distText = cellToGnssDistanceKm?.let { km ->
            val fmt = "%.1f".format(java.util.Locale.US, km)
            if (isRussian) " · расхождение БС↔GNSS: $fmt км" else " · Cell↔GNSS offset: $fmt km"
        } ?: ""
        val warnText = if (hasLargeDiscrepancy) {
            if (isRussian) " (база БС может быть устаревшей или неточной)" else " (crowdsourced tower database may be stale or imprecise)"
        } else if (hasStaleSource) {
            if (isRussian) " · часть данных устарела" else " · some cached sources are stale"
        } else ""
        return if (isRussian) {
            "Контекст локации (соты/Wi-Fi/GNSS): источников $activeSources · достоверность $confText$distText$warnText"
        } else {
            "Location context (Cell/Wi-Fi/GNSS): $activeSources source(s) · confidence $confText$distText$warnText"
        }
    }
}

object LocationContextEvaluator {
    const val LARGE_DISCREPANCY_KM = 25.0
    const val STALE_CELL_SEC = 60L
    const val STALE_GNSS_SEC = 300L
    private const val EARTH_RADIUS_KM = 6_371.0

    fun haversineKm(a: GeoPoint, b: GeoPoint): Double {
        val dLat = (b.latitude - a.latitude) * PI / 180.0
        val dLon = (b.longitude - a.longitude) * PI / 180.0
        val lat1 = a.latitude * PI / 180.0
        val lat2 = b.latitude * PI / 180.0
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
        return 2.0 * EARTH_RADIUS_KM * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    }

    fun evaluate(input: LocationContextInput): LocationContextAssessment {
        var sources = 0
        if (input.cellAvailable) sources++
        if (input.wifiEnabled && input.wifiVisibleNetworks > 0) sources++
        if (input.gnssProviderEnabled) sources++

        val staleCell = input.cellAgeSeconds != null && input.cellAgeSeconds >= STALE_CELL_SEC
        val staleGnss = input.gnssLastKnownAgeSeconds != null && input.gnssLastKnownAgeSeconds >= STALE_GNSS_SEC
        val hasStale = staleCell || staleGnss

        val distKm = if (input.cellTowerPoint != null && input.gnssLastKnownPoint != null) {
            haversineKm(input.cellTowerPoint, input.gnssLastKnownPoint)
        } else null
        val discrepancy = distKm != null && distKm >= LARGE_DISCREPANCY_KM

        val confidence = when {
            sources == 0 || discrepancy -> ObservationConfidenceLevel.LOW
            sources >= 2 && !hasStale -> ObservationConfidenceLevel.HIGH
            sources >= 2 || (!hasStale && input.cellAvailable) -> ObservationConfidenceLevel.MEDIUM
            else -> ObservationConfidenceLevel.LOW
        }
        return LocationContextAssessment(
            activeSources = sources,
            confidence = confidence,
            cellToGnssDistanceKm = distKm,
            hasLargeDiscrepancy = discrepancy,
            hasStaleSource = hasStale
        )
    }
}
