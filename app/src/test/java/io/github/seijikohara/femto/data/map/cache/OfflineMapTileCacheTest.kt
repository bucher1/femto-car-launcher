package io.github.seijikohara.femto.data.map.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineMapTileCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `write and readOrNull round trip bytes and mime type`() {
        val cache = OfflineMapTileCache(tempFolder.newFolder("cache"))
        val url = "https://tiles.example.test/planet/v1/14/10493/6963.pbf"
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        cache.write(url, payload, "application/vnd.mapbox-vector-tile; charset=utf-8")

        val restored = cache.readOrNull(url)
        assertNotNull(restored)
        assertEquals(CachedMapResource(payload, "application/vnd.mapbox-vector-tile"), restored)
        assertEquals(1, cache.stats().fileCount)
        assertTrue(cache.stats().totalBytes > payload.size)
    }

    @Test
    fun `isCacheableUrl restricts to https and allowed hosts`() {
        val cache = OfflineMapTileCache(tempFolder.newFolder("cache"))
        val allowed = OfflineMapTileCache.hostsFromUrls(listOf("https://tiles.example.test"))
        assertTrue(cache.isCacheableUrl("https://tiles.example.test/planet", allowed))
        assertFalse(cache.isCacheableUrl("http://tiles.example.test/planet", allowed))
        assertFalse(cache.isCacheableUrl("https://other.example.test/planet", allowed))
    }

    @Test
    fun `clear removes all cached entries`() {
        val cache = OfflineMapTileCache(tempFolder.newFolder("cache"))
        val url = "https://tiles.example.test/sprites/ofm_f384/ofm.json"
        cache.write(url, "{}".encodeToByteArray(), "application/json")
        assertEquals(1, cache.stats().fileCount)

        val after = cache.clear()
        assertEquals(0, after.fileCount)
        assertEquals(0L, after.totalBytes)
        assertNull(cache.readOrNull(url))
    }

    @Test
    fun `parseTileTemplate extracts first tile URL template`() {
        val json = """{"tilejson":"3.0.0","tiles":["https://tiles.example.test/planet/v1/{z}/{x}/{y}.pbf"]}"""
        assertEquals(
            "https://tiles.example.test/planet/v1/{z}/{x}/{y}.pbf",
            parseTileTemplate(json.encodeToByteArray()),
        )
    }

    @Test
    fun `buildPrefetchUrls includes sprites fonts natural earth and vector tiles`() {
        val urls =
            buildPrefetchUrls(
                tileHost = "https://tiles.example.test/",
                tileTemplate = "https://tiles.example.test/planet/v1/{z}/{x}/{y}.pbf",
                bounds = BahrainBounds,
                minZoom = 0,
                maxZoom = 1,
            )
        assertTrue(urls.contains("https://tiles.example.test/sprites/ofm_f384/ofm.json"))
        assertTrue(urls.contains("https://tiles.example.test/fonts/Noto%20Sans%20Regular/1536-1791.pbf"))
        assertTrue(urls.contains("https://tiles.example.test/natural_earth/ne2sr/0/0/0.png"))
        assertTrue(urls.contains("https://tiles.example.test/planet/v1/0/0/0.pbf"))
    }
}
