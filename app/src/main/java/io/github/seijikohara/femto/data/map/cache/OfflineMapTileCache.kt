package io.github.seijikohara.femto.data.map.cache

import android.content.Context
import android.webkit.WebResourceResponse
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.femtoUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val CACHE_DIR_NAME = "offline_tile_cache"
private const val ENTRY_EXTENSION = ".tile"
private const val TEMP_EXTENSION = ".tmp"
private const val USER_AGENT_HEADER = "User-Agent"
private const val MAX_MIME_BYTES = 256
private const val CONNECT_TIMEOUT_SECONDS = 8L
private const val READ_TIMEOUT_SECONDS = 15L
private const val PREFETCH_CONCURRENCY = 6

private val SpriteFiles = listOf("ofm.json", "ofm.png", "ofm@2x.json", "ofm@2x.png")
private val FontStacks = listOf("Noto Sans Regular", "Noto Sans Bold", "Noto Sans Italic")
private val GlyphRanges =
    listOf(
        "0-255",
        "256-511",
        "1536-1791",
        "64256-64511",
        "65024-65279",
        "65280-65535",
    )

private val CorsHeaders =
    mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
    )

private val TileJsonFormat = Json { ignoreUnknownKeys = true }

/** Cached HTTP response payload and MIME type stored on disk. */
internal data class CachedMapResource(
    val bytes: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is CachedMapResource && mimeType == other.mimeType && bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()
}

/** Disk usage summary for [OfflineMapTileCache]. */
internal data class MapCacheStats(
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
)

/**
 * Persistent disk cache for OpenStreetMap / OpenFreeMap vector tiles, TileJSON, sprites, font glyphs, and Natural
 * Earth low-zoom raster tiles. Stored under `filesDir` rather than `cacheDir` so Android does not evict a user's
 * downloaded country map under memory pressure.
 *
 * Each entry is stored atomically in a single file (`[mimeLength:2][mimeUtf8][body]`). Responses fetched via OkHttp
 * are transparently decompressed, so entries served back to WebView carry no `Content-Encoding` header.
 */
internal class OfflineMapTileCache(
    private val cacheDir: File,
    private val client: OkHttpClient = defaultTileClient(),
    private val userAgent: String = femtoUserAgent,
) {
    /** Return whether [url] is an HTTPS GET target on one of [allowedHosts]. */
    fun isCacheableUrl(
        url: String,
        allowedHosts: Set<String>,
    ): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.isHttps && parsed.host.lowercase() in allowedHosts
    }

    /** Read [url] from disk, or return null on a miss or corrupt entry. */
    fun readOrNull(url: String): CachedMapResource? {
        val file = entryFile(url)
        if (!file.isFile) return null
        return runCatching {
            DataInputStream(FileInputStream(file).buffered()).use { input ->
                val mimeLen = input.readUnsignedShort()
                if (mimeLen == 0 || mimeLen > MAX_MIME_BYTES) return null
                val mimeBytes = ByteArray(mimeLen)
                input.readFully(mimeBytes)
                val body = input.readBytes()
                CachedMapResource(body, mimeBytes.decodeToString())
            }
        }.getOrNull()
    }

    /** Atomically store [bytes] and [mimeType] under [url]. */
    fun write(
        url: String,
        bytes: ByteArray,
        mimeType: String,
    ) {
        val mimeBytes = mimeType
            .substringBefore(';')
            .trim()
            .ifBlank { "application/octet-stream" }
            .encodeToByteArray()
        if (mimeBytes.size > MAX_MIME_BYTES) return
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return
        val target = entryFile(url)
        val tmp = File(cacheDir, "${cacheKey(url)}$TEMP_EXTENSION")
        runCatching {
            DataOutputStream(FileOutputStream(tmp).buffered()).use { output ->
                output.writeShort(mimeBytes.size)
                output.write(mimeBytes)
                output.write(bytes)
            }
            moveAtomically(tmp, target)
        }.onFailure {
            tmp.delete()
        }
    }

    /**
     * Serve [url] from disk if cached; on a miss while [online], fetch through OkHttp, save to disk, and return it.
     * Returns null for non-cacheable hosts or when offline and not cached.
     */
    fun interceptOrNull(
        url: String,
        allowedHosts: Set<String>,
        online: Boolean,
    ): WebResourceResponse? {
        if (!isCacheableUrl(url, allowedHosts)) return null
        val cached = readOrNull(url) ?: if (online) fetchAndCacheOrNull(url, forceRefresh = false) else null
        return cached?.let { resource ->
            WebResourceResponse(
                resource.mimeType,
                null,
                200,
                "OK",
                CorsHeaders,
                ByteArrayInputStream(resource.bytes),
            )
        }
    }

    /**
     * Download [url] via OkHttp and save it on success. Returns null on HTTP 204/404 or network failure.
     * When [forceRefresh] is false and the entry is already cached, returns the cached entry without hitting the wire.
     */
    fun fetchAndCacheOrNull(
        url: String,
        forceRefresh: Boolean,
    ): CachedMapResource? {
        if (!forceRefresh) {
            readOrNull(url)?.let { return it }
        }
        val request =
            Request
                .Builder()
                .url(url)
                .header(USER_AGENT_HEADER, userAgent)
                .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (response.code != 200) return null
                val bytes = response.body.bytes()
                val mimeType =
                    response.header("Content-Type")?.substringBefore(';')?.trim()
                        ?: guessMimeType(url)
                CachedMapResource(bytes, mimeType).also { write(url, it.bytes, it.mimeType) }
            }
        }.getOrNull()
    }

    /**
     * Pre-download the TileJSON, sprites, Latin+Arabic font glyphs, low-zoom Natural Earth raster tiles, and all
     * vector tiles covering [bounds] from [tileHost]. Reports progress as `(completed, total)`.
     */
    suspend fun prefetchBounds(
        tileHost: String,
        bounds: GeoBounds,
        minZoom: Int = DEFAULT_CACHE_MIN_ZOOM,
        maxZoom: Int = DEFAULT_CACHE_MAX_ZOOM,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): MapCacheStats =
        withContext(Dispatchers.IO) {
            val host = tileHost.trimEnd('/')
            val tileJsonUrl = "$host/planet"
            val tileJson =
                fetchAndCacheOrNull(tileJsonUrl, forceRefresh = true)
                    ?: error("Could not reach tile server")
            val tileTemplate = parseTileTemplate(tileJson.bytes)
            val urls = buildPrefetchUrls(host, tileTemplate, bounds, minZoom, maxZoom)
            val total = urls.size + 1
            val completed = AtomicInteger(1)
            onProgress(1, total)

            val semaphore = Semaphore(PREFETCH_CONCURRENCY)
            coroutineScope {
                urls
                    .map { url ->
                        async {
                            semaphore.withPermit {
                                fetchAndCacheOrNull(url, forceRefresh = false)
                                val done = completed.incrementAndGet()
                                if (done % 10 == 0 || done == total) {
                                    onProgress(done, total)
                                }
                            }
                        }
                    }.awaitAll()
            }
            stats()
        }

    /** Compute the number of cached entries and their combined size on disk. */
    fun stats(): MapCacheStats {
        val files = cacheDir.listFiles { file -> file.isFile && file.name.endsWith(ENTRY_EXTENSION) }.orEmpty()
        return MapCacheStats(
            fileCount = files.size,
            totalBytes = files.sumOf(File::length),
        )
    }

    /** Delete every cached entry and leftover temporary file. */
    fun clear(): MapCacheStats {
        cacheDir
            .listFiles { file ->
                file.isFile && (file.name.endsWith(ENTRY_EXTENSION) || file.name.endsWith(TEMP_EXTENSION))
            }?.forEach(File::delete)
        return stats()
    }

    private fun entryFile(url: String): File = File(cacheDir, "${cacheKey(url)}$ENTRY_EXTENSION")

    companion object {
        fun of(context: Context): OfflineMapTileCache = OfflineMapTileCache(File(context.filesDir, CACHE_DIR_NAME))

        /** Extract lowercase hostnames from a list of base URLs for [isCacheableUrl]. */
        fun hostsFromUrls(urls: Iterable<String>): Set<String> =
            urls.mapNotNullTo(HashSet()) { it.toHttpUrlOrNull()?.host?.lowercase() }
    }
}

