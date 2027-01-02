package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.AppDialog
import com.rbn.qtsettings.core.designsystem.AutoRevertPage
import com.rbn.qtsettings.core.designsystem.RevertDelayDialog

@Composable
fun DnsAutoRevertScreen(state: DnsSettingsState, onAction: (DnsSettingsAction) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    AutoRevertPage(
        enabled = state.settings.enableAutoRevert,
        delaySeconds = state.settings.autoRevertDelaySeconds,
        onEnabledChange = { onAction(DnsSettingsAction.EnableAutoRevert(it)) },
        onEditDelay = { editing = true },
        onShowDetails = { details = true }
    )
    if (editing) RevertDelayDialog(state.settings.autoRevertDelaySeconds, { editing = false },
        positiveOnly = false, invalidValueMessage = stringResource(R.string.dns_delay_error)) {
        onAction(DnsSettingsAction.RevertDelay(it)); editing = false
    }
    if (details) AppDialog(title = stringResource(R.string.usb_revert_details), onDismissRequest = { details = false },
        confirmLabel = stringResource(R.string.dialog_close), onConfirm = { details = false }, icon = Icons.Outlined.Info) {
        Text(stringResource(R.string.dns_revert_explanation))
    }
}
