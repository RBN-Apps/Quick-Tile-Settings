package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.runtime.Composable
import com.rbn.qtsettings.core.designsystem.ReorderableColumn
import com.rbn.qtsettings.data.DnsHostnameEntry
import com.rbn.qtsettings.data.DnsListSortMode

@Composable
internal fun DnsHostnameList(
    entries: List<DnsHostnameEntry>,
    sortMode: DnsListSortMode,
    activeDnsHostname: String?,
    onSelectionChanged: (String, Boolean) -> Unit,
    onOrderCommitted: (List<String>) -> Boolean,
    onSetActive: (DnsHostnameEntry) -> Unit,
    onEdit: (DnsHostnameEntry) -> Unit,
    onDelete: (DnsHostnameEntry?) -> Unit,
    onInfo: (DnsHostnameEntry) -> Unit,
    canActivate: Boolean = true
) {
    ReorderableColumn(
        items = entries,
        key = { it.id },
        reorderEnabled = sortMode == DnsListSortMode.MANUAL,
        defaultRowHeight = DnsHostnameRowHeight,
        onOrderCommitted = onOrderCommitted
    ) { entry, _, reorder ->
        DnsHostnameRow(
            entry = entry,
            canActivate = canActivate,
            isActive = activeDnsHostname?.trim()?.equals(entry.hostname.trim(), ignoreCase = true) == true,
            reorder = reorder,
            onSelectionChanged = { selected -> onSelectionChanged(entry.id, selected) },
            onSetActiveClicked = { onSetActive(entry) },
            onEditClicked = { onEdit(entry) },
            onDeleteClicked = { onDelete(entry) },
            onInfoClicked = { onInfo(entry) }
        )
    }
}
