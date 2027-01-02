package com.rbn.qtsettings.feature.usb.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ToggleOn
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.SettingsWarningCard
import com.rbn.qtsettings.core.designsystem.TileAddAction
import com.rbn.qtsettings.core.designsystem.TileCategory
import com.rbn.qtsettings.core.designsystem.TileOverviewPage
import com.rbn.qtsettings.core.designsystem.TileStatus
import com.rbn.qtsettings.core.designsystem.autoRevertStatus

/** Overview callbacks describe feature destinations; the app owns the back stack. */
@Composable
fun UsbSettingsScreen(
    state: UsbSettingsState,
    onAction: (UsbSettingsAction) -> Unit,
    onTile: () -> Unit = {},
    onAdditionalActions: () -> Unit = {},
    onRevert: () -> Unit = {},
    onShortcuts: () -> Unit = {},
    addTile: TileAddAction? = null
) {
    TileOverviewPage(
        status = TileStatus(
            title = stringResource(if (state.isUsbActive) R.string.usb_status_on else R.string.usb_status_off),
            // The tile's own icons, so a state looks the same here and in Quick Settings.
            icon = painterResource(if (state.isUsbActive) R.drawable.ic_usb_on else R.drawable.ic_usb_off),
            detail = if (state.system.developerOptions) null else stringResource(R.string.usb_dev_options_off),
            actionLabel = stringResource(R.string.status_cycle_action),
            enabled = state.hasPermission,
            onClick = { onAction(UsbSettingsAction.Cycle) }
        ),
        categories = listOf(
            TileCategory(
                stringResource(R.string.usb_menu_tile), Icons.Outlined.ToggleOn,
                summary = stringResource(R.string.usb_menu_tile_summary), onClick = onTile
            ),
            TileCategory(
                stringResource(R.string.usb_menu_actions), Icons.Outlined.Settings,
                summary = stringResource(R.string.usb_menu_actions_summary), onClick = onAdditionalActions
            ),
            TileCategory(
                stringResource(R.string.usb_menu_revert), Icons.Outlined.Timer,
                summary = stringResource(R.string.usb_menu_revert_summary),
                status = autoRevertStatus(state.settings.enableAutoRevert, state.settings.autoRevertDelaySeconds),
                onClick = onRevert
            )
        ),
        requireUnlock = state.settings.requireUnlock,
        onRequireUnlock = { onAction(UsbSettingsAction.RequireUnlock(it)) },
        onShortcuts = onShortcuts,
        addTile = addTile,
        header = if (state.withoutDevOptionsUnsupported && !state.system.developerOptions) {
            {
                SettingsWarningCard(
                    title = stringResource(R.string.usb_without_dev_options_unsupported_title),
                    message = stringResource(R.string.usb_without_dev_options_unsupported_message),
                    actionLabel = stringResource(R.string.button_enable_developer_options),
                    onAction = { onAction(UsbSettingsAction.EnableDeveloperOptions) }
                )
            }
        } else null
    )
}
