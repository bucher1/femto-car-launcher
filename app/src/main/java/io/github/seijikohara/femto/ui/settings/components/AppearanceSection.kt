package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.DashboardLayoutStyle
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.theme.DynamicAccentSweep
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.LocalFemtoDarkTheme
import io.github.seijikohara.femto.ui.theme.accentSeedColor

// Streamlined Appearance & Layout rows: dashboard preset, theme, accent, map colors, and dock.
@Composable
internal fun AppearanceSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier = modifier) {
    val lightSchemeShown = uiState.display.mapStyle != MapStyleSetting.DARK
    val darkSchemeShown = uiState.display.mapStyle != MapStyleSetting.LIGHT
    SettingsGroup {
        item { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_dashboard_layout),
                options =
                    listOf(
                        DashboardLayoutStyle.EXECUTIVE_SPLIT to stringResource(R.string.settings_layout_executive),
                        DashboardLayoutStyle.COCKPIT_HUD to stringResource(R.string.settings_layout_cockpit_hud),
                        DashboardLayoutStyle.CLASSIC to stringResource(R.string.settings_layout_classic),
                    ),
                selected = uiState.display.dashboardLayout,
                onSelect = { onAction(SettingsAction.SetDashboardLayout(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_theme),
                options =
                    listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.settings_option_auto),
                        ThemeMode.SUNRISE_SUNSET to stringResource(R.string.settings_theme_sunrise_sunset),
                        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                        ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                    ),
                selected = uiState.display.themeMode,
                onSelect = { onAction(SettingsAction.SetThemeMode(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            AccentRow(
                selected = uiState.display.accentColor,
                onSelect = { onAction(SettingsAction.SetAccentColor(it)) },
                shapes = shapes,
            )
        }
    }
    SettingsGroup(header = stringResource(R.string.settings_subheader_map_color)) {
        item { shapes ->
            MapThemeMatchRow(
                mapStyle = uiState.display.mapStyle,
                onSelect = { onAction(SettingsAction.SetMapStyle(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = uiState.display.mapStyle != MapStyleSetting.AUTO) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_map_style),
                options =
                    listOf(
                        MapStyleSetting.LIGHT to stringResource(R.string.settings_theme_light),
                        MapStyleSetting.DARK to stringResource(R.string.settings_theme_dark),
                    ),
                selected = uiState.display.mapStyle,
                onSelect = { onAction(SettingsAction.SetMapStyle(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = lightSchemeShown) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_map_scheme_light),
                options =
                    listOf(
                        MapColorScheme.STANDARD to stringResource(R.string.settings_map_scheme_standard),
                        MapColorScheme.ACCENT to stringResource(R.string.settings_map_scheme_accent),
                        MapColorScheme.POSITRON to stringResource(R.string.settings_map_scheme_positron),
                        MapColorScheme.BRIGHT to stringResource(R.string.settings_map_scheme_bright),
                        MapColorScheme.LIBERTY to stringResource(R.string.settings_map_scheme_liberty),
                    ),
                selected = uiState.display.mapSchemeLight,
                onSelect = { onAction(SettingsAction.SetMapSchemeLight(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = darkSchemeShown) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_map_scheme_dark),
                options =
                    listOf(
                        MapColorScheme.STANDARD to stringResource(R.string.settings_map_scheme_standard),
                        MapColorScheme.ACCENT to stringResource(R.string.settings_map_scheme_accent),
                        MapColorScheme.DARK_MATTER to
                            stringResource(R.string.settings_map_scheme_dark_matter),
                        MapColorScheme.DARK to stringResource(R.string.settings_map_scheme_dark),
                        MapColorScheme.FIORD to stringResource(R.string.settings_map_scheme_fiord),
                    ),
                selected = uiState.display.mapSchemeDark,
                onSelect = { onAction(SettingsAction.SetMapSchemeDark(it)) },
                shapes = shapes,
            )
        }
    }
    SettingsGroup {
        item { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_dock_position),
                options =
                    listOf(
                        DockPosition.BOTTOM to stringResource(R.string.settings_dock_bottom),
                        DockPosition.TOP to stringResource(R.string.settings_dock_top),
                        DockPosition.LEFT to stringResource(R.string.settings_dock_left),
                        DockPosition.RIGHT to stringResource(R.string.settings_dock_right),
                    ),
                selected = uiState.display.dockPosition,
                onSelect = { onAction(SettingsAction.SetDockPosition(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = uiState.display.dockPosition.hostsHorizontalBar) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_dock_width),
                options =
                    listOf(
                        DockWidth.COMPACT to stringResource(R.string.settings_dock_width_compact),
                        DockWidth.EXTENDED to stringResource(R.string.settings_dock_width_extended),
                    ),
                selected = uiState.display.dockWidth,
                onSelect = { onAction(SettingsAction.SetDockWidth(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SwitchRow(
                title = stringResource(R.string.settings_group_dock_status),
                checked = uiState.dock.showStatusIndicators,
                onCheckedChange = { onAction(SettingsAction.SetShowDockStatusIndicators(it)) },
                shapes = shapes,
                summary = stringResource(R.string.settings_dock_status_summary),
            )
        }
        item { shapes ->
            ConfirmedActionRow(
                title = stringResource(R.string.settings_reset_dock),
                confirmTitle = stringResource(R.string.settings_reset_dock_confirm_title),
                confirmMessage = stringResource(R.string.settings_reset_dock_confirm_message),
                onConfirm = { onAction(SettingsAction.ResetDock) },
                shapes = shapes,
            )
        }
    }
}

@Composable
private fun MapThemeMatchRow(
    mapStyle: MapStyleSetting,
    onSelect: (MapStyleSetting) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) {
    val appIsDark = LocalFemtoDarkTheme.current
    SwitchRow(
        title = stringResource(R.string.settings_map_match_theme),
        summary = stringResource(R.string.settings_map_match_theme_desc),
        checked = mapStyle == MapStyleSetting.AUTO,
        onCheckedChange = { matchTheme ->
            onSelect(
                when {
                    matchTheme -> MapStyleSetting.AUTO
                    appIsDark -> MapStyleSetting.DARK
                    else -> MapStyleSetting.LIGHT
                },
            )
        },
        shapes = shapes,
        modifier = modifier,
    )
}

@Composable
private fun AccentRow(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) = SettingsSegment(shapes = shapes, modifier = modifier) {
    SegmentTitle(title = stringResource(R.string.settings_group_accent))
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AccentColor.entries.forEach { accent ->
            AccentSwatch(
                accent = accent,
                selected = accent == selected,
                onClick = { onSelect(accent) },
            )
        }
    }
}

@Composable
private fun AccentSwatch(
    accent: AccentColor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(accent.labelRes())
    val seed = accent.accentSeedColor()
    val ringColor =
        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier =
            modifier
                .size(FemtoDimens.MinTouchTarget)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val fill =
            if (seed != null) {
                Modifier.background(seed)
            } else {
                Modifier.background(Brush.sweepGradient(DynamicAccentSweep))
            }
        Box(
            modifier =
                Modifier
                    .size(if (selected) 44.dp else 38.dp)
                    .clip(CircleShape)
                    .then(fill)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = ringColor,
                        shape = CircleShape,
                    ),
        )
    }
}

private fun AccentColor.labelRes(): Int =
    when (this) {
        AccentColor.DYNAMIC -> R.string.settings_accent_dynamic
        AccentColor.BLUE -> R.string.settings_accent_blue
        AccentColor.TEAL -> R.string.settings_accent_teal
        AccentColor.GREEN -> R.string.settings_accent_green
        AccentColor.AMBER -> R.string.settings_accent_amber
        AccentColor.ORANGE -> R.string.settings_accent_orange
        AccentColor.RED -> R.string.settings_accent_red
        AccentColor.VIOLET -> R.string.settings_accent_violet
        AccentColor.PINK -> R.string.settings_accent_pink
    }
