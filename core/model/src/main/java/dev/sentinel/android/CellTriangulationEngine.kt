package dev.sentinel.android

import dev.sentinel.android.cell.CellTowerKey
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class FallbackLocationMethod {
    GPS_GNSS,
    OS_NETWORK_WIFI_CELL,
    CELL_TRILATERATION_3PLUS,
    CELL_INTERPOLATION_2,
    CELL_SINGLE_TOWER,
    PROVIDER_MULTI_CELL;

    fun label(isRussian: Boolean): String = when (this) {
        GPS_GNSS -> if (isRussian) "GPS / GNSS" else "GPS / GNSS"
        OS_NETWORK_WIFI_CELL -> if (isRussian) "Сетевой провайдер ОС (Wi-Fi/БС)" else "OS Network provider (Wi-Fi/Cell)"
        CELL_TRILATERATION_3PLUS -> if (isRussian) "Триангуляция по БС (офлайн)" else "Cell trilateration (offline)"
        CELL_INTERPOLATION_2 -> if (isRussian) "Оценка по 2 БС (офлайн)" else "2-tower interpolation (offline)"
        CELL_SINGLE_TOWER -> if (isRussian) "Оценка по 1 БС (офлайн)" else "Single-tower estimate (offline)"
        PROVIDER_MULTI_CELL -> if (isRussian) "Мульти-БС провайдер (онлайн)" else "Multi-cell provider (online)"
    }
}

data class PositioningFallbackConfig(
    val preferGps: Boolean = false,
    val allowOsNetworkFallback: Boolean = true,
    val allowOfflineCellTriangulation: Boolean = true,
    val allowOnlineMultiCellFallback: Boolean = true
) {
    companion object {
        val Defaults = PositioningFallbackConfig()
    }
}

data class ObservedTowerAnchor(
    val key: CellTowerKey,
    val latitude: Double,
    val longitude: Double,
    val signalDbm: Int?,
    val accuracyMeters: Int?,
    val timingAdvanceMeters: Double? = null,
    val isServing: Boolean = false
)

data class TriangulatedFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int,
    val method: FallbackLocationMethod,
    val towersUsed: Int
) {
    fun summary(isRussian: Boolean): String = when (method) {
        FallbackLocationMethod.CELL_TRILATERATION_3PLUS -> if (isRussian) {
            "Триангуляция по $towersUsed БС без GPS (±$accuracyMeters м)"
        } else {
            "GPS-free trilateration across $towersUsed towers (±$accuracyMeters m)"
        }
        FallbackLocationMethod.CELL_INTERPOLATION_2 -> if (isRussian) {
            "Взвешенная оценка по 2 БС без GPS (±$accuracyMeters м)"
        } else {
            "Signal-weighted 2-tower estimate without GPS (±$accuracyMeters m)"
        }
        FallbackLocationMethod.CELL_SINGLE_TOWER -> if (isRussian) {
            "Оценка по 1 обслуживающей БС без GPS (±$accuracyMeters м)"
        } else {
            "Single-tower estimate without GPS (±$accuracyMeters m)"
        }
        else -> "${method.label(isRussian)} (±$accuracyMeters ${if (isRussian) "м" else "m"})"
    }
}

/**
 * Pure-Kotlin GPS-free positioning engine using offline/cached base-station coordinates,
 * RSSI log-distance path-loss weighting, optional Timing Advance ring constraints,
 * and damped Gauss-Newton trilateration for 3+ towers.
 */
