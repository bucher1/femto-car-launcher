package io.github.seijikohara.femto.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.ClockStyle
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.display.SettingsSectionId
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.SettingsForCapture
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SettingsScreenTest {
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val dockPositionLabel = stringRes(R.string.settings_group_dock_position)
    private val themeLabel = stringRes(R.string.settings_group_theme)
    private val darkLabel = stringRes(R.string.settings_theme_dark)
    private val tealAccentLabel = stringRes(R.string.settings_accent_teal)
    private val clockStyleLabel = stringRes(R.string.settings_clock_style)
    private val clockDateLabel = stringRes(R.string.settings_group_clock_date)
    private val minimalSpeedLabel = stringRes(R.string.settings_minimal_speedometer)
    private val mapNorthUpLabel = stringRes(R.string.settings_group_map_north_up)
    private val resetLabel = stringRes(R.string.settings_reset_to_defaults)
    private val resetConfirmLabel = stringRes(R.string.settings_reset_confirm)
    private val matchAppThemeLabel = stringRes(R.string.settings_map_match_theme)
    private val mapStyleLabel = stringRes(R.string.settings_group_map_style)

    @Test
    fun renders_appearance_section_with_dock_controls() {
        setScreen(category = R.string.settings_section_appearance)
        rule.onNodeWithText(dockPositionLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun tapping_theme_dark_dispatches_set_theme_mode() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(onAction = { actions += it }, category = R.string.settings_section_appearance)
        rule.onNodeWithText(themeLabel).performScrollTo().performClick()
        rule.onNodeWithText(darkLabel).performClick()
        assertEquals(listOf(SettingsAction.SetThemeMode(ThemeMode.DARK)), actions)
        rule.waitForIdle()
    }

    @Test
    fun tapping_an_accent_swatch_dispatches_set_accent_color() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(onAction = { actions += it }, category = R.string.settings_section_appearance)
        rule.onNodeWithContentDescription(tealAccentLabel).performScrollTo().performClick()
        assertEquals(listOf(SettingsAction.SetAccentColor(AccentColor.TEAL)), actions)
        rule.waitForIdle()
    }

    @Test
    fun turning_off_match_app_theme_shows_map_style() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(
            uiState = SettingsUiState.Initial.copy(
                display = DisplaySettings.Default.copy(mapStyle = MapStyleSetting.DARK),
            ),
            onAction = { actions += it },
            category = R.string.settings_section_appearance,
        )
        rule.onNodeWithText(matchAppThemeLabel).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(mapStyleLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun clock_section_dispatches_date_toggle_and_style() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(onAction = { actions += it }, category = R.string.settings_section_clock)
        rule.onNodeWithText(clockStyleLabel).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(clockDateLabel).performScrollTo().performClick()
        assertEquals(listOf(SettingsAction.SetClockShowDate(false)), actions)
        rule.waitForIdle()
    }

    @Test
    fun panels_section_toggles_minimal_speedometer() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(onAction = { actions += it }, category = R.string.settings_section_panels)
        rule.onNodeWithText(minimalSpeedLabel).performScrollTo().performClick()
        assertEquals(listOf(SettingsAction.SetMinimalSpeedometer(false)), actions)
        rule.waitForIdle()
    }

    @Test
    fun map_section_toggles_north_up() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(onAction = { actions += it }, category = R.string.settings_section_map)
        rule.onNodeWithText(mapNorthUpLabel).performScrollTo().performClick()
        assertEquals(listOf(SettingsAction.SetMapNorthUp(true)), actions)
        rule.waitForIdle()
    }

    @Test
    fun system_section_resets_to_defaults() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(onAction = { actions += it }, category = R.string.settings_group_system)
        rule.onNodeWithText(resetLabel).performScrollTo().performClick()
        rule.onNodeWithText(resetConfirmLabel).performClick()
        assertEquals(1, actions.count { it is SettingsAction.ResetSettings })
        val reset = actions.single() as SettingsAction.ResetSettings
        assertEquals(SettingsSectionId.entries.toSet(), reset.sections)
        rule.waitForIdle()
    }

    @Test
    fun default_clock_style_is_calendar_bar() {
        assertEquals(ClockStyle.CALENDAR_BAR, DisplaySettings.Default.clockStyle)
    }

    private fun setScreen(
        uiState: SettingsUiState = SettingsUiState.Initial,
        onAction: (SettingsAction) -> Unit = {},
        category: Int? = null,
    ) {
        rule.setContent {
            SettingsForCapture(initialCategory = null, uiState = uiState, onAction = onAction)
        }
        rule.waitForIdle()
        if (category != null) {
            val title = stringRes(category)
            val desc = stringRes(R.string.settings_category_select, title)
            rule.onNodeWithContentDescription(desc).performScrollTo().performClick()
            rule.waitForIdle()
        }
    }
}
