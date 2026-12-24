package io.github.seijikohara.femto.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.ui.common.FemtoModalSheet

/**
 * Settings presented as a Material 3 [ModalBottomSheet] over the dashboard: the
 * dashboard stays composed underneath, so settings read as an overlay the user
 * dismisses by swiping down, tapping the scrim, or the header back button —
 * rather than a full-screen swap. The sheet keys its height off the viewport via
 * [FemtoDimens.SettingsSheetHeightFraction] so the master-detail rail / list
 * and detail pane both have room to breathe. [SettingsRoute] supplies the
 * content inside the height-bounded [Box] so its category rail / list and
 * detail pane scroll independently within the sheet.
 *
 * No standalone preview: a [ModalBottomSheet] renders in a popup window Compose
 * previews do not capture, so [SettingsScreen]'s own @PreviewLightDark covers the
 * settings content.
 */
@Composable
internal fun SettingsSheet(
    destinations: SettingsDestinations,
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
    // Opened by the dashboard's update prompt: the sheet opens fully expanded
    // (see SettingsSheetFrame) and SettingsRoute starts the update.
    startUpdate: Boolean = false,
) = SettingsSheetFrame(
    onDismiss = onDismiss,
    fullscreen = fullscreen,
    modifier = modifier,
    openExpanded = true,
) {
    SettingsRoute(
        onBack = onDismiss,
        destinations = destinations,
        startUpdate = startUpdate,
    )
}

/**
 * The sheet [SettingsSheet] shows [content] in: full width, and as tall as
 * [FemtoDimens.SettingsSheetHeightFraction] of the window.
 *
 * [openExpanded] skips the partly expanded state the sheet otherwise opens
 * to. Partly expanded, the sheet shows only its top half on a landscape head
 * unit, so when the dashboard's update prompt opens the sheet to start an
 * update, the "Update to" row the user just triggered, and its progress,
 * would sit below the fold.
 */
@Composable
internal fun SettingsSheetFrame(
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
    openExpanded: Boolean = false,
    content: @Composable () -> Unit,
) = FemtoModalSheet(
    onDismiss = onDismiss,
    fullscreen = fullscreen,
    heightFraction = 0.86f,
    modifier = modifier,
    skipPartiallyExpanded = openExpanded,
    // Cap the sheet at 840dp: wider than Material 3's 640dp default so the
    // two-pane master-detail layout engages, while keeping controls compact
    // and readable on wide 12.5" head-unit displays instead of stretching full-width.
    sheetMaxWidth = 840.dp,
    content = content,
)
