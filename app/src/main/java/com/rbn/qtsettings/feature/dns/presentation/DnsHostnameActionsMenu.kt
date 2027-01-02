package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.SettingsEntryMenu
import com.rbn.qtsettings.data.DnsHostnameEntry

@Composable
internal fun DnsHostnameActionsMenu(
    entry: DnsHostnameEntry,
    isActive: Boolean,
    onSetActiveClicked: () -> Unit,
    onInfoClicked: () -> Unit,
    onEditClicked: () -> Unit,
    onDeleteClicked: () -> Unit,
    canActivate: Boolean = true
) {
    SettingsEntryMenu(stringResource(R.string.dns_entry_actions, entry.name, entry.hostname), key = entry.id) {
        Item(
            stringResource(if (isActive) R.string.dns_active else R.string.dns_set_active),
            Icons.Outlined.CheckCircle, onSetActiveClicked,
            enabled = canActivate && !isActive && entry.hostname.isNotBlank()
        )
        if (entry.isPredefined && entry.descriptionResId != null) {
            Divider()
            Item(stringResource(R.string.button_info_dns, entry.name), Icons.Outlined.Info, onInfoClicked)
        } else if (!entry.isPredefined) {
            Divider()
            Item(
                stringResource(R.string.button_edit), Icons.Filled.Edit, onEditClicked,
                Modifier.testTag("dns_edit_button_${entry.hostname}_${entry.name}")
            )
            Item(
                stringResource(R.string.button_delete), Icons.Filled.Delete, onDeleteClicked,
                Modifier.testTag("dns_delete_button_${entry.hostname}_${entry.name}"), destructive = true
            )
        }
    }
}
