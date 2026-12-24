package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId

// Streamlined System category: notification access, Android settings, and reset to defaults.
@Composable
internal fun SystemSection(
    categories: List<SettingsCategoryId>,
    onAction: (SettingsAction) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    modifier: Modifier = Modifier,
) = SettingsGroup(modifier = modifier) {
    item { shapes ->
        ActionRow(
            title = stringResource(R.string.settings_open_notification_access),
            onClick = onOpenNotificationAccess,
            shapes = shapes,
        )
    }
    item { shapes ->
        ActionRow(
            title = stringResource(R.string.settings_open_system_settings),
            onClick = onOpenSystemSettings,
            shapes = shapes,
        )
    }
    item { shapes -> ResetSettingsRow(categories = categories, onReset = onAction, shapes = shapes) }
}
