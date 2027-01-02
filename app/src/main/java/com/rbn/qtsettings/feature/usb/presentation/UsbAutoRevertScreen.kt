package com.rbn.qtsettings.feature.usb.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.AutoRevertPage
import com.rbn.qtsettings.core.designsystem.RevertDelayDialog

@Composable
fun UsbAutoRevertScreen(state: UsbSettingsState, onAction: (UsbSettingsAction) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val configurationEnabled = state.isConfigurationEnabled
    AutoRevertPage(
        enabled = state.settings.enableAutoRevert,
        delaySeconds = state.settings.autoRevertDelaySeconds,
        onEnabledChange = { onAction(UsbSettingsAction.EnableAutoRevert(it)) },
        onEditDelay = { editing = true },
        onShowDetails = { showDetails = true },
        configurable = configurationEnabled,
        notice = if (configurationEnabled) null else stringResource(R.string.warning_developer_options_disabled_config)
    )
    if (editing) RevertDelayDialog(state.settings.autoRevertDelaySeconds, { editing = false }) {
        onAction(UsbSettingsAction.AutoRevertDelaySeconds(it))
        editing = false
    }
    if (showDetails) UsbRevertDetailsDialog { showDetails = false }
}
