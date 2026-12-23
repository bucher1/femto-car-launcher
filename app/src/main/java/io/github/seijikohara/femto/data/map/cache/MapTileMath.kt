package io.github.seijikohara.femto.data.map.cache

import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.tan

/** Geographic bounding box in WGS84 degrees. */
internal data class GeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
)

/** Web Mercator XYZ tile coordinate. */
internal data class TileCoord(
    val z: Int,
    val x: Int,
    val y: Int,
)

/**
 * Covers the Kingdom of Bahrain (main island, Muharraq, Sitra, Riffa, Hawar Islands, and King Fahd Causeway).
 * At zoom levels 0..14 this produces roughly 1,500 vector tiles (~10-20 MB with sprites and fonts).
 */
internal val BahrainBounds =
    GeoBounds(
        minLat = 25.55,
        maxLat = 26.35,
        minLon = 50.30,
        maxLon = 50.85,
    )

internal const val DEFAULT_CACHE_MIN_ZOOM = 0
internal const val DEFAULT_CACHE_MAX_ZOOM = 14
internal const val DEFAULT_NE2SR_MAX_ZOOM = 6
private const val EARTH_KM_PER_DEGREE_LAT = 111.32
internal const val DEFAULT_AREA_RADIUS_KM = 20.0

/** Build a bounding box extending [radiusKm] in each direction around ([lat], [lon]). */
internal fun boundsAround(
    lat: Double,
    lon: Double,
    radiusKm: Double = DEFAULT_AREA_RADIUS_KM,
): GeoBounds {
    val dLat = radiusKm / EARTH_KM_PER_DEGREE_LAT
    val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
    val dLon = radiusKm / (EARTH_KM_PER_DEGREE_LAT * cosLat)
    return GeoBounds(
        minLat = (lat - dLat).coerceIn(-85.0511, 85.0511),
        maxLat = (lat + dLat).coerceIn(-85.0511, 85.0511),
        minLon = (lon - dLon).coerceIn(-180.0, 180.0),
        maxLon = (lon + dLon).coerceIn(-180.0, 180.0),
    )
}

/** Return every Web Mercator tile covering [bounds] for zoom levels [minZoom]..[maxZoom]. */
internal fun tilesInBounds(
    bounds: GeoBounds,
    minZoom: Int = DEFAULT_CACHE_MIN_ZOOM,
    maxZoom: Int = DEFAULT_CACHE_MAX_ZOOM,
): List<TileCoord> =
    (minZoom..maxZoom).flatMap { z ->
        val n = 1 shl z
        val maxIndex = n - 1
        val x1 = lonToTileX(bounds.minLon, n).coerceIn(0, maxIndex)
        val x2 = lonToTileX(bounds.maxLon, n).coerceIn(0, maxIndex)
        val y1 = latToTileY(bounds.maxLat, n).coerceIn(0, maxIndex)
        val y2 = latToTileY(bounds.minLat, n).coerceIn(0, maxIndex)
        (x1..x2).flatMap { x -> (y1..y2).map { y -> TileCoord(z, x, y) } }
    }

/** Expand a MapLibre `{z}/{x}/{y}` tile URL template for [coord]. */
internal fun expandTileUrl(
    template: String,
    coord: TileCoord,
): String =
    template
        .replace("{z}", coord.z.toString())
        .replace("{x}", coord.x.toString())
        .replace("{y}", coord.y.toString())

private fun lonToTileX(
    lon: Double,
    n: Int,
): Int = floor((lon + 180.0) / 360.0 * n).toInt()

private fun latToTileY(
    lat: Double,
    n: Int,
): Int {
    val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
    return floor((1.0 - asinh(tan(rad)) / PI) / 2.0 * n).toInt()
}
