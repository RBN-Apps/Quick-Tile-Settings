package com.rbn.qtsettings.platform.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import android.widget.Toast
import com.rbn.qtsettings.MainActivity
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.navigation.EXTRA_OPEN_ACCESS_SETUP
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.presentation.message
import com.rbn.qtsettings.feature.wireless.WirelessActions
import com.rbn.qtsettings.feature.wireless.WirelessSetResult
import com.rbn.qtsettings.services.WirelessDebuggingTileService

object WirelessQuickActions {
    suspend fun apply(context: Context, actions: WirelessActions, enabled: Boolean) {
        when (val result = actions.set(enabled)) {
            WirelessSetResult.Success -> {
                Toast.makeText(context, if (enabled) R.string.shortcut_toast_wireless_on
                    else R.string.shortcut_toast_wireless_off, Toast.LENGTH_SHORT).show()
                TileService.requestListeningState(context, ComponentName(context, WirelessDebuggingTileService::class.java))
            }
            WirelessSetResult.DeveloperOptionsDisabled ->
                Toast.makeText(context, R.string.toast_developer_options_disabled, Toast.LENGTH_LONG).show()
            is WirelessSetResult.Failure -> {
                Toast.makeText(context, result.reason.message(), Toast.LENGTH_LONG).show()
                if (result.reason == PrivilegedFailure.SetupRequired || result.reason == PrivilegedFailure.ShizukuPermission) {
                    context.startActivity(Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(EXTRA_OPEN_ACCESS_SETUP, true)
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, WirelessDebuggingTileService::class.java.name))
                }
            }
        }
    }
}
