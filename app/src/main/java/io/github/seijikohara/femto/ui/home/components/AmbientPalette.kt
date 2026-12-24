package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.max
import kotlin.math.min

internal data class AmbientPalette(
    val primary: Color,
    val secondary: Color,
)

private const val SAMPLE_GRID = 10

/**
 * Extract two rich ambient glow colors from an album cover [ImageBitmap] using
 * a lightweight 10x10 downsampled pixel scan (no extra library dependency).
 */
internal fun extractAmbientPalette(
    bitmap: ImageBitmap?,
    fallbackPrimary: Color,
    fallbackSecondary: Color,
): AmbientPalette {
    if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
        return AmbientPalette(fallbackPrimary, fallbackSecondary)
    }
    return try {
        val w = bitmap.width
        val h = bitmap.height
        val buffer = IntArray(w * h)
        bitmap.readPixels(buffer)
        val stepX = max(1, w / SAMPLE_GRID)
        val stepY = max(1, h / SAMPLE_GRID)

        var bestScore = -1f
        var bestColor = fallbackPrimary
        var secondScore = -1f
        var secondColor = fallbackSecondary

        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val argb = buffer[y * w + x]
                val r = ((argb shr 16) and 0xFF) / 255f
                val g = ((argb shr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f
                val cMax = max(r, max(g, b))
                val cMin = min(r, min(g, b))
                val delta = cMax - cMin
                val sat = if (cMax > 0.001f) delta / cMax else 0f
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                // Favor vivid, mid-bright colors that glow nicely on dark frosted glass.
                val lumWeight = 1f - kotlin.math.abs(lum - 0.52f) * 1.4f
                val score = sat * 0.75f + lumWeight.coerceAtLeast(0f) * 0.25f
                val color = Color(r, g, b, 1f)
                if (score > bestScore) {
                    if (colorDistance(color, bestColor) > 0.22f) {
                        secondScore = bestScore
                        secondColor = bestColor
                    }
                    bestScore = score
                    bestColor = color
                } else if (score > secondScore && colorDistance(color, bestColor) > 0.22f) {
                    secondScore = score
                    secondColor = color
                }
                x += stepX
            }
            y += stepY
        }
        AmbientPalette(
            primary = if (bestScore > 0.12f) bestColor else fallbackPrimary,
            secondary = if (secondScore > 0.08f) secondColor else fallbackSecondary,
        )
    } catch (_: RuntimeException) {
        AmbientPalette(fallbackPrimary, fallbackSecondary)
    }
}

private fun colorDistance(
    a: Color,
    b: Color,
): Float = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue)
