package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.navigation.AppDestination
import com.rbn.qtsettings.core.designsystem.TileAddAction
import com.rbn.qtsettings.core.designsystem.TileCategory
import com.rbn.qtsettings.core.designsystem.TileOverviewPage
import com.rbn.qtsettings.core.designsystem.TileStatus
import com.rbn.qtsettings.core.designsystem.autoRevertStatus
import com.rbn.qtsettings.feature.dns.domain.DnsTarget

@Composable
fun DnsSettingsScreen(
    state: DnsSettingsState,
    onAction: (DnsSettingsAction) -> Unit,
    onOpen: (AppDestination) -> Unit,
    addTile: TileAddAction? = null
) {
    val status = dnsStatus(state)
    TileOverviewPage(
        status = TileStatus(
            title = status.label,
            icon = status.icon,
            detail = status.hostname,
            actionLabel = stringResource(R.string.status_cycle_action),
            enabled = state.hasPermission,
            onClick = { onAction(DnsSettingsAction.Cycle) }
        ),
        categories = listOf(
            TileCategory(
                stringResource(R.string.dns_menu_providers), Icons.Outlined.Dns,
                summary = stringResource(R.string.dns_menu_providers_summary),
                onClick = { onOpen(AppDestination.DnsProviders) }
            ),
            TileCategory(
                stringResource(R.string.dns_menu_automation), Icons.Outlined.SettingsEthernet,
                summary = stringResource(R.string.dns_menu_automation_summary),
                onClick = { onOpen(AppDestination.DnsAutomation) }
            ),
            TileCategory(
                stringResource(R.string.usb_menu_revert), Icons.Outlined.Timer,
                summary = stringResource(R.string.dns_menu_revert_summary),
                status = autoRevertStatus(state.settings.enableAutoRevert, state.settings.autoRevertDelaySeconds),
                onClick = { onOpen(AppDestination.DnsRevert) }
            )
        ),
        requireUnlock = state.settings.requireUnlock,
        onRequireUnlock = { onAction(DnsSettingsAction.RequireUnlock(it)) },
        onShortcuts = { onOpen(AppDestination.ShortcutSettings) },
        addTile = addTile
    )
}

private data class DnsStatus(val label: String, val hostname: String?, val icon: Painter)

/** Shows the same state glyph as the tile, so the row never repeats the category icon below it. */
@Composable
private fun dnsStatus(state: DnsSettingsState): DnsStatus {
    val active = state.active
    val icon = dnsIconForTarget(active)
        ?.let { painterResource(it) } ?: rememberVectorPainter(Icons.AutoMirrored.Outlined.HelpOutline)
    val provider = (active as? DnsTarget.Hostname)?.let { target ->
        state.settings.providers.find { it.target.value.equals(target.value, ignoreCase = true) }
    }
    return when (active) {
        DnsTarget.Off -> DnsStatus(stringResource(R.string.dns_state_off), null, icon)
        DnsTarget.Automatic -> DnsStatus(stringResource(R.string.dns_state_auto), null, icon)
        is DnsTarget.Hostname -> DnsStatus(provider?.name ?: active.value, provider?.let { active.value }, icon)
        null -> DnsStatus(stringResource(R.string.dns_status_unavailable), null, icon)
    }
}
