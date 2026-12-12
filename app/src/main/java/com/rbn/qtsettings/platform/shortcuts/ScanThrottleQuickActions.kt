package com.rbn.qtsettings.platform.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import android.widget.Toast
import com.rbn.qtsettings.MainActivity
import com.rbn.qtsettings.app.navigation.EXTRA_OPEN_ACCESS_SETUP
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.presentation.message
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleActions
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleResult
import com.rbn.qtsettings.services.WifiScanThrottleTileService

/**
 * Shortcuts and quick actions for the Wi-Fi scan tile. Unlike DNS and USB they need no
 * WRITE_SECURE_SETTINGS, but Root or Shizuku at the moment they run.
 */
object ScanThrottleQuickActions {
    suspend fun apply(context: Context, actions: ScanThrottleActions, enabled: Boolean) {
        when (val result = actions.set(enabled)) {
            is ScanThrottleResult.Success -> {
                Toast.makeText(context, if (result.enabled) R.string.shortcut_toast_wifi_scan_on
                    else R.string.shortcut_toast_wifi_scan_off, Toast.LENGTH_SHORT).show()
                TileService.requestListeningState(context, ComponentName(context, WifiScanThrottleTileService::class.java))
            }
            is ScanThrottleResult.Failure -> {
                Toast.makeText(context, result.reason.message(), Toast.LENGTH_LONG).show()
                // Only the app can finish these two; the others are fixed outside it or by retrying.
                if (result.reason == PrivilegedFailure.SetupRequired || result.reason == PrivilegedFailure.ShizukuPermission)
                    openSetup(context)
            }
        }
    }

    fun openSetup(context: Context) {
        context.startActivity(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_OPEN_ACCESS_SETUP, true)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, WifiScanThrottleTileService::class.java.name))
    }
}
