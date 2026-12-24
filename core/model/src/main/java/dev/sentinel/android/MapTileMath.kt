package dev.sentinel.android

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

enum class MapTileSource(
    val id: String,
    val labelRu: String,
    val labelEn: String,
    val usesEllipsoidalMercator: Boolean = false
) {
    CARTO_DARK("carto_dark", "Carto Dark (OSM)", "Carto Dark (OSM)"),
    CARTO_LIGHT("carto_light", "Carto Voyager (OSM)", "Carto Voyager (OSM)"),
    ESRI_DARK("esri_dark", "Esri Dark (резерв)", "Esri Dark (fallback)"),
    ESRI_STREET("esri_street", "Esri Street (резерв)", "Esri Street (fallback)"),
    GOOGLE_STANDARD("google_std", "Google Maps", "Google Maps"),
    YANDEX_MAP("yandex_map", "Яндекс Карты", "Yandex Maps", usesEllipsoidalMercator = true),
    OSM_STANDARD("osm", "OpenStreetMap", "OpenStreetMap"),
    OFFLINE_CANVAS("offline", "Офлайн-холст", "Offline canvas");

    fun label(isRussian: Boolean): String = if (isRussian) labelRu else labelEn

    fun tileUrl(zoom: Int, x: Int, y: Int): String? = when (this) {
        CARTO_DARK -> "https://basemaps.cartocdn.com/dark_all/$zoom/$x/$y@2x.png"
        CARTO_LIGHT -> "https://basemaps.cartocdn.com/rastertiles/voyager/$zoom/$x/$y@2x.png"
        ESRI_DARK -> "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/$zoom/$y/$x"
        ESRI_STREET -> "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$zoom/$y/$x"
        GOOGLE_STANDARD -> "https://mt1.google.com/vt/lyrs=m&x=$x&y=$y&z=$zoom&scale=2"
        YANDEX_MAP -> "https://core-renderer-tiles.maps.yandex.net/tiles?l=map&x=$x&y=$y&z=$zoom&scale=2&lang=ru_RU"
        OSM_STANDARD -> "https://tile.openstreetmap.org/$zoom/$x/$y.png"
        OFFLINE_CANVAS -> null
    }
}

enum class MapTileHealth {
    IDLE,
    LOADING,
    HEALTHY_PRIMARY,
    FALLBACK_ALTERNATIVE,
    OFFLINE_TACTICAL
}

data class SlippyTileCoord(
    val zoom: Int,
    val x: Int,
    val y: Int
)

data class FractionalTile(
    val zoom: Int,
    val x: Double,
    val y: Double
)

object MapTileMath {
    const val MIN_ZOOM = 2
    const val MAX_ZOOM = 18
    const val DEFAULT_ZOOM = 13
    private const val WGS84_ECCENTRICITY = 0.0818191908426

    fun fallbackChain(
        darkTheme: Boolean,
        offlineOnly: Boolean,
        provider: MapProvider = MapProvider.OPEN_STREET_MAP
    ): List<MapTileSource> {
        if (offlineOnly) return listOf(MapTileSource.OFFLINE_CANVAS)
        val carto = if (darkTheme) MapTileSource.CARTO_DARK else MapTileSource.CARTO_LIGHT
        val esri = if (darkTheme) MapTileSource.ESRI_DARK else MapTileSource.ESRI_STREET
        return when (provider) {
            MapProvider.OPEN_STREET_MAP -> listOf(
                carto,
                esri,
                MapTileSource.OSM_STANDARD,
                MapTileSource.OFFLINE_CANVAS
            )
            MapProvider.GOOGLE_MAPS -> listOf(
                MapTileSource.GOOGLE_STANDARD,
                carto,
                esri,
                MapTileSource.OFFLINE_CANVAS
            )
            MapProvider.YANDEX_MAPS -> listOf(
                MapTileSource.YANDEX_MAP,
                carto,
                esri,
                MapTileSource.OFFLINE_CANVAS
            )
        }
    }

    fun latLonToFractionalTile(
        lat: Double,
        lon: Double,
        zoom: Int,
        ellipsoidalMercator: Boolean = false
    ): FractionalTile {
        val z = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val n = 2.0.pow(z)
        val x = ((lon + 180.0) / 360.0) * n
        val latRad = clampedLat * PI / 180.0
        val y = if (!ellipsoidalMercator) {
            (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        } else {
            // Yandex EPSG:3395 WGS84 ellipsoidal Mercator projection
            val eSin = WGS84_ECCENTRICITY * sin(latRad)
            val tanTerm = tan(PI / 4.0 + latRad / 2.0)
            val eccTerm = ((1.0 - eSin) / (1.0 + eSin)).pow(WGS84_ECCENTRICITY / 2.0)
            val mercY = ln(tanTerm * eccTerm)
            (1.0 - mercY / PI) / 2.0 * n
        }
        return FractionalTile(z, x, y)
    }

    fun latLonToTile(
        lat: Double,
        lon: Double,
        zoom: Int,
        ellipsoidalMercator: Boolean = false
    ): SlippyTileCoord {
        val f = latLonToFractionalTile(lat, lon, zoom, ellipsoidalMercator)
        val maxIdx = (1 shl f.zoom) - 1
        val tx = floor(f.x).toInt().coerceIn(0, maxIdx)
        val ty = floor(f.y).toInt().coerceIn(0, maxIdx)
        return SlippyTileCoord(f.zoom, tx, ty)
    }

    fun tileToLatLon(zoom: Int, x: Double, y: Double): GeoPoint {
        val n = 2.0.pow(zoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
        val lon = x / n * 360.0 - 180.0
        val latRad = atan(sinh(PI * (1.0 - 2.0 * y / n)))
        val lat = latRad * 180.0 / PI
        return GeoPoint(lat, lon)
    }

    /**
     * Checks whether decoded tile pixel luminance samples indicate a valid non-blank map tile
     * (rejects all-transparent or solid-error tiles).
     */
    fun isTileSampleHealthy(width: Int, height: Int, argbSamples: IntArray): Boolean {
        if (width < 64 || height < 64 || argbSamples.isEmpty()) return false
        var opaqueCount = 0
        var firstColor: Int? = null
        var hasVariation = false
        for (px in argbSamples) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha > 16) {
                opaqueCount++
                if (firstColor == null) {
                    firstColor = px
                } else if (px != firstColor) {
                    hasVariation = true
                }
            }
        }
        return opaqueCount > 0 && (hasVariation || argbSamples.size == 1)
    }
}
