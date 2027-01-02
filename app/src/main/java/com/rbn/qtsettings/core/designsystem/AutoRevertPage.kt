package com.rbn.qtsettings.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R

/** "Off", or the delay after which a tile change is undone; the overview shows it on its row. */
@Composable
fun autoRevertStatus(enabled: Boolean, delaySeconds: Int): String =
    if (enabled && delaySeconds > 0) pluralStringResource(R.plurals.usb_delay_seconds, delaySeconds, delaySeconds)
    else stringResource(R.string.off_state)

/**
 * The "Automatically revert" page of a tile: the switch, its delay, and the long explanation behind
 * a row. [configurable] is false while the setting cannot take effect; [notice] then says why.
 */
@Composable
fun AutoRevertPage(
    enabled: Boolean,
    delaySeconds: Int,
    onEnabledChange: (Boolean) -> Unit,
    onEditDelay: () -> Unit,
    onShowDetails: () -> Unit,
    modifier: Modifier = Modifier,
    configurable: Boolean = true,
    notice: String? = null
) {
    SettingsPage(modifier) {
        SettingsGroup(items = listOf(0, 1), itemKey = { it }) { item ->
            if (item == 0) SettingsSwitchRow(
                stringResource(R.string.setting_enable_auto_revert), enabled, onEnabledChange,
                // Every row on this page carries an icon, so their titles share one indent.
                icon = Icons.Outlined.Restore,
                enabled = configurable
            ) else SettingsNavigationRow(
                stringResource(R.string.setting_auto_revert_delay), Icons.Outlined.Timer, onEditDelay,
                status = pluralStringResource(R.plurals.usb_delay_seconds, delaySeconds, delaySeconds),
                enabled = configurable && enabled
            )
        }
        if (notice != null) SettingsErrorText(notice)
        // The timer contract is long prose; it belongs behind a row, not around the settings.
        SettingsGroup(items = listOf(2), itemKey = { it }) {
            SettingsNavigationRow(stringResource(R.string.usb_revert_details), Icons.Outlined.Info, onShowDetails)
        }
    }
}
