package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.AppButton
import com.rbn.qtsettings.core.designsystem.AppButtonStyle
import com.rbn.qtsettings.core.designsystem.SettingsCycleEntryRow
import com.rbn.qtsettings.core.designsystem.SettingsErrorText
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsHintText
import com.rbn.qtsettings.core.designsystem.SettingsListHeader
import com.rbn.qtsettings.core.designsystem.SettingsPage
import com.rbn.qtsettings.core.designsystem.SettingsSection
import com.rbn.qtsettings.core.designsystem.SettingsSortOption
import com.rbn.qtsettings.data.DnsListSortMode
import com.rbn.qtsettings.feature.dns.domain.DnsTarget

@Composable
fun DnsProvidersScreen(
    state: DnsSettingsState,
    onAction: (DnsSettingsAction) -> Unit,
    onReorder: (List<String>) -> Boolean
) {
    var infoId by rememberSaveable { mutableStateOf<String?>(null) }
    val entries = state.settings.providers.map { it.toRowEntry() }
    val sortMode = if (state.settings.manualOrder) DnsListSortMode.MANUAL else DnsListSortMode.ALPHABETICAL
    SettingsPage(bottomAction = {
        AppButton(stringResource(R.string.dns_add_custom_hostname_button), { onAction(DnsSettingsAction.Edit(null)) },
            Modifier.fillMaxWidth(), style = AppButtonStyle.Secondary, icon = Icons.Filled.Add)
    }) {
        SettingsSection(
            title = stringResource(R.string.dns_cycle_title),
            description = stringResource(R.string.dns_cycle_explanation)
        ) {
            SettingsGroup(items = listOf(DnsTarget.Off, DnsTarget.Automatic), itemKey = { it.toString() }) { target ->
                val off = target == DnsTarget.Off
                val label = stringResource(if (off) R.string.dns_state_off else R.string.dns_state_auto)
                SettingsCycleEntryRow(
                    title = label,
                    checked = if (off) state.settings.toggleOff else state.settings.toggleAuto,
                    onCheckedChange = {
                        onAction(if (off) DnsSettingsAction.ToggleOff(it) else DnsSettingsAction.ToggleAuto(it))
                    },
                    isActive = state.active == target,
                    activeLabel = stringResource(R.string.dns_active),
                    activateLabel = stringResource(R.string.dns_set_active_mode, label),
                    onActivate = { onAction(DnsSettingsAction.Activate(target)) },
                    icon = ImageVector.vectorResource(
                        if (off) R.drawable.ic_dns_off else R.drawable.ic_dns_auto
                    ),
                    activateEnabled = state.hasPermission
                )
            }
        }
        SettingsSection {
            SettingsListHeader(
                title = stringResource(R.string.dns_select_hostnames_for_cycle),
                sortDescription = stringResource(R.string.dns_sort_content_description),
                options = listOf(
                    SettingsSortOption(DnsListSortMode.MANUAL, stringResource(R.string.list_sort_manual),
                        Icons.Filled.DragHandle, "dns_sort_manual"),
                    SettingsSortOption(DnsListSortMode.ALPHABETICAL, stringResource(R.string.dns_sort_alphabetical),
                        Icons.Filled.SortByAlpha, "dns_sort_alphabetical")
                ),
                selected = sortMode,
                onSelected = { onAction(DnsSettingsAction.ManualOrder(it == DnsListSortMode.MANUAL)) },
                menuTestTag = "dns_sort_menu_button"
            )
            if (state.settings.manualOrder) SettingsHintText(stringResource(R.string.dns_manual_reorder_hint))
            if (entries.isEmpty()) Text(stringResource(R.string.dns_providers_empty), style = MaterialTheme.typography.bodyMedium)
            // The rows bring their own gaps, so they sit in one column of their own.
            Column {
                DnsHostnameList(
                    entries = entries,
                    sortMode = sortMode,
                    activeDnsHostname = (state.active as? DnsTarget.Hostname)?.value,
                    onSelectionChanged = { id, selected -> onAction(DnsSettingsAction.Selected(id, selected)) },
                    onOrderCommitted = onReorder,
                    onSetActive = { onAction(DnsSettingsAction.Activate(DnsTarget.Hostname(it.hostname), it.name)) },
                    onEdit = { onAction(DnsSettingsAction.Edit(it.id)) },
                    onDelete = { onAction(DnsSettingsAction.Delete(it?.id)) },
                    onInfo = { infoId = it.id },
                    canActivate = state.hasPermission
                )
            }
            if (!state.settings.toggleOff && !state.settings.toggleAuto && entries.none { it.isSelectedForCycle })
                SettingsErrorText(stringResource(R.string.toast_no_states_enabled_dns))
            if (entries.any { it.isSelectedForCycle && it.hostname.isBlank() })
                SettingsErrorText(stringResource(R.string.warning_hostname_blank))
        }
    }
    entries.find { it.id == infoId }?.let { DnsInfoDialog(it) { infoId = null } }
}
