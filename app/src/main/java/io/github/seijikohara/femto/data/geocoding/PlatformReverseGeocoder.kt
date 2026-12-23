package io.github.seijikohara.femto.data.geocoding

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.util.Log
import io.github.seijikohara.femto.data.common.runCatchingUnlessCancelled
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private const val TAG = "PlatformReverseGeocoder"

/**
 * Reverse-geocode with the on-device Android [Geocoder]. This is the free,
 * ToS-free default: no public reverse-geocoding API can be shipped compliantly,
 * so the platform backend (Google's on GMS devices) is used where present and
 * degrades to no address where absent — non-GMS AI boxes commonly have no
 * backend, which [Geocoder.isPresent] reports up front.
 *
 * Follows the device locale (read per request via [localeProvider]) so no single
 * market is privileged (AGENTS.md, multi-region distribution).
 */
internal class PlatformReverseGeocoder(
    context: Context,
    // Read per request rather than captured at construction: the launcher is
    // multi-region and outlives locale changes (a phone mounted as car nav
    // crosses borders) — a captured locale would pin the geocoder's output
    // language to the old locale until the process dies (mirrors ClockRepository's
    // zoneProvider).
    private val localeProvider: () -> Locale = Locale::getDefault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ReverseGeocoder {
    private val appContext = context.applicationContext

    override suspend fun reverse(
        latitude: Double,
        longitude: Double,
    ): ShortAddress? {
        // No backend on this device (typical of non-GMS head units): the address
        // row stays empty rather than blocking on a call that can never resolve.
        if (!Geocoder.isPresent()) return null
        return withContext(ioDispatcher) {
            // Construct per request so the current locale (read now, not at
            // construction) governs the returned address language.
            val geocoder = Geocoder(appContext, localeProvider())
            runCatchingUnlessCancelled(onFailure = { Log.w(TAG, "reverse geocode failed", it) }) {
                // The minSdk-33 async listener variant; the legacy blocking
                // overload is deprecated on API 33+.
                when (
                    val answer =
                        awaitGeocode(TAG, "reverse geocode") { listener ->
                            geocoder.getFromLocation(latitude, longitude, 1, listener)
                        }
                ) {
                    is GeocodeAnswer.Addresses -> answer.list.firstOrNull()?.toShortAddressOrNull()
                    GeocodeAnswer.Error -> null
                }
            }.getOrNull()
        }
    }
}

// Open Location Code (Google Plus Code), e.g. "7J75+29X" or "849VCWC8+R9".
// Android's platform Geocoder prepends these to getAddressLine(0) when no street
// number exists (common across Bahrain and other regions).
private val PlusCodeSegmentRegex =
    Regex("^[23456789CFGHJMPQRVWX]{4,8}\\+[23456789CFGHJMPQRVWX]{2,3}$", RegexOption.IGNORE_CASE)
private val LeadingPlusCodeRegex =
    Regex("^[23456789CFGHJMPQRVWX]{4,8}\\+[23456789CFGHJMPQRVWX]{2,3}\\s+", RegexOption.IGNORE_CASE)

internal fun isPlusCode(value: String): Boolean = PlusCodeSegmentRegex.matches(value.trim())

internal fun stripPlusCodes(addressLine: String): String {
    if (addressLine.isBlank()) return ""
    val cleaned =
        addressLine
            .split(',', '،')
            .mapNotNull { raw ->
                val trimmed = raw.trim()
                when {
                    trimmed.isEmpty() || isPlusCode(trimmed) -> null
                    else -> trimmed.replace(LeadingPlusCodeRegex, "").trim().takeIf { it.isNotEmpty() }
                }
            }
    return cleaned.joinToString(", ")
}

/**
 * Reduce a platform [Address] to the dashboard's [ShortAddress], or null when it
 * carries no usable place name. [ShortAddress.line] uses the locale-formatted
 * first address line the platform produces; [ShortAddress.locality] falls
 * through the city-level fields so the weather card still names a place when the
 * primary locality is absent.
 */
internal fun Address.toShortAddressOrNull(): ShortAddress? {
    val place =
        listOfNotNull(locality, subLocality, subAdminArea, adminArea)
            .firstOrNull { !isPlusCode(it) }
            ?: return null
    return ShortAddress(
        locality = place,
        region = adminArea?.takeIf { it != place && !isPlusCode(it) },
        line = stripPlusCodes(getAddressLine(0).orEmpty()),
    )
}
