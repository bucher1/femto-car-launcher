package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.ClockStyle
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState

// Streamlined Clock category rows (12-hour format, km/h, and °C are locked defaults).
@Composable
internal fun UnitsSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
) = SettingsGroup(modifier = modifier) {
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_clock_style),
            options =
                listOf(
                    ClockStyle.CALENDAR_BAR to stringResource(R.string.settings_clock_style_calendar_bar),
                    ClockStyle.INLINE_SPLIT to stringResource(R.string.settings_clock_style_inline_split),
                    ClockStyle.TWO_TONE_SPLIT to stringResource(R.string.settings_clock_style_two_tone),
                    ClockStyle.ACCENT_BAR_HUD to stringResource(R.string.settings_clock_style_accent_hud),
                    ClockStyle.FLOATING_HUD to stringResource(R.string.settings_clock_style_floating_hud),
                    ClockStyle.COMPACT_CHIP to stringResource(R.string.settings_clock_style_compact_chip),
                    ClockStyle.CLASSIC to stringResource(R.string.settings_clock_style_classic),
                ),
            selected = uiState.display.clockStyle,
            onSelect = { onAction(SettingsAction.SetClockStyle(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        SwitchRow(
            title = stringResource(R.string.settings_group_clock_date),
            checked = uiState.display.clockShowDate,
            onCheckedChange = { onAction(SettingsAction.SetClockShowDate(it)) },
            shapes = shapes,
        )
    }
}
