package io.github.seijikohara.femto.data.display

import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

internal object SolarCalculator {
    // Default fallback coordinates (Manama, Bahrain) used for Sunrise/Sunset dark
    // mode before the first GPS fix arrives on cold boot.
    internal const val DEFAULT_SOLAR_LATITUDE = 26.2285
    internal const val DEFAULT_SOLAR_LONGITUDE = 50.5860

    // Standard sunrise/sunset geometric elevation angle accounting for atmospheric
    // refraction and the solar disc radius (-0.833 degrees).
    private const val SUNRISE_SUNSET_ELEVATION_DEG = -0.833

    /**
     * Compute whether it is currently dark (before sunrise or after sunset) at
     * ([latitude], [longitude]) for [epochMillis].
     */
    internal fun isDarkAt(
        epochMillis: Long,
        latitude: Double = DEFAULT_SOLAR_LATITUDE,
        longitude: Double = DEFAULT_SOLAR_LONGITUDE,
    ): Boolean = isDarkAt(latitude, longitude, Instant.ofEpochMilli(epochMillis))

    /**
     * Compute whether it is currently dark (before sunrise or after sunset) at
     * ([latitude], [longitude]) for [instant] using standard NOAA solar position
     * equations. Pure offline math, accurate to ~1 minute worldwide.
     */
    internal fun isDarkAt(
        latitude: Double,
        longitude: Double,
        instant: Instant = Instant.now(),
    ): Boolean = solarElevationDegrees(latitude, longitude, instant) < SUNRISE_SUNSET_ELEVATION_DEG

    internal fun solarElevationDegrees(
        latitude: Double,
        longitude: Double,
        instant: Instant,
    ): Double {
        val utc = instant.atZone(ZoneOffset.UTC)
        val dayOfYear = utc.dayOfYear
        val fractionalHour = utc.hour + utc.minute / 60.0 + utc.second / 3600.0
        // Fractional year (radians)
        val gamma = 2.0 * Math.PI / 365.0 * (dayOfYear - 1 + (fractionalHour - 12.0) / 24.0)
        // Equation of time (minutes)
        val eqTime =
            229.18 * (
                0.000075 +
                    0.001868 * cos(gamma) -
                    0.032077 * sin(gamma) -
                    0.014615 * cos(2.0 * gamma) -
                    0.040849 * sin(2.0 * gamma)
            )
        // Solar declination angle (radians)
        val decl =
            0.006918 -
                0.399912 * cos(gamma) +
                0.070257 * sin(gamma) -
                0.006758 * cos(2.0 * gamma) +
                0.000907 * sin(2.0 * gamma) -
                0.002697 * cos(3.0 * gamma) +
                0.00148 * sin(3.0 * gamma)

        val timeOffsetMin = eqTime + 4.0 * longitude
        val trueSolarTimeMin = (fractionalHour * 60.0 + timeOffsetMin + 1440.0) % 1440.0
        val hourAngleDeg = trueSolarTimeMin / 4.0 - 180.0
        val hourAngleRad = Math.toRadians(hourAngleDeg)
        val latRad = Math.toRadians(latitude)

        val sinElev = (sin(latRad) * sin(decl) + cos(latRad) * cos(decl) * cos(hourAngleRad)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(asin(sinElev))
    }
}