internal fun buildPrefetchUrls(
    tileHost: String,
    tileTemplate: String,
    bounds: GeoBounds,
    minZoom: Int = DEFAULT_CACHE_MIN_ZOOM,
    maxZoom: Int = DEFAULT_CACHE_MAX_ZOOM,
): List<String> {
    val host = tileHost.trimEnd('/')
    val sprites = SpriteFiles.map { "$host/sprites/ofm_f384/$it" }
    val fonts =
        FontStacks.flatMap { stack ->
            val encodedStack = stack.replace(" ", "%20")
            GlyphRanges.map { range -> "$host/fonts/$encodedStack/$range.pbf" }
        }
    val ne2sr =
        tilesInBounds(bounds, minZoom = 0, maxZoom = DEFAULT_NE2SR_MAX_ZOOM)
            .map { coord -> "$host/natural_earth/ne2sr/${coord.z}/${coord.x}/${coord.y}.png" }
    val vectorTiles =
        tilesInBounds(bounds, minZoom = minZoom, maxZoom = maxZoom)
            .map { coord -> expandTileUrl(tileTemplate, coord) }
    return (sprites + fonts + ne2sr + vectorTiles).distinct()
}

internal fun parseTileTemplate(tileJsonBytes: ByteArray): String =
    runCatching {
        val root = TileJsonFormat.parseToJsonElement(tileJsonBytes.decodeToString()).jsonObject
        val tiles = root["tiles"]?.jsonArray ?: error("TileJSON missing tiles array")
        tiles.firstOrNull()?.jsonPrimitive?.content ?: error("TileJSON tiles array empty")
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        error("Invalid TileJSON: ${error.message}")
    }

private fun cacheKey(url: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(url.encodeToByteArray())
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(HEX_CHARS[value ushr 4])
            append(HEX_CHARS[value and 0x0F])
        }
    }
}

private const val HEX_CHARS = "0123456789abcdef"

private fun moveAtomically(
    source: File,
    target: File,
) {
    try {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun guessMimeType(url: String): String =
    when {
        url.endsWith(".pbf") -> "application/vnd.mapbox-vector-tile"
        url.endsWith(".png") -> "image/png"
        url.endsWith(".json") -> "application/json"
        else -> "application/octet-stream"
    }

private fun defaultTileClient(): OkHttpClient =
    HttpClients.plain
        .newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