object CellTriangulationEngine {
    private const val METERS_PER_DEG_LAT = 111_132.0
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val REF_SIGNAL_DBM_AT_100M = -62.0
    private const val PATH_LOSS_EXPONENT = 3.2

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if (!lat1.isFinite() || !lon1.isFinite() || !lat2.isFinite() || !lon2.isFinite()) return Double.POSITIVE_INFINITY
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val sinLat = kotlin.math.sin(dLat * 0.5)
        val sinLon = kotlin.math.sin(dLon * 0.5)
        val a = (sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLon * sinLon).coerceIn(0.0, 1.0)
        return 2.0 * EARTH_RADIUS_METERS * kotlin.math.atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
    }

    fun estimateDistanceMeters(signalDbm: Int?, accuracyMeters: Int?, timingAdvanceMeters: Double? = null): Double {
        if (timingAdvanceMeters != null && timingAdvanceMeters.isFinite() && timingAdvanceMeters in 30.0..35_000.0) {
            return timingAdvanceMeters
        }
        val fromSignal = if (signalDbm != null && signalDbm in -140..-30) {
            val exp = (REF_SIGNAL_DBM_AT_100M - signalDbm.toDouble()) / (10.0 * PATH_LOSS_EXPONENT)
            (100.0 * 10.0.pow(exp)).coerceIn(80.0, 12_000.0)
        } else {
            null
        }
        val fromRange = accuracyMeters?.takeIf { it > 0 }?.toDouble()?.coerceIn(100.0, 15_000.0)
        return when {
            fromSignal != null && fromRange != null -> (fromSignal * 0.65 + fromRange * 0.35).coerceIn(80.0, 15_000.0)
            fromSignal != null -> fromSignal
            fromRange != null -> fromRange
            else -> 650.0
        }
    }

    fun estimatePosition(rawAnchors: List<ObservedTowerAnchor>): TriangulatedFix? {
        val anchors = rawAnchors
            .filter { it.latitude.isFinite() && it.longitude.isFinite() && it.latitude in -89.9..89.9 && it.longitude in -180.0..180.0 && !(it.latitude == 0.0 && it.longitude == 0.0) }
            .distinctBy { it.key }
        if (anchors.isEmpty()) return null

        if (anchors.size == 1) {
            val a = anchors.first()
            val acc = max(a.accuracyMeters ?: 650, 250).coerceAtMost(15_000)
            return TriangulatedFix(
                latitude = a.latitude,
                longitude = a.longitude,
                accuracyMeters = acc,
                method = FallbackLocationMethod.CELL_SINGLE_TOWER,
                towersUsed = 1
            )
        }

        // Convert to local East-North meters around weighted centroid origin
        val weights = anchors.map { anchor ->
            val d = estimateDistanceMeters(anchor.signalDbm, anchor.accuracyMeters, anchor.timingAdvanceMeters)
            val servingBoost = if (anchor.isServing) 1.35 else 1.0
            servingBoost / (d * d).coerceAtLeast(10_000.0)
        }
        val totalWeight = weights.sum().coerceAtLeast(1e-12)
        val seedLat = anchors.indices.sumOf { i -> anchors[i].latitude * weights[i] } / totalWeight
        val seedLon = anchors.indices.sumOf { i -> anchors[i].longitude * weights[i] } / totalWeight

        val cosLat = cos(seedLat * PI / 180.0).coerceAtLeast(0.05)
        val metersPerDegLon = METERS_PER_DEG_LAT * cosLat

        val xs = DoubleArray(anchors.size) { i -> (anchors[i].longitude - seedLon) * metersPerDegLon }
        val ys = DoubleArray(anchors.size) { i -> (anchors[i].latitude - seedLat) * METERS_PER_DEG_LAT }
        val targetDist = DoubleArray(anchors.size) { i ->
            estimateDistanceMeters(anchors[i].signalDbm, anchors[i].accuracyMeters, anchors[i].timingAdvanceMeters)
        }

        if (anchors.size == 2) {
            val baseline = hypot(xs[1] - xs[0], ys[1] - ys[0])
            val avgRange = (targetDist[0] + targetDist[1]) * 0.5
            val acc = max((baseline * 0.35).roundToInt(), (avgRange * 0.45).roundToInt()).coerceIn(150, 12_000)
            return TriangulatedFix(
                latitude = seedLat,
                longitude = seedLon,
                accuracyMeters = acc,
                method = FallbackLocationMethod.CELL_INTERPOLATION_2,
                towersUsed = 2
            )
        }

        // 3+ towers: damped Gauss-Newton least-squares trilateration in local ENU meters
        var estX = 0.0
        var estY = 0.0
        for (iter in 0 until 8) {
            var a11 = 1e-6
            var a12 = 0.0
            var a22 = 1e-6
            var b1 = 0.0
            var b2 = 0.0
            for (i in anchors.indices) {
                val dx = estX - xs[i]
                val dy = estY - ys[i]
                val dist = hypot(dx, dy).coerceAtLeast(1.0)
                val residual = targetDist[i] - dist
                val w = 1.0 / (targetDist[i].coerceAtLeast(100.0))
                val jx = dx / dist
                val jy = dy / dist
                a11 += w * jx * jx
                a12 += w * jx * jy
                a22 += w * jy * jy
                b1 += w * jx * residual
                b2 += w * jy * residual
            }
            val det = a11 * a22 - a12 * a12
            if (abs(det) < 1e-12) break
            val stepX = ((a22 * b1 - a12 * b2) / det).coerceIn(-1_500.0, 1_500.0)
            val stepY = ((-a12 * b1 + a11 * b2) / det).coerceIn(-1_500.0, 1_500.0)
            estX += 0.65 * stepX
            estY += 0.65 * stepY
            if (hypot(stepX, stepY) < 2.0) break
        }

        // Guard against outlier divergence: clamp estimate within convex hull + 2 km margin
        val maxSpan = anchors.indices.maxOf { i -> hypot(xs[i], ys[i]) } + 2_000.0
        if (hypot(estX, estY) > maxSpan) {
            estX = 0.0
            estY = 0.0
        }

        val finalLat = (seedLat + estY / METERS_PER_DEG_LAT).coerceIn(-89.9, 89.9)
        val finalLon = (seedLon + estX / metersPerDegLon).coerceIn(-180.0, 180.0)

        val rmsResidual = sqrt(
            anchors.indices.sumOf { i ->
                val d = hypot(estX - xs[i], estY - ys[i])
                val err = d - targetDist[i]
                err * err
            } / anchors.size
        )
        val accMeters = max(120, (rmsResidual * 0.65).roundToInt()).coerceIn(120, 8_000)

        return TriangulatedFix(
            latitude = finalLat,
            longitude = finalLon,
            accuracyMeters = accMeters,
            method = FallbackLocationMethod.CELL_TRILATERATION_3PLUS,
            towersUsed = anchors.size
        )
    }
}
