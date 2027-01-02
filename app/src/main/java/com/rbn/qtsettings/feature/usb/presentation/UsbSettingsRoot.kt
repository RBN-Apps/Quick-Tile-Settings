package com.rbn.qtsettings.feature.usb.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.PermissionWarningCard
import com.rbn.qtsettings.app.navigation.AppDestination
import com.rbn.qtsettings.app.navigation.AppRoute
import com.rbn.qtsettings.core.designsystem.AppConfirmationDialog
import com.rbn.qtsettings.core.designsystem.SettingsPageFrame
import com.rbn.qtsettings.core.designsystem.rememberTileAddAction

@Composable
fun UsbSettingsRoot(
    viewModel: UsbSettingsViewModel,
    onShowPermissionHelp: () -> Unit,
    route: AppRoute,
    onOpen: (AppDestination) -> Unit,
    /** Android 13's add-tile request; null where the system has none. */
    onAddTile: (((Boolean) -> Unit) -> Unit)? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SettingsPageFrame {
        if (!state.hasPermission) PermissionWarningCard(onShowPermissionHelp)
        when (route) {
            AppRoute.Usb -> UsbSettingsScreen(
                state,
                viewModel::onAction,
                { onOpen(AppDestination.UsbTile) },
                { onOpen(AppDestination.UsbActions) },
                { onOpen(AppDestination.UsbRevert) },
                { onOpen(AppDestination.ShortcutSettings) },
                rememberTileAddAction(onAddTile))

            AppRoute.UsbTile -> UsbTileScreen(state, viewModel::onAction)
            AppRoute.UsbActions -> UsbAdditionalActionsScreen(state, viewModel::onAction)
            AppRoute.UsbRevert -> UsbAutoRevertScreen(state, viewModel::onAction)
            else -> error("Not a USB destination")
        }
    }
    if (state.showEnableDevOptionsSuggestion) {
        AppConfirmationDialog(
            title = stringResource(R.string.usb_without_dev_options_unsupported_title),
            message = stringResource(R.string.usb_without_dev_options_unsupported_message),
            confirmLabel = stringResource(R.string.button_enable_developer_options),
            onConfirm = { viewModel.onAction(UsbSettingsAction.EnableDeveloperOptions) },
            onDismissRequest = { viewModel.onAction(UsbSettingsAction.DismissEnableDevOptionsSuggestion) },
            confirmEnabled = state.hasPermission
        )
    }
}
