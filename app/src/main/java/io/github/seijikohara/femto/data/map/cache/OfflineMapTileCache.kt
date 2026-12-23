package io.github.seijikohara.femto.data.map.cache

import android.util.Log
import android.webkit.WebResourceResponse
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.femtoUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "OfflineMapTileCache"
private const val CACHE_FILE_EXT = ".tile"
private const val META_FILE_NAME = "cache_meta.json"
private const val PREFETCH_CONCURRENCY = 6
private const val CONNECT_TIMEOUT_SECONDS = 8L
private const val READ_TIMEOUT_SECONDS = 15L
private const val MIN_SUCCESS_RATIO = 0.90

/** Snapshot of an entry stored on disk. */
internal data class CachedMapResource(
    val body: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CachedMapResource) return false
        return mimeType == other.mimeType && body.contentEquals(other.body)
    }

    override fun hashCode(): Int = 31 * body.contentHashCode() + mimeType.hashCode()
}

/** Disk usage summary for the offline tile cache. */
internal data class OfflineMapCacheStats(
    val fileCount: Int,
    val totalBytes: Long,
)

/** Live progress reported while prefetching a geographic bounding box. */
internal data class OfflineMapPrefetchProgress(
    val completed: Int,
    val total: Int,
    val downloaded: Int,
    val skipped: Int,
    val failed: Int,
)

/** Metadata persisted alongside the cached tiles for auto-updates and status display. */
internal data class OfflineMapCacheMetadata(
    val tileHost: String = "",
    val tileTemplate: String = "",
    val bahrainCached: Boolean = false,
    val customBounds: GeoBounds? = null,
    val lastCheckedEpochMs: Long = 0L,
    val lastUpdatedEpochMs: Long = 0L,
) {
    val hasCachedRegion: Boolean get() = bahrainCached || customBounds != null
}

/** Result of fetching a remote OpenFreeMap `/planet` TileJSON into memory. */
internal data class RemotePlanetInfo(
    val url: String,
    val body: ByteArray,
    val mimeType: String,
    val tileTemplate: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RemotePlanetInfo) return false
        return url == other.url &&
            mimeType == other.mimeType &&
            tileTemplate == other.tileTemplate &&
            body.contentEquals(other.body)
    }

    override fun hashCode(): Int {
        var result = url.hashCode()
        result = 31 * result + body.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + tileTemplate.hashCode()
        return result
    }
}

/**
 * Simple, atomic on-device disk cache for OpenStreetMap / OpenFreeMap vector tiles,
 * TileJSON, sprites, glyphs, hosted styles, and low-zoom basemap tiles.
 *
 * Each URL maps to a single SHA-256-named file containing `[mimeLen:2][mimeUtf8][body]`,
 * written atomically via a temp file + rename so concurrent WebView reads never observe
 * half-written tiles. Responses are fetched with OkHttp (which transparently decompresses
 * gzip), so cached bodies are served directly with no `Content-Encoding` header and
 * `Access-Control-Allow-Origin: *` for MapLibre GL JS inside WebView.
 */
