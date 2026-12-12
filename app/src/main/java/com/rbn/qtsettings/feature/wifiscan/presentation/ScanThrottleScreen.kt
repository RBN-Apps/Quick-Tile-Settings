package com.rbn.qtsettings.feature.wifiscan.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HighlightOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsInfoRow
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsStatusRow
import com.rbn.qtsettings.core.designsystem.SettingsSwitchRow
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing
import com.rbn.qtsettings.feature.privileged.presentation.statusTitle
import com.rbn.qtsettings.feature.privileged.presentation.title
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleState

/** The same overview as the DNS and USB pages: live state first, then what configures the tile. */
@Composable
fun ScanThrottleScreen(
    state: ScanThrottleState,
    onAction: (ScanThrottleAction) -> Unit,
    onAccess: () -> Unit,
    onShortcuts: () -> Unit = {}
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)) {
        // Unlike Private DNS, this setting is not self-explanatory, so its one-line meaning hangs
        // off the state it describes.
        SettingsGroup(items = listOf("status", "explanation"), itemKey = { it }) { item ->
            if (item == "status") SettingsStatusRow(
                stringResource(when (state.enabled) {
                    true -> R.string.wifi_scan_enabled
                    false -> R.string.wifi_scan_disabled
                    null -> R.string.wifi_scan_unknown
                }),
                when (state.enabled) {
                    true -> Icons.Outlined.CheckCircle
                    false -> Icons.Outlined.HighlightOff
                    null -> Icons.AutoMirrored.Outlined.HelpOutline
                },
                status = if (state.busy) stringResource(R.string.privileged_status_checking) else null,
                stateLabel = stringResource(R.string.status_current_state),
                // Only offer switching while it can happen; TalkBack must not announce a dead action.
                actionLabel = stringResource(R.string.wifi_scan_toggle).takeIf { state.ready },
                reserveStatusLine = true,
                enabled = state.ready,
                onClick = { onAction(ScanThrottleAction.Toggle) }
            )
            else SettingsInfoRow(stringResource(R.string.wifi_scan_description))
        }
        SettingsGroup(items = listOf(1, 2, 3), itemKey = { it }) { item ->
            when (item) {
                1 -> SettingsNavigationRow(
                    stringResource(R.string.privileged_access_title), Icons.Outlined.AdminPanelSettings, onAccess,
                    summary = stringResource(R.string.privileged_access_summary),
                    status = state.method?.let { method ->
                        stringResource(R.string.access_status_summary, stringResource(method.title),
                            stringResource(state.access.statusTitle()))
                    } ?: stringResource(R.string.privileged_status_missing)
                )
                2 -> SettingsNavigationRow(
                    stringResource(R.string.shortcut_settings_title), Icons.AutoMirrored.Outlined.Shortcut,
                    onShortcuts,
                    summary = stringResource(R.string.shortcut_menu_summary)
                )
                3 -> SettingsSwitchRow(
                    stringResource(R.string.setting_require_unlock), state.requireUnlock,
                    { onAction(ScanThrottleAction.RequireUnlock(it)) },
                    summary = stringResource(R.string.setting_require_unlock_desc), icon = Icons.Outlined.Lock
                )
            }
        }
    }
}
