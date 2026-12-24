package io.github.seijikohara.femto.ui.settings

import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.ClockStyle
import io.github.seijikohara.femto.data.display.DashboardLayoutStyle
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.MAX_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MIN_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.ui.settings.components.SettingRanges
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * Holds the settings reference page to the code: the Default column against `DisplaySettings.Default`,
 * and the Choices column of each slider row against [SettingRanges].
 */
class SettingRangesDocsTest {
    private val page = readPage()

    @Test
    fun `every settings table keeps its four columns and a bold setting name`() {
        assertEquals(emptyList(), page.shapeErrors, page.shapeErrors.joinToString("\n"))
    }

    @Test
    fun `every default on the page is the code's`() {
        val mismatches = expectedDefaults().mapNotNull { (label, code) ->
            mismatch(label, "Default", code) { it.default }
        }
        assertEquals(emptyList(), mismatches, mismatches.joinToString("\n"))
    }

    @Test
    fun `every slider range on the page is the code's`() {
        val mismatches = expectedRanges().mapNotNull { (label, code) ->
            mismatch(label, "Choices", code) { it.choices }
        }
        assertEquals(emptyList(), mismatches, mismatches.joinToString("\n"))
    }

    private fun mismatch(
        label: String,
        column: String,
        code: String,
        cell: (PageRow) -> String,
    ): String? =
        when (val row = page.rows[label]) {
            null -> {
                "$PAGE, row \"$label\": not found in a settings table"
            }

            else -> {
                cell(row)
                    .takeIf { it != code }
                    ?.let { shown ->
                        "$PAGE, row \"$label\", $column: the page says \"$shown\", the code says \"$code\""
                    }
            }
        }

    private fun expectedDefaults(): List<Pair<String, String>> {
        val display = DisplaySettings.Default
        return listOf(
            "Dashboard layout" to display.dashboardLayout.shownAs(DashboardLayoutStyle.EXECUTIVE_SPLIT to "Executive"),
            "Theme" to display.themeMode.shownAs(ThemeMode.SYSTEM to "Auto"),
            "Accent color" to display.accentColor.shownAs(AccentColor.DYNAMIC to "Dynamic"),
            "Match app theme" to display.mapStyle.shownAs(MapStyleSetting.AUTO to "On"),
            "Light scheme" to display.mapSchemeLight.shownAs(MapColorScheme.STANDARD to "Standard"),
            "Dark scheme" to display.mapSchemeDark.shownAs(MapColorScheme.STANDARD to "Standard"),
            "Dock position" to display.dockPosition.shownAs(DockPosition.BOTTOM to "Bottom"),
            "Dock width" to display.dockWidth.shownAs(DockWidth.COMPACT to "Compact"),
            "Clock style" to display.clockStyle.shownAs(ClockStyle.CALENDAR_BAR to "Date & clock bar"),
            "Show date with clock" to display.clockShowDate.onOff,
            "Music panel" to display.showMusic.onOff,
            "Auto-hide when idle" to display.musicAutoHideWhenIdle.onOff,
            "Auto-hide delay" to "${display.musicAutoHideDelaySeconds} s",
            "Cover art" to display.musicShowArt.onOff,
            "Ambient artwork glow" to display.musicAmbientGlow.onOff,
            "Track progress bar" to display.musicShowProgress.onOff,
            "Music spectrum" to display.musicSpectrum.onOff,
            "Calendar panel" to display.showCalendar.onOff,
            "Date only" to display.calendarDateOnly.onOff,
            "Weather panel" to display.showWeather.onOff,
            "Minimal speedometer" to display.minimalSpeedometer.onOff,
            "Map zoom" to "${display.mapZoom}",
            "Map tilt" to "${display.mapTiltDeg}°",
            "North up" to display.mapNorthUp.onOff,
        )
    }

    private fun expectedRanges(): List<Pair<String, String>> =
        with(SettingRanges) {
            listOf(
                "Map tilt" to "$MIN_MAP_TILT to $MAX_MAP_TILT°",
                "Map zoom" to "$MIN_MAP_ZOOM to $MAX_MAP_ZOOM",
                "Auto-hide delay" to "$MIN_MUSIC_AUTO_HIDE_DELAY to $MAX_MUSIC_AUTO_HIDE_DELAY s",
            )
        }

    private class PageRow(
        val choices: String,
        val default: String,
    )

    private class Page(
        val rows: Map<String, PageRow>,
        val shapeErrors: List<String>,
    )

    private companion object {
        const val PAGE = "docs/src/content/pages/settings.mdx"
        const val SETTINGS_HEADER = "| Setting | What it does | Choices | Default |"
        const val SEPARATOR = "| --- | --- | --- | --- |"
        val BOLD_NAME = Regex("""\*\*(.+)\*\*""")

        val Boolean.onOff get() = if (this) "On" else "Off"

        fun <T> T.shownAs(label: Pair<T, String>): String = if (this == label.first) label.second else "$this"

        fun readPage(): Page {
            val rows = mutableMapOf<String, PageRow>()
            val shapeErrors = mutableListOf<String>()
            var inSettingsTable = false
            File("../$PAGE").readLines().forEachIndexed { index, line ->
                val text = line.trim()
                when {
                    text == SETTINGS_HEADER -> {
                        inSettingsTable = true
                    }

                    !text.startsWith("|") -> {
                        inSettingsTable = false
                    }

                    !inSettingsTable || text == SEPARATOR -> {}

                    else -> {
                        val cells = text
                            .removePrefix("|")
                            .removeSuffix("|")
                            .split("|")
                            .map(String::trim)
                        val name = cells
                            .firstOrNull()
                            ?.let { BOLD_NAME.matchEntire(it) }
                            ?.groupValues
                            ?.get(1)
                        when {
                            cells.size != 4 || name == null -> {
                                shapeErrors += "$PAGE:${index + 1}: a settings row needs four cells and a bold name"
                            }

                            name in rows -> {
                                shapeErrors += "$PAGE:${index + 1}: the row \"$name\" is listed twice"
                            }

                            else -> {
                                rows[name] = PageRow(choices = cells[2], default = cells[3])
                            }
                        }
                    }
                }
            }
            return Page(rows, shapeErrors)
        }
    }
}
