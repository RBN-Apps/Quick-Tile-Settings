package com.rbn.qtsettings.feature.keepscreenon.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsPage
import com.rbn.qtsettings.core.designsystem.SettingsSection
import com.rbn.qtsettings.core.designsystem.SettingsSwitchRow
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings

/** What ends a session besides its timeout, and the notification Android shows while one runs. */
@Composable
fun KeepScreenOnEndingScreen(
    settings: KeepScreenOnSettings,
    onAction: (KeepScreenOnAction) -> Unit,
    onNotificationSettings: () -> Unit = {}
) {
    SettingsPage {
        SettingsSection(
            title = stringResource(R.string.keep_screen_on_ending_title),
            description = stringResource(R.string.keep_screen_on_ending_explanation)
        ) {
            SettingsGroup(items = listOf(0), itemKey = { it }) {
                SettingsSwitchRow(
                    stringResource(R.string.keep_screen_on_turn_off_on_lock), settings.turnOffOnLock,
                    { onAction(KeepScreenOnAction.TurnOffOnLock(it)) },
                    summary = stringResource(R.string.keep_screen_on_turn_off_on_lock_summary), icon = Icons.Outlined.Lock
                )
            }
        }
        SettingsSection(
            title = stringResource(R.string.keep_screen_on_notification_section),
            description = stringResource(R.string.keep_screen_on_notification_explanation)
        ) {
            SettingsGroup(items = listOf(0), itemKey = { it }) {
                SettingsNavigationRow(
                    stringResource(R.string.keep_screen_on_notification_settings), Icons.Outlined.Notifications,
                    onNotificationSettings,
                    summary = stringResource(R.string.keep_screen_on_notification_settings_summary)
                )
            }
        }
    }
}
