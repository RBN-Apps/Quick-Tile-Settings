package com.rbn.qtsettings.feature.usb.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HighlightOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsStatusRow
import com.rbn.qtsettings.core.designsystem.SettingsSwitchRow
import com.rbn.qtsettings.core.designsystem.SettingsWarningCard

/** Overview callbacks describe feature destinations; the app owns the back stack. */
@Composable
fun UsbSettingsScreen(
    state: UsbSettingsState,
    onAction: (UsbSettingsAction) -> Unit,
    onTile: () -> Unit = {},
    onAdditionalActions: () -> Unit = {},
    onRevert: () -> Unit = {},
    onShortcuts: () -> Unit = {}
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (state.withoutDevOptionsUnsupported && !state.system.developerOptions) {
            SettingsWarningCard(
                title = stringResource(R.string.usb_without_dev_options_unsupported_title),
                message = stringResource(R.string.usb_without_dev_options_unsupported_message),
                actionLabel = stringResource(R.string.button_enable_developer_options),
                onAction = { onAction(UsbSettingsAction.EnableDeveloperOptions) }
            )
        }
        SettingsGroup(items = listOf(0), itemKey = { it }) {
            SettingsStatusRow(
                stringResource(if (state.isUsbActive) R.string.usb_status_on else R.string.usb_status_off),
                if (state.isUsbActive) Icons.Outlined.CheckCircle else Icons.Outlined.HighlightOff,
                summary = if (state.system.developerOptions) null
                else stringResource(R.string.usb_dev_options_off),
                stateLabel = stringResource(R.string.status_current_state),
                actionLabel = stringResource(R.string.status_cycle_action),
                enabled = state.hasPermission,
                onClick = { onAction(UsbSettingsAction.Cycle) }
            )
        }
        DebuggingOverviewMenu(
            tileIcon = Icons.Outlined.Usb,
            actionsSummary = R.string.usb_menu_actions_summary,
            revertSummary = R.string.usb_menu_revert_summary,
            revertDelay = state.settings.autoRevertDelaySeconds.takeIf { state.settings.enableAutoRevert && it > 0 },
            requireUnlock = state.settings.requireUnlock,
            onTile = onTile,
            onAdditionalActions = onAdditionalActions,
            onRevert = onRevert,
            onShortcuts = onShortcuts,
            onRequireUnlock = { onAction(UsbSettingsAction.RequireUnlock(it)) }
        )
    }
}

@Composable
internal fun DebuggingOverviewMenu(
    tileIcon: ImageVector,
    @StringRes actionsSummary: Int,
    @StringRes revertSummary: Int,
    revertDelay: Int?,
    requireUnlock: Boolean,
    onTile: () -> Unit,
    onAdditionalActions: () -> Unit,
    onRevert: () -> Unit,
    onShortcuts: () -> Unit,
    onRequireUnlock: (Boolean) -> Unit
) {
    SettingsGroup(items = listOf(1, 2, 3, 4, 5), itemKey = { it }) { item ->
        when (item) {
            1 -> SettingsNavigationRow(
                stringResource(R.string.usb_menu_tile), tileIcon, onTile,
                summary = stringResource(R.string.usb_menu_tile_summary)
            )

            2 -> SettingsNavigationRow(
                stringResource(R.string.usb_menu_actions), Icons.Outlined.Settings, onAdditionalActions,
                summary = stringResource(actionsSummary)
            )

            3 -> SettingsNavigationRow(
                stringResource(R.string.usb_menu_revert), Icons.Outlined.Timer, onRevert,
                summary = stringResource(revertSummary),
                status = if (revertDelay != null)
                    pluralStringResource(R.plurals.usb_delay_seconds, revertDelay, revertDelay)
                else stringResource(R.string.off_state)
            )

            4 -> SettingsNavigationRow(
                stringResource(R.string.shortcut_settings_title), Icons.AutoMirrored.Outlined.Shortcut,
                onShortcuts,
                summary = stringResource(R.string.shortcut_menu_summary)
            )

            5 -> SettingsSwitchRow(
                stringResource(R.string.setting_require_unlock), requireUnlock, onRequireUnlock,
                summary = stringResource(R.string.setting_require_unlock_desc), icon = Icons.Outlined.Lock
            )
        }
    }
}