internal class OfflineMapTileCache(
    private val cacheDir: File,
    private val client: OkHttpClient = defaultTileHttpClient(),
) {
    /**
     * Serve [url] from disk if present; otherwise fetch and cache when [online] is true.
     * When offline with a populated tile cache, uncached vector tiles, low-zoom PNGs, and
     * glyph PBFs return a synthetic 204 No Content response so MapLibre never fails with
     * network errors near region edges or over empty ocean tiles.
     */
    fun interceptOrNull(
        url: String,
        allowedHosts: Set<String>,
        online: Boolean,
    ): WebResourceResponse? {
        if (!isCacheableUrl(url, allowedHosts)) return null
        val normalized = normalizeUrl(url)
        readOrNull(normalized)?.let { cached ->
            return cached.toWebResourceResponse()
        }
        if (!online) {
            return if (hasCachedTiles() && isOfflineEmptyFallbackPath(normalized)) {
                emptyNoContentResponse()
            } else {
                null
            }
        }
        val fetched = fetchAndCacheOrNull(normalized, forceRefresh = false) ?: return null
        return fetched.toWebResourceResponse()
    }

    /** Return whether [url] is an HTTPS URL belonging to one of [allowedHosts]. */
    fun isCacheableUrl(
        url: String,
        allowedHosts: Set<String>,
    ): Boolean {
        if (allowedHosts.isEmpty()) return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (parsed.scheme != "https") return false
        return parsed.host.lowercase(Locale.ROOT) in allowedHosts
    }

    /** Read a cached entry from disk, or null if absent / unreadable. */
    fun readOrNull(url: String): CachedMapResource? {
        val file = fileFor(normalizeUrl(url))
        if (!file.isFile) return null
        return try {
            DataInputStream(FileInputStream(file).buffered()).use { input ->
                val mimeLen = input.readUnsignedShort()
                val mimeBytes = ByteArray(mimeLen)
                input.readFully(mimeBytes)
                val body = input.readBytes()
                CachedMapResource(body = body, mimeType = String(mimeBytes, Charsets.UTF_8))
            }
        } catch (e: IOException) {
            Log.w(TAG, "corrupt cache entry dropped: ${file.name}", e)
            file.delete()
            null
        }
    }

    /** Atomically write [body] and [mimeType] for [url]. */
    fun write(
        url: String,
        body: ByteArray,
        mimeType: String,
    ) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val normalizedMime = mimeType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
        val mimeBytes = normalizedMime.toByteArray(Charsets.UTF_8)
        val target = fileFor(normalizeUrl(url))
        val tmp = File(cacheDir, "${target.name}.${System.nanoTime()}.tmp")
        try {
            DataOutputStream(FileOutputStream(tmp).buffered()).use { out ->
                out.writeShort(mimeBytes.size)
                out.write(mimeBytes)
                out.write(body)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: IOException) {
            tmp.delete()
            Log.w(TAG, "cache write failed for $url: ${e.message}")
        }
    }

    /** Return true if [url] is already cached on disk. */
    fun contains(url: String): Boolean = fileFor(normalizeUrl(url)).isFile

    /** Return true if at least one tile file exists in the cache directory. */
    fun hasCachedTiles(): Boolean = cacheDir.listFiles()?.any { it.isFile && it.name.endsWith(CACHE_FILE_EXT) } == true

    /** Return file count and total bytes on disk for cached tile files. */
    fun stats(): OfflineMapCacheStats {
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(CACHE_FILE_EXT) }.orEmpty()
        return OfflineMapCacheStats(
            fileCount = files.size,
            totalBytes = files.sumOf { it.length() },
        )
    }

    /** Read persisted cache metadata, or empty defaults if absent / unreadable. */
    fun readMetadata(): OfflineMapCacheMetadata {
        val file = File(cacheDir, META_FILE_NAME)
        if (!file.isFile) return OfflineMapCacheMetadata()
        return try {
            val root = Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            val boundsObj = root["customBounds"] as? JsonObject
            val bounds =
                boundsObj?.let { b ->
                    val minLat = b["minLat"]?.jsonPrimitive?.doubleOrNull
                    val maxLat = b["maxLat"]?.jsonPrimitive?.doubleOrNull
                    val minLon = b["minLon"]?.jsonPrimitive?.doubleOrNull
                    val maxLon = b["maxLon"]?.jsonPrimitive?.doubleOrNull
                    if (minLat != null && maxLat != null && minLon != null && maxLon != null) {
                        GeoBounds(minLat = minLat, maxLat = maxLat, minLon = minLon, maxLon = maxLon)
                    } else {
                        null
                    }
                }
            OfflineMapCacheMetadata(
                tileHost = root["tileHost"]?.jsonPrimitive?.content.orEmpty(),
                tileTemplate = root["tileTemplate"]?.jsonPrimitive?.content.orEmpty(),
                bahrainCached = root["bahrainCached"]?.jsonPrimitive?.booleanOrNull == true,
                customBounds = bounds,
                lastCheckedEpochMs = root["lastCheckedEpochMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                lastUpdatedEpochMs = root["lastUpdatedEpochMs"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        } catch (e: Exception) {
            Log.w(TAG, "failed to read cache metadata: ${e.message}")
            OfflineMapCacheMetadata()
        }
    }

    /** Atomically persist cache metadata to disk. */
    fun writeMetadata(meta: OfflineMapCacheMetadata) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val json =
            buildJsonObject {
                put("tileHost", meta.tileHost)
                put("tileTemplate", meta.tileTemplate)
                put("bahrainCached", meta.bahrainCached)
                meta.customBounds?.let { b ->
                    put(
                        "customBounds",
                        buildJsonObject {
                            put("minLat", b.minLat)
                            put("maxLat", b.maxLat)
                            put("minLon", b.minLon)
                            put("maxLon", b.maxLon)
                        },
                    )
                }
                put("lastCheckedEpochMs", meta.lastCheckedEpochMs)
                put("lastUpdatedEpochMs", meta.lastUpdatedEpochMs)
            }.toString()
        val target = File(cacheDir, META_FILE_NAME)
        val tmp = File(cacheDir, "$META_FILE_NAME.tmp")
        try {
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: IOException) {
            tmp.delete()
            Log.w(TAG, "failed to write cache metadata: ${e.message}")
        }
    }

    /** Delete every cached tile and metadata file, returning updated (empty) stats. */
    fun clear(): OfflineMapCacheStats {
        cacheDir.listFiles()?.forEach { file ->
            val removable =
                file.name.endsWith(CACHE_FILE_EXT) ||
                    file.name.endsWith(".tmp") ||
                    file.name == META_FILE_NAME
            if (file.isFile && removable) {
                file.delete()
            }
        }
        return OfflineMapCacheStats(fileCount = 0, totalBytes = 0L)
    }

    /**
     * Fetch the remote OpenFreeMap `/planet` TileJSON into memory without overwriting the
     * on-disk copy. Used both for atomic prefetch commits and silent auto-update checks.
     */
    fun fetchRemotePlanetOrNull(tileHost: String): RemotePlanetInfo? {
        val host = tileHost.trimEnd('/')
        val planetUrl = "$host/planet"
        val fetched = fetchRawOrNull(planetUrl) ?: return null
        val template = parseTileTemplate(fetched.body) ?: return null
        return RemotePlanetInfo(
            url = planetUrl,
            body = fetched.body,
            mimeType = fetched.mimeType,
            tileTemplate = template,
        )
    }

    /**
     * Prefetch TileJSON, hosted styles, sprites, glyphs (Latin + Arabic), low-zoom
     * basemap PNGs (z0..6), and all OpenFreeMap vector tiles covering [bounds] across
     * [minZoom]..[maxZoom].
     *
     * Atomicity: `/planet` is fetched into memory first and only written to disk after
     * the tile set finishes downloading, so an interrupted download never leaves the
     * cached TileJSON pointing at missing tiles.
     *
     * Returns the committed tile template on success, or null if TileJSON failed or too
     * many tiles failed to download.
     */
    suspend fun prefetchBounds(
        tileHost: String,
        bounds: GeoBounds,
        minZoom: Int = 0,
        maxZoom: Int = DEFAULT_CACHE_MAX_ZOOM,
        remotePlanet: RemotePlanetInfo? = null,
        onProgress: (OfflineMapPrefetchProgress) -> Unit = {},
    ): Pair<OfflineMapPrefetchProgress, String?> =
        withContext(Dispatchers.IO) {
            val host = tileHost.trimEnd('/')
            val planet =
                remotePlanet
                    ?: fetchRemotePlanetOrNull(host)
                    ?: return@withContext OfflineMapPrefetchProgress(0, 0, 0, 0, 1) to null

            val urls = buildPrefetchUrls(host, planet.tileTemplate, bounds, minZoom, maxZoom)
            val total = urls.size
            val completed = AtomicInteger(0)
            val downloaded = AtomicInteger(0)
            val skipped = AtomicInteger(0)
            val failed = AtomicInteger(0)

            onProgress(OfflineMapPrefetchProgress(0, total, 0, 0, 0))

            val semaphore = Semaphore(PREFETCH_CONCURRENCY)
            coroutineScope {
                urls
                    .map { url ->
                        async {
                            semaphore.withPermit {
                                currentCoroutineContext().ensureActive()
                                val normalized = normalizeUrl(url)
                                if (contains(normalized)) {
                                    skipped.incrementAndGet()
                                } else {
                                    val result = fetchAndCacheOrNull(normalized, forceRefresh = false)
                                    if (result != null) {
                                        downloaded.incrementAndGet()
                                    } else {
                                        failed.incrementAndGet()
                                    }
                                }
                                val done = completed.incrementAndGet()
                                if (done == total || done % 10 == 0) {
                                    onProgress(
                                        OfflineMapPrefetchProgress(
                                            completed = done,
                                            total = total,
                                            downloaded = downloaded.get(),
                                            skipped = skipped.get(),
                                            failed = failed.get(),
                                        ),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
            }

            val finalProgress =
                OfflineMapPrefetchProgress(
                    completed = completed.get(),
                    total = total,
                    downloaded = downloaded.get(),
                    skipped = skipped.get(),
                    failed = failed.get(),
                )
            val succeeded = finalProgress.downloaded + finalProgress.skipped
            val committedTemplate =
                if (total > 0 && succeeded >= (total * MIN_SUCCESS_RATIO).toInt()) {
                    // Commit TileJSON atomically only after the tile set is safely on disk.
                    write(planet.url, planet.body, planet.mimeType)
                    planet.tileTemplate
                } else {
                    null
                }
            onProgress(finalProgress)
            finalProgress to committedTemplate
        }

    internal fun fetchAndCacheOrNull(
        url: String,
        forceRefresh: Boolean,
    ): CachedMapResource? {
        val normalized = normalizeUrl(url)
        if (!forceRefresh) {
            readOrNull(normalized)?.let { return it }
        }
        val fetched = fetchRawOrNull(normalized) ?: return null
        write(normalized, fetched.body, fetched.mimeType)
        return fetched
    }

    private fun fetchRawOrNull(url: String): CachedMapResource? {
        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", femtoUserAgent())
                .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 204) {
                    return@use CachedMapResource(
                        body = ByteArray(0),
                        mimeType = inferMimeType(url),
                    )
                }
                if (response.code !in 200..299) return@use null
                val body = response.body.bytes()
                val mime =
                    response
                        .header("Content-Type")
                        ?.substringBefore(';')
                        ?.trim()
                        ?.ifBlank { null }
                        ?: inferMimeType(url)
                CachedMapResource(body = body, mimeType = mime)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.d(TAG, "fetch failed for $url: ${e.message}")
            null
        }
    }

    private fun fileFor(url: String): File = File(cacheDir, "${sha256Hex(url)}$CACHE_FILE_EXT")

    companion object {
        fun hostsFromUrls(urls: Iterable<String>): Set<String> =
            urls.mapNotNull { it.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT) }.toSet()
    }
}

private val CORS_HEADERS = mapOf("Access-Control-Allow-Origin" to "*")

private fun CachedMapResource.toWebResourceResponse(): WebResourceResponse =
    if (body.isEmpty()) {
        emptyNoContentResponse(mimeType)
    } else {
        WebResourceResponse(
            mimeType,
            null,
            200,
            "OK",
            CORS_HEADERS,
            ByteArrayInputStream(body),
        )
    }

private fun emptyNoContentResponse(mimeType: String = "application/x-protobuf"): WebResourceResponse =
    WebResourceResponse(
        mimeType,
        null,
        204,
        "No Content",
        CORS_HEADERS,
        ByteArrayInputStream(ByteArray(0)),
    )

internal fun normalizeUrl(url: String): String {
    val withoutFragment = url.substringBefore('#')
    val queryIdx = withoutFragment.indexOf('?')
    return if (queryIdx >= 0) {
        val pathPart = withoutFragment.substring(0, queryIdx).replace("+", "%20")
        pathPart + withoutFragment.substring(queryIdx)
    } else {
        withoutFragment.replace("+", "%20")
    }
}

internal fun isOfflineEmptyFallbackPath(url: String): Boolean {
    val path = url.substringBefore('?').lowercase(Locale.ROOT)
    return path.endsWith(".pbf") ||
        path.endsWith(".mvt") ||
        path.contains("/natural_earth/") ||
        path.contains("/fonts/")
}

private fun defaultTileHttpClient(): OkHttpClient =
    HttpClients.plain
        .newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

private fun inferMimeType(url: String): String =
    when {
        url.endsWith(".pbf", ignoreCase = true) -> "application/x-protobuf"
        url.endsWith(".png", ignoreCase = true) -> "image/png"
        url.endsWith(".json", ignoreCase = true) || url.endsWith("/planet", ignoreCase = true) -> "application/json"
        else -> "application/octet-stream"
    }

private fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
}

/** Extract the first `"tiles"` URL template from an OpenFreeMap TileJSON document. */
internal fun parseTileTemplate(tileJsonBytes: ByteArray): String? =
    try {
        val root = Json.parseToJsonElement(tileJsonBytes.decodeToString()).jsonObject
        root["tiles"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonPrimitive
            ?.content
    } catch (_: Exception) {
        null
    }

/**
 * Build the complete ordered list of URLs to prefetch for [bounds]:
 * hosted styles, sprites, English + Arabic Noto Sans glyphs, low-zoom Natural Earth
 * basemap PNGs (z0..6), and all OpenFreeMap vector tiles across [minZoom]..[maxZoom].
 */
internal fun buildPrefetchUrls(
    tileHost: String,
    tileTemplate: String,
    bounds: GeoBounds,
    minZoom: Int,
    maxZoom: Int,
): List<String> {
    val host = tileHost.trimEnd('/')
    val urls = ArrayList<String>(2048)

    // Hosted OpenFreeMap style JSONs so color-scheme switching works offline too.
    for (styleName in HOSTED_STYLE_NAMES) {
        urls.add("$host/styles/$styleName")
    }

    // OpenFreeMap sprites (1x and 2x)
    urls.add("$host/sprites/ofm_f384/ofm.json")
    urls.add("$host/sprites/ofm_f384/ofm.png")
    urls.add("$host/sprites/ofm_f384/ofm@2x.json")
    urls.add("$host/sprites/ofm_f384/ofm@2x.png")

    // Noto Sans glyphs covering Latin + Arabic blocks used in Bahrain & English maps
    for (font in PREFETCH_FONTS) {
        for (range in PREFETCH_GLYPH_RANGES) {
            urls.add("$host/fonts/$font/$range.pbf")
        }
    }

    // Low-zoom shaded Natural Earth raster basemap used by light / standard-light styles
    for (tile in tilesInBounds(bounds, minZoom = 0, maxZoom = DEFAULT_NE2SR_MAX_ZOOM)) {
        urls.add("$host/natural_earth/ne2sr/${tile.z}/${tile.x}/${tile.y}.png")
    }

    // Vector tiles for the requested bounds
    for (tile in tilesInBounds(bounds, minZoom = minZoom, maxZoom = maxZoom)) {
        urls.add(expandTileUrl(tileTemplate, tile))
    }

    return urls
}

private val HOSTED_STYLE_NAMES =
    listOf(
        "positron",
        "bright",
        "liberty",
        "dark",
        "fiord",
    )

private val PREFETCH_FONTS =
    listOf(
        "Noto%20Sans%20Regular",
        "Noto%20Sans%20Bold",
        "Noto%20Sans%20Italic",
    )

private val PREFETCH_GLYPH_RANGES =
    listOf(
        "0-255",
        "256-511",
        "1536-1791",
        "64256-64511",
        "65024-65279",
        "65280-65535",
    )
