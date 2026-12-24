package io.github.seijikohara.femto.data.display

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class SolarCalculatorTest {
    @Test
    fun `bahrain midday is light`() {
        // 12:00 AST (09:00 UTC) on Dec 24 in Bahrain (26.2285N, 50.5860E)
        val middayUtc = ZonedDateTime.of(2026, 12, 24, 9, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        assertFalse(SolarCalculator.isDarkAt(middayUtc))
    }

    @Test
    fun `bahrain midnight is dark`() {
        // 00:00 AST (21:00 UTC) on Dec 24 in Bahrain
        val midnightUtc = ZonedDateTime.of(2026, 12, 24, 21, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        assertTrue(SolarCalculator.isDarkAt(midnightUtc))
    }
}
