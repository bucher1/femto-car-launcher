package io.github.seijikohara.femto.data.map.speedlimit

import android.content.Context
import android.util.Log
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.common.femtoUserAgent
import io.github.seijikohara.femto.data.map.cache.BahrainBounds
import io.github.seijikohara.femto.data.map.cache.GeoBounds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.Request
import java.io.File
import java.net.Inet4Address
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val TAG = "OfflineSpeedLimitStore"
private const val SPEED_LIMIT_DIR = "offline_speed_limits"
private const val SPEED_LIMIT_FILE = "bahrain_maxspeed.json"
private val OVERPASS_INTERPRETER_URLS =
    listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )
private const val GRID_CELL_DEG = 0.01
private const val MAX_MATCH_DISTANCE_METERS = 35.0
private const val MAX_BEARING_DIFF_DEG = 55.0
private const val METERS_PER_DEG_LAT = 111_320.0
private const val MPH_TO_KMH = 1.60934

internal data class SpeedLimitSegment(
    val lat1: Double,
    val lon1: Double,
    val lat2: Double,
    val lon2: Double,
    val maxSpeedKmh: Int,
)

/**
 * Offline road speed-limit cache backed by OpenStreetMap `maxspeed` ways
 * fetched via Overpass API during map prefetch or weekend online auto-update.
 * Indexed into a 0.01-degree (~1 km) spatial grid for instant O(1) lookups.
 */
