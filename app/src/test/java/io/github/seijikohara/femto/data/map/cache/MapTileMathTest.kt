package io.github.seijikohara.femto.data.map.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapTileMathTest {
    @Test
    fun `bahrain tiles z0 to z14 stay compact`() {
        val tiles = tilesInBounds(BahrainBounds, minZoom = 0, maxZoom = 14)
        assertEquals(1485, tiles.size)
        assertTrue(tiles.any { it.z == 0 && it.x == 0 && it.y == 0 })
        assertTrue(tiles.any { it.z == 14 && it.x in 10481..10506 && it.y in 6948..6988 })
    }

    @Test
    fun `boundsAround builds a box centered on coordinate`() {
        val bounds = boundsAround(lat = 26.2285, lon = 50.5860, radiusKm = 20.0)
        assertTrue(bounds.minLat < 26.2285 && bounds.maxLat > 26.2285)
        assertTrue(bounds.minLon < 50.5860 && bounds.maxLon > 50.5860)
    }

    @Test
    fun `expandTileUrl substitutes z x y placeholders`() {
        val url =
            expandTileUrl(
                template = "https://tiles.example.test/planet/v1/{z}/{x}/{y}.pbf",
                coord = TileCoord(z = 14, x = 10493, y = 6963),
            )
        assertEquals("https://tiles.example.test/planet/v1/14/10493/6963.pbf", url)
    }
}
