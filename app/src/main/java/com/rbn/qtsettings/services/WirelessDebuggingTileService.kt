package com.rbn.qtsettings.services

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.rbn.qtsettings.QuickTileSettingsApplication
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.AppStores
import com.rbn.qtsettings.feature.usb.domain.UsbActionResult
import com.rbn.qtsettings.utils.Constants

class WirelessDebuggingTileService : TileService() {
    private val container get() = (application as QuickTileSettingsApplication).container
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = render()
    }

    override fun onStartListening() {
        super.onStartListening()
        // Android can turn debugging back off after a network change or a declined prompt.
        for (key in listOf(Constants.ADB_WIFI_ENABLED, Constants.DEVELOPMENT_SETTINGS_ENABLED)) {
            contentResolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer)
        }
        render()
    }

    override fun onStopListening() {
        contentResolver.unregisterContentObserver(observer)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked && AppStores.getInstance(applicationContext).usb.read().wirelessRequireUnlock) {
            unlockAndRun { toggle() }
        } else toggle()
    }

    private fun toggle() {
        val message = when (container.usbAutoRevert.toggleWireless()) {
            UsbActionResult.Success -> null
            UsbActionResult.PermissionMissing -> R.string.toast_permission_not_granted_adb
            UsbActionResult.DeveloperOptionsDisabled -> R.string.toast_developer_options_disabled
            else -> R.string.toast_error_saving_settings
        }
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val state = container.usbActions.read()
        tile.label = getString(R.string.tile_label_wireless_debugging)
        tile.state = when {
            state.wireless -> Tile.STATE_ACTIVE
            !state.developerOptions -> Tile.STATE_UNAVAILABLE
            else -> Tile.STATE_INACTIVE
        }
        tile.subtitle = getString(when {
            state.wireless -> R.string.on_state
            !state.developerOptions -> R.string.developer_options_disabled_status
            else -> R.string.off_state
        })
        tile.updateTile()
    }
}
