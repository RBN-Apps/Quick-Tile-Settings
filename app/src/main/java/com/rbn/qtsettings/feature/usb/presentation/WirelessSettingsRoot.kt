package com.rbn.qtsettings.feature.usb.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.navigation.AppDestination
import com.rbn.qtsettings.app.navigation.AppRoute
import com.rbn.qtsettings.core.designsystem.AppDialog
import com.rbn.qtsettings.core.designsystem.RevertDelayDialog
import com.rbn.qtsettings.core.designsystem.SettingsCycleEntryRow
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsSection
import com.rbn.qtsettings.core.designsystem.SettingsSwitchRow
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing
import com.rbn.qtsettings.feature.usb.domain.UsbSystemState
import com.rbn.qtsettings.feature.wireless.WirelessActions
import com.rbn.qtsettings.feature.wireless.WirelessSettings

@Composable
fun WirelessSettingsRoot(
    actions: WirelessActions,
    route: AppRoute,
    onOpen: (AppDestination) -> Unit,
    onOpenAccess: () -> Unit,
    onOpenDeveloperOptions: () -> Unit
) {
    val config by actions.settings.state.collectAsStateWithLifecycle()
    val system by actions.system.collectAsStateWithLifecycle()
    val access by actions.accessState.collectAsStateWithLifecycle()
    val canSwitch = access.method != null && (system.wireless || system.developerOptions ||
        config.alsoHideDevOptions || config.allowWithoutDevOptions)
    val update = actions.settings::update
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
    ) {
        when (route) {
            AppRoute.Wireless -> WirelessOverview(config, system, canSwitch, onOpen, onOpenAccess,
                onOpenDeveloperOptions, onSwitch = { actions.request() },
                onRequireUnlock = { value -> update { it.copy(requireUnlock = value) } })
            AppRoute.WirelessTile -> WirelessTileSettings(config, system.wireless, canSwitch, update,
                onSet = { actions.request(it) })
            AppRoute.WirelessActions -> WirelessAdditionalActions(config, update)
            AppRoute.WirelessRevert -> WirelessAutoRevert(config, update)
            else -> error("Not a wireless debugging destination")
        }
    }
}

@Composable
private fun WirelessOverview(
    config: WirelessSettings,
    system: UsbSystemState,
    canSwitch: Boolean,
    onOpen: (AppDestination) -> Unit,
    onOpenAccess: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onSwitch: () -> Unit,
    onRequireUnlock: (Boolean) -> Unit
) {
    SettingsGroup(items = listOf(0, 1, 2), itemKey = { it }) { row ->
        when (row) {
            0 -> SettingsSwitchRow(
                title = stringResource(R.string.tile_label_wireless_debugging),
                checked = system.wireless,
                onCheckedChange = { onSwitch() },
                enabled = canSwitch,
                icon = Icons.Default.Adb
            )
            1 -> SettingsNavigationRow(
                title = stringResource(R.string.button_open_developer_options),
                icon = Icons.Outlined.Settings,
                onClick = onOpenDeveloperOptions,
                summary = stringResource(if (system.developerOptions) R.string.developer_options_enabled_status
                    else R.string.developer_options_disabled_status)
            )
            2 -> SettingsNavigationRow(
                title = stringResource(R.string.wireless_privileged_access),
                icon = Icons.Outlined.Settings,
                onClick = onOpenAccess
            )
        }
    }
    SettingsGroup(items = listOf(0, 1, 2, 3, 4), itemKey = { it }) { row ->
        when (row) {
            0 -> SettingsNavigationRow(
                stringResource(R.string.usb_menu_tile), Icons.Default.Adb, { onOpen(AppDestination.WirelessTile) },
                summary = stringResource(R.string.usb_menu_tile_summary)
            )
            1 -> SettingsNavigationRow(
                stringResource(R.string.usb_menu_actions), Icons.Outlined.Settings,
                { onOpen(AppDestination.WirelessActions) }, summary = stringResource(R.string.wireless_menu_actions_summary)
            )
            2 -> SettingsNavigationRow(
                stringResource(R.string.usb_menu_revert), Icons.Outlined.Timer, { onOpen(AppDestination.WirelessRevert) },
                summary = stringResource(R.string.wireless_menu_revert_summary),
                status = if (config.enableAutoRevert) delayLabel(config.autoRevertDelaySeconds)
                    else stringResource(R.string.off_state)
            )
            3 -> SettingsNavigationRow(
                stringResource(R.string.shortcut_settings_title), Icons.AutoMirrored.Outlined.Shortcut,
                { onOpen(AppDestination.ShortcutSettings) }, summary = stringResource(R.string.shortcut_menu_summary)
            )
            4 -> SettingsSwitchRow(
                stringResource(R.string.setting_require_unlock), config.requireUnlock, onRequireUnlock,
                summary = stringResource(R.string.setting_require_unlock_desc), icon = Icons.Outlined.Lock
            )
        }
    }
}