internal class OfflineSpeedLimitStore(
    private val storageDir: File,
) {
    private val ipv4FirstDns =
        Dns { hostname ->
            Dns.SYSTEM.lookup(hostname).sortedBy { if (it is Inet4Address) 0 else 1 }
        }

    private val httpClient =
        HttpClients.plain
            .newBuilder()
            .dns(ipv4FirstDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()

    @Volatile
    private var grid: Map<Long, List<SpeedLimitSegment>> = emptyMap()

    @Volatile
    private var loadedFromDisk: Boolean = false

    fun hasData(): Boolean {
        ensureLoaded()
        return grid.isNotEmpty()
    }

    /**
     * Look up the posted road speed limit (km/h) near ([latitude], [longitude]),
     * preferring road segments aligned with [bearingDeg] when available.
     */
    fun lookupSpeedLimitKmh(
        latitude: Double,
        longitude: Double,
        bearingDeg: Float? = null,
    ): Int? {
        ensureLoaded()
        val currentGrid = grid
        if (currentGrid.isEmpty()) return null
        val cellLat = cellIndex(latitude)
        val cellLon = cellIndex(longitude)
        val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(0.1)

        var bestAlignedSpeed: Int? = null
        var bestAlignedDist = MAX_MATCH_DISTANCE_METERS
        var bestAnySpeed: Int? = null
        var bestAnyDist = MAX_MATCH_DISTANCE_METERS

        for (dLat in -1..1) {
            for (dLon in -1..1) {
                val bucket = currentGrid[cellKey(cellLat + dLat, cellLon + dLon)] ?: continue
                for (seg in bucket) {
                    val dist = pointToSegmentMeters(latitude, longitude, seg, cosLat)
                    if (dist >= MAX_MATCH_DISTANCE_METERS) continue
                    if (dist < bestAnyDist) {
                        bestAnyDist = dist
                        bestAnySpeed = seg.maxSpeedKmh
                    }
                    if (bearingDeg != null && dist < bestAlignedDist) {
                        val segBearing = segmentBearingDeg(seg, cosLat)
                        if (bidirectionalAngleDiff(bearingDeg.toDouble(), segBearing) <= MAX_BEARING_DIFF_DEG) {
                            bestAlignedDist = dist
                            bestAlignedSpeed = seg.maxSpeedKmh
                        }
                    }
                }
            }
        }
        return bestAlignedSpeed ?: bestAnySpeed
    }

    /**
     * Download all `maxspeed`-tagged roads within [bounds] (default Bahrain)
     * from Overpass API and save them atomically to disk.
     */
    suspend fun refreshBounds(bounds: GeoBounds = BahrainBounds): Boolean =
        withContext(Dispatchers.IO) {
            val query =
                "[out:json][timeout:35];" +
                    "way[\"highway\"][\"maxspeed\"]" +
                    "(${bounds.minLat},${bounds.minLon},${bounds.maxLat},${bounds.maxLon});" +
                    "out geom;"
            val body = FormBody.Builder().add("data", query).build()
            for ((index, url) in OVERPASS_INTERPRETER_URLS.withIndex()) {
                if (index > 0) delay(1_000L)
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("User-Agent", femtoUserAgent)
                        .header("Accept", "application/json")
                        .post(body)
                        .build()
                try {
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            Log.w(TAG, "Overpass refresh HTTP ${response.code} ($url)")
                            return@use
                        }
                        val raw = response.body.string()
                        val segments = parseOverpassSegments(raw)
                        if (segments.isEmpty()) return@use
                        writeSegmentsToDisk(segments)
                        grid = buildSpatialGrid(segments)
                        loadedFromDisk = true
                        Log.i(TAG, "Overpass refresh loaded ${segments.size} speed-limit segments ($url)")
                        return@withContext true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Exception) {
                    Log.w(TAG, "Overpass refresh failed ($url): ${err.message}")
                }
            }
            false
        }

    fun clear() {
        grid = emptyMap()
        loadedFromDisk = true
        File(storageDir, SPEED_LIMIT_FILE).delete()
    }

    private fun ensureLoaded() {
        if (loadedFromDisk) return
        synchronized(this) {
            if (loadedFromDisk) return
            val file = File(storageDir, SPEED_LIMIT_FILE)
            if (file.isFile) {
                try {
                    val segments = readSegmentsFromDisk(file.readText(Charsets.UTF_8))
                    grid = buildSpatialGrid(segments)
                } catch (err: Exception) {
                    Log.w(TAG, "Failed reading offline speed limits: ${err.message}")
                }
            }
            loadedFromDisk = true
        }
    }

    private fun writeSegmentsToDisk(segments: List<SpeedLimitSegment>) {
        if (!storageDir.exists()) storageDir.mkdirs()
        val payload =
            buildJsonArray {
                for (s in segments) {
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(s.lat1))
                            add(JsonPrimitive(s.lon1))
                            add(JsonPrimitive(s.lat2))
                            add(JsonPrimitive(s.lon2))
                            add(JsonPrimitive(s.maxSpeedKmh))
                        },
                    )
                }
            }.toString()
        val target = File(storageDir, SPEED_LIMIT_FILE)
        val tmp = File(storageDir, "$SPEED_LIMIT_FILE.${System.nanoTime()}.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        private val holder =
            ProcessSingleton { context: Context ->
                OfflineSpeedLimitStore(File(context.applicationContext.filesDir, SPEED_LIMIT_DIR))
            }

        fun get(context: Context): OfflineSpeedLimitStore = holder.get(context)
    }
}

internal fun parseMaxSpeedKmh(raw: String?): Int? {
    if (raw.isNullOrBlank()) return null
    val trimmed = raw.trim().lowercase()
    val numberMatch = Regex("^(\\d{1,3})").find(trimmed) ?: return null
    val value = numberMatch.groupValues[1].toIntOrNull() ?: return null
    if (value !in 5..200) return null
    return if ("mph" in trimmed) (value * MPH_TO_KMH).roundToInt() else value
}

