package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.ReorderableItem
import com.rbn.qtsettings.core.designsystem.SettingsEntryBadge
import com.rbn.qtsettings.core.designsystem.SettingsEntryDetail
import com.rbn.qtsettings.core.designsystem.SettingsEntryRow
import com.rbn.qtsettings.data.DnsHostnameEntry

// A provider row always has a hostname line, so it is taller than a one-line entry.
internal val DnsHostnameRowHeight = 76.dp

@Composable
fun DnsHostnameRow(
    entry: DnsHostnameEntry,
    isActive: Boolean,
    reorder: ReorderableItem,
    onSelectionChanged: (Boolean) -> Unit,
    onSetActiveClicked: () -> Unit,
    onEditClicked: () -> Unit,
    onDeleteClicked: () -> Unit,
    onInfoClicked: () -> Unit,
    canActivate: Boolean = true
) {
    SettingsEntryRow(
        title = entry.name,
        icon = ImageVector.vectorResource(dnsIconForHostname(entry.hostname)),
        checked = entry.isSelectedForCycle,
        onCheckedChange = onSelectionChanged,
        isActive = isActive,
        activeLabel = stringResource(R.string.dns_active),
        reorder = reorder,
        reorderDescription = stringResource(R.string.dns_reorder_entry, entry.name, entry.hostname),
        menu = {
            DnsHostnameActionsMenu(entry, isActive, onSetActiveClicked, onInfoClicked, onEditClicked, onDeleteClicked, canActivate)
        },
        minHeight = DnsHostnameRowHeight,
        emphasizedTitle = entry.isPredefined
    ) {
        if (!entry.isPredefined) SettingsEntryBadge(stringResource(R.string.dns_custom_entry_badge))
        SettingsEntryDetail(entry.hostname)
    }
}