@Composable
private fun WirelessTileSettings(
    config: WirelessSettings,
    enabled: Boolean,
    canSwitch: Boolean,
    update: ((WirelessSettings) -> WirelessSettings) -> Unit,
    onSet: (Boolean) -> Unit
) {
    SettingsSection(title = stringResource(R.string.usb_tile_cycle_title)) {
        Text(stringResource(R.string.usb_tile_cycle_explanation),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SettingsGroup(items = listOf(true, false), itemKey = { it }) { state ->
            val label = stringResource(if (state) R.string.shortcut_wireless_on else R.string.shortcut_wireless_off)
            SettingsCycleEntryRow(
                title = label,
                checked = if (state) config.toggleEnable else config.toggleDisable,
                onCheckedChange = { value ->
                    update { if (state) it.copy(toggleEnable = value) else it.copy(toggleDisable = value) }
                },
                isActive = enabled == state,
                activeLabel = stringResource(R.string.usb_state_active),
                activateLabel = stringResource(R.string.usb_set_active_mode, label),
                onActivate = { onSet(state) },
                icon = Icons.Default.Adb,
                enabled = true,
                activateEnabled = canSwitch
            )
        }
        if (!config.toggleEnable && !config.toggleDisable) {
            Text(stringResource(R.string.toast_no_states_enabled_wireless), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun WirelessAdditionalActions(
    config: WirelessSettings,
    update: ((WirelessSettings) -> WirelessSettings) -> Unit
) {
    SettingsGroup(items = listOf(0, 1, 2), itemKey = { it }) { row ->
        when (row) {
            0 -> SettingsSwitchRow(
                stringResource(R.string.setting_also_hide_dev_options), config.alsoHideDevOptions,
                { value -> update { it.copy(alsoHideDevOptions = value, allowWithoutDevOptions = false) } },
                summary = stringResource(R.string.wireless_also_hide_dev_options_desc)
            )
            1 -> SettingsSwitchRow(
                stringResource(R.string.setting_allow_without_dev_options), config.allowWithoutDevOptions,
                { value -> update { it.copy(allowWithoutDevOptions = value, alsoHideDevOptions = false) } },
                summary = stringResource(R.string.wireless_allow_without_dev_options_desc)
            )
            2 -> SettingsSwitchRow(
                stringResource(R.string.wireless_also_toggle_usb), config.alsoToggleUsb,
                { value -> update { it.copy(alsoToggleUsb = value) } },
                summary = stringResource(R.string.wireless_also_toggle_usb_desc)
            )
        }
    }
}

@Composable
private fun WirelessAutoRevert(config: WirelessSettings, update: ((WirelessSettings) -> WirelessSettings) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    SettingsGroup(items = listOf(0, 1), itemKey = { it }) { row ->
        if (row == 0) SettingsSwitchRow(
            stringResource(R.string.setting_enable_auto_revert), config.enableAutoRevert,
            { value -> update { it.copy(enableAutoRevert = value) } }, icon = Icons.Outlined.Restore
        )
        else SettingsNavigationRow(
            stringResource(R.string.setting_auto_revert_delay), Icons.Outlined.Timer, { editing = true },
            status = delayLabel(config.autoRevertDelaySeconds), enabled = config.enableAutoRevert
        )
    }
    SettingsGroup(items = listOf(0), itemKey = { it }) {
        SettingsNavigationRow(stringResource(R.string.usb_revert_details), Icons.Outlined.Info, { details = true })
    }
    if (editing) RevertDelayDialog(config.autoRevertDelaySeconds, { editing = false }) { seconds ->
        update { it.copy(autoRevertDelaySeconds = seconds) }
        editing = false
    }
    if (details) AppDialog(
        title = stringResource(R.string.usb_revert_details),
        onDismissRequest = { details = false },
        confirmLabel = stringResource(R.string.dialog_close),
        onConfirm = { details = false },
        icon = Icons.Outlined.Info
    ) {
        Text(stringResource(R.string.wireless_revert_explanation))
    }
}

@Composable
private fun delayLabel(seconds: Int) = pluralStringResource(R.plurals.usb_delay_seconds, seconds, seconds)