internal fun parseOverpassSegments(overpassJson: String): List<SpeedLimitSegment> {
    val root = Json.parseToJsonElement(overpassJson).jsonObject
    val elements = root["elements"] as? JsonArray ?: return emptyList()
    val result = ArrayList<SpeedLimitSegment>(elements.size * 3)
    for (el in elements) {
        val obj = el as? JsonObject ?: continue
        val tags = obj["tags"] as? JsonObject ?: continue
        val maxSpeedKmh = parseMaxSpeedKmh(tags["maxspeed"]?.jsonPrimitive?.content) ?: continue
        val geom = obj["geometry"] as? JsonArray ?: continue
        if (geom.size < 2) continue
        var prevLat: Double? = null
        var prevLon: Double? = null
        for (pt in geom) {
            val ptObj = pt as? JsonObject ?: continue
            val lat = ptObj["lat"]?.jsonPrimitive?.doubleOrNull ?: continue
            val lon = ptObj["lon"]?.jsonPrimitive?.doubleOrNull ?: continue
            if (prevLat != null && prevLon != null) {
                result.add(SpeedLimitSegment(prevLat, prevLon, lat, lon, maxSpeedKmh))
            }
            prevLat = lat
            prevLon = lon
        }
    }
    return result
}

internal fun readSegmentsFromDisk(compactJson: String): List<SpeedLimitSegment> {
    val arr = Json.parseToJsonElement(compactJson).jsonArray
    val result = ArrayList<SpeedLimitSegment>(arr.size)
    for (item in arr) {
        val row = item as? JsonArray ?: continue
        if (row.size < 5) continue
        val lat1 = row[0].jsonPrimitive.doubleOrNull ?: continue
        val lon1 = row[1].jsonPrimitive.doubleOrNull ?: continue
        val lat2 = row[2].jsonPrimitive.doubleOrNull ?: continue
        val lon2 = row[3].jsonPrimitive.doubleOrNull ?: continue
        val speed = row[4].jsonPrimitive.intOrNull ?: continue
        result.add(SpeedLimitSegment(lat1, lon1, lat2, lon2, speed))
    }
    return result
}

internal fun buildSpatialGrid(segments: List<SpeedLimitSegment>): Map<Long, List<SpeedLimitSegment>> {
    val buckets = HashMap<Long, MutableList<SpeedLimitSegment>>()
    for (seg in segments) {
        val midLat = (seg.lat1 + seg.lat2) * 0.5
        val midLon = (seg.lon1 + seg.lon2) * 0.5
        val key = cellKey(cellIndex(midLat), cellIndex(midLon))
        buckets.getOrPut(key) { ArrayList() }.add(seg)
    }
    return buckets
}

private fun cellIndex(deg: Double): Int = kotlin.math.floor(deg / GRID_CELL_DEG).toInt()

private fun cellKey(
    latCell: Int,
    lonCell: Int,
): Long = (latCell.toLong() shl 32) or (lonCell.toLong() and 0xFFFF_FFFFL)

private fun pointToSegmentMeters(
    lat: Double,
    lon: Double,
    seg: SpeedLimitSegment,
    cosLat: Double,
): Double {
    val px = (lon - seg.lon1) * METERS_PER_DEG_LAT * cosLat
    val py = (lat - seg.lat1) * METERS_PER_DEG_LAT
    val dx = (seg.lon2 - seg.lon1) * METERS_PER_DEG_LAT * cosLat
    val dy = (seg.lat2 - seg.lat1) * METERS_PER_DEG_LAT
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 1e-6) return hypot(px, py)
    val t = ((px * dx + py * dy) / lenSq).coerceIn(0.0, 1.0)
    return hypot(px - t * dx, py - t * dy)
}

private fun segmentBearingDeg(
    seg: SpeedLimitSegment,
    cosLat: Double,
): Double {
    val dx = (seg.lon2 - seg.lon1) * cosLat
    val dy = seg.lat2 - seg.lat1
    return (Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0
}

private fun bidirectionalAngleDiff(
    a: Double,
    b: Double,
): Double {
    val raw = abs((a - b + 540.0) % 360.0 - 180.0)
    return minOf(raw, abs(180.0 - raw))
}
