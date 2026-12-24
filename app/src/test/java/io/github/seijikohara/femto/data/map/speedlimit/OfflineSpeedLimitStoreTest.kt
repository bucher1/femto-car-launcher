package io.github.seijikohara.femto.data.map.speedlimit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class OfflineSpeedLimitStoreTest {
    @Test
    fun `parseMaxSpeedKmh handles kmh mph and invalid tags`() {
        assertEquals(80, parseMaxSpeedKmh("80"))
        assertEquals(100, parseMaxSpeedKmh("100 km/h"))
        assertEquals(80, parseMaxSpeedKmh("50 mph"))
        assertNull(parseMaxSpeedKmh("signals"))
        assertNull(parseMaxSpeedKmh(null))
        assertNull(parseMaxSpeedKmh("999"))
    }

    @Test
    fun `parseOverpassSegments extracts road segments and lookup matches nearest aligned road`() {
        val sample =
            """
            {
              "elements": [
                {
                  "type": "way",
                  "tags": { "highway": "primary", "maxspeed": "80" },
                  "geometry": [
                    { "lat": 26.2280, "lon": 50.5800 },
                    { "lat": 26.2280, "lon": 50.5900 }
                  ]
                },
                {
                  "type": "way",
                  "tags": { "highway": "residential", "maxspeed": "40" },
                  "geometry": [
                    { "lat": 26.2275, "lon": 50.5850 },
                    { "lat": 26.2285, "lon": 50.5850 }
                  ]
                }
              ]
            }
            """.trimIndent()
        val segments = parseOverpassSegments(sample)
        assertEquals(2, segments.size)

        val dir = createTempDirectory("speed_limit_test").toFile()
        try {
            val file = File(dir, "bahrain_maxspeed.json")
            file.writeText(
                "[[26.2280,50.5800,26.2280,50.5900,80],[26.2275,50.5850,26.2285,50.5850,40]]",
                Charsets.UTF_8,
            )
            val store = OfflineSpeedLimitStore(dir)
            // Heading east (90 deg) along the 80 km/h highway near intersection
            assertEquals(80, store.lookupSpeedLimitKmh(26.22802, 50.58505, bearingDeg = 90f))
            // Heading north (0 deg) along the 40 km/h cross street
            assertEquals(40, store.lookupSpeedLimitKmh(26.22802, 50.58505, bearingDeg = 0f))
            // Far from any cached road returns null
            assertNull(store.lookupSpeedLimitKmh(26.1000, 50.5000, bearingDeg = 0f))
        } finally {
            dir.deleteRecursively()
        }
    }
}
