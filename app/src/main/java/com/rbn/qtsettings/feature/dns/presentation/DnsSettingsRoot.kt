package com.rbn.qtsettings.feature.dns.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rbn.qtsettings.app.PermissionWarningCard
import com.rbn.qtsettings.app.navigation.AppDestination
import com.rbn.qtsettings.app.navigation.AppRoute
import com.rbn.qtsettings.core.designsystem.SettingsPageFrame
import com.rbn.qtsettings.core.designsystem.rememberTileAddAction
import com.rbn.qtsettings.data.DnsHostnameEntry

@Composable
fun DnsSettingsRoot(
    viewModel: DnsSettingsViewModel,
    onShowPermissionHelp: () -> Unit,
    route: AppRoute,
    onOpen: (AppDestination) -> Unit,
    /** Android 13's add-tile request; null where the system has none. */
    onAddTile: (((Boolean) -> Unit) -> Unit)? = null,
    automationContent: @Composable (AppRoute, List<DnsHostnameEntry>) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SettingsPageFrame {
        if (!state.hasPermission) PermissionWarningCard(onShowPermissionHelp)
        when (route) {
            AppRoute.Dns -> DnsSettingsScreen(state, viewModel::onAction, onOpen, rememberTileAddAction(onAddTile))
            AppRoute.DnsProviders -> DnsProvidersScreen(state, viewModel::onAction, viewModel::reorder)
            AppRoute.DnsRevert -> DnsAutoRevertScreen(state, viewModel::onAction)
            AppRoute.DnsAutomation, AppRoute.DnsWifiTarget, AppRoute.DnsMobileTarget, AppRoute.WifiRules, is AppRoute.WifiRule ->
                automationContent(route, state.settings.providers.map { it.toRowEntry() })
            else -> error("Not a DNS destination")
        }
    }
}
