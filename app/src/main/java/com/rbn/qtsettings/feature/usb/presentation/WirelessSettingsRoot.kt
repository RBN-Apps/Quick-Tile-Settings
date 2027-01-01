package com.rbn.qtsettings.feature.usb.presentation

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HighlightOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.navigation.AppDestination
import com.rbn.qtsettings.app.navigation.AppRoute
import com.rbn.qtsettings.core.designsystem.AppDialog
import com.rbn.qtsettings.core.designsystem.RevertDelayDialog
import com.rbn.qtsettings.core.designsystem.SettingsCycleEntryRow
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsSection
import com.rbn.qtsettings.core.designsystem.SettingsStatusRow
import com.rbn.qtsettings.core.designsystem.SettingsSwitchRow
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessWarningCard
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedWarningActions
import com.rbn.qtsettings.feature.privileged.presentation.statusTitle
import com.rbn.qtsettings.feature.privileged.presentation.title
import com.rbn.qtsettings.feature.wireless.WirelessActions
import com.rbn.qtsettings.feature.wireless.WirelessSettings
import com.rbn.qtsettings.feature.wireless.WirelessState
import com.rbn.qtsettings.platform.privileged.ShizukuAccessObserver
import com.rbn.qtsettings.platform.privileged.ShizukuApp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

@Composable
fun WirelessSettingsRoot(
    actions: WirelessActions,
    route: AppRoute,
    onOpen: (AppDestination) -> Unit,
    onOpenAccess: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onRequestShizukuPermission: () -> Unit
) {
    val config by actions.settings.state.collectAsStateWithLifecycle()
    val system by actions.system.collectAsStateWithLifecycle()
    val state by actions.state.collectAsStateWithLifecycle()
    val canSwitch = state.ready && (state.enabled == true || system.developerOptions ||
        config.alsoHideDevOptions || config.allowWithoutDevOptions)
    val update = actions.settings::update
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val showsSystemControl = route == AppRoute.Wireless || route == AppRoute.WirelessTile
    if (showsSystemControl) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(actions, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                actions.refresh()
                awaitCancellation()
            }
        }
        DisposableEffect(actions) {
            val observer = ShizukuAccessObserver {
                if (actions.state.value.method == PrivilegedMethod.Shizuku) scope.launch { actions.refresh() }
            }
            onDispose { observer.close() }
        }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
    ) {
        if (showsSystemControl) {
            state.failure?.let { failure ->
                PrivilegedAccessWarningCard(failure, PrivilegedWarningActions(
                    onSetUp = onOpenAccess,
                    onOpenShizuku = { activity?.let(ShizukuApp::open) },
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onCheck = { scope.launch { actions.refresh() } }
                ))
            }
        }
        when (route) {
            AppRoute.Wireless -> WirelessOverview(config, state, system.developerOptions, canSwitch, onOpen, onOpenAccess,
                onOpenDeveloperOptions, onSwitch = { scope.launch { actions.toggle() } },
                onRequireUnlock = { value -> update { it.copy(requireUnlock = value) } })
            AppRoute.WirelessTile -> WirelessTileSettings(config, state.enabled, canSwitch, update,
                onSet = { enabled -> scope.launch { actions.set(enabled) } })
            AppRoute.WirelessActions -> WirelessAdditionalActions(config, update)
            AppRoute.WirelessRevert -> WirelessAutoRevert(config, update)
            else -> error("Not a wireless debugging destination")
        }
    }
}

@Composable
private fun WirelessOverview(
    config: WirelessSettings,
    state: WirelessState,
    developerOptions: Boolean,
    canSwitch: Boolean,
    onOpen: (AppDestination) -> Unit,
    onOpenAccess: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onSwitch: () -> Unit,
    onRequireUnlock: (Boolean) -> Unit
) {
    SettingsGroup(items = listOf(0, 1, 2), itemKey = { it }) { row ->
        when (row) {
            0 -> SettingsStatusRow(
                title = stringResource(when (state.enabled) {
                    true -> R.string.on_state
                    false -> R.string.off_state
                    null -> R.string.wireless_status_unknown
                }),
                icon = when (state.enabled) {
                    true -> Icons.Outlined.CheckCircle
                    false -> Icons.Outlined.HighlightOff
                    null -> Icons.AutoMirrored.Outlined.HelpOutline
                },
                status = if (state.busy) stringResource(R.string.privileged_status_checking) else null,
                stateLabel = stringResource(R.string.status_current_state),
                actionLabel = stringResource(R.string.wireless_toggle_action).takeIf { canSwitch },
                reserveStatusLine = true,
                enabled = canSwitch,
                onClick = onSwitch
            )
            1 -> SettingsNavigationRow(
                title = stringResource(R.string.button_open_developer_options),
                icon = Icons.Outlined.Settings,
                onClick = onOpenDeveloperOptions,
                summary = stringResource(if (developerOptions) R.string.developer_options_enabled_status
                    else R.string.developer_options_disabled_status)
            )
            2 -> SettingsNavigationRow(
                title = stringResource(R.string.privileged_access_title),
                icon = Icons.Outlined.AdminPanelSettings,
                onClick = onOpenAccess,
                summary = stringResource(R.string.privileged_access_summary),
                status = state.method?.let { method ->
                    stringResource(R.string.access_status_summary, stringResource(method.title),
                        stringResource(state.access.statusTitle()))
                } ?: stringResource(R.string.privileged_status_missing)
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
    enabled: Boolean?,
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
