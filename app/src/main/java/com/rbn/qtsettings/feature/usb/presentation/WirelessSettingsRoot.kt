package com.rbn.qtsettings.feature.usb.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.PermissionWarningCard
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsSwitchRow

@Composable
fun WirelessSettingsRoot(
    viewModel: UsbSettingsViewModel,
    onShowPermissionHelp: () -> Unit,
    onOpenDeveloperOptions: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val system = state.system
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!state.hasPermission) PermissionWarningCard(onShowPermissionHelp)
        SettingsGroup(items = listOf(1, 2, 3), itemKey = { it }) { item ->
            when (item) {
                1 -> SettingsSwitchRow(
                    title = stringResource(R.string.tile_label_wireless_debugging),
                    checked = system.wireless,
                    onCheckedChange = { viewModel.onAction(UsbSettingsAction.ToggleWireless) },
                    icon = Icons.Default.Adb,
                    enabled = state.hasPermission && (system.developerOptions || system.wireless)
                )
                2 -> SettingsNavigationRow(
                    title = stringResource(R.string.button_open_developer_options),
                    icon = Icons.Outlined.Settings,
                    onClick = onOpenDeveloperOptions,
                    summary = stringResource(if (system.developerOptions) R.string.developer_options_enabled_status
                        else R.string.developer_options_disabled_status)
                )
                3 -> SettingsSwitchRow(
                    title = stringResource(R.string.setting_require_unlock),
                    checked = state.settings.wirelessRequireUnlock,
                    onCheckedChange = { viewModel.onAction(UsbSettingsAction.WirelessRequireUnlock(it)) },
                    summary = stringResource(R.string.setting_require_unlock_desc),
                    icon = Icons.Outlined.Lock
                )
            }
        }
    }
}
