package com.rbn.qtsettings

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.rbn.qtsettings.core.designsystem.theme.QuickTileSettingsTheme
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnResult
import com.rbn.qtsettings.feature.keepscreenon.presentation.label
import com.rbn.qtsettings.feature.shortcuts.presentation.*
import com.rbn.qtsettings.services.KeepScreenOnTileService
import com.rbn.qtsettings.services.PrivateDnsTileService
import com.rbn.qtsettings.services.UsbDebuggingTileService
import com.rbn.qtsettings.services.WifiScanThrottleTileService
import com.rbn.qtsettings.app.navigation.EXTRA_OPEN_ACCESS_SETUP
import com.rbn.qtsettings.platform.shortcuts.ScanThrottleQuickActions
import kotlinx.coroutines.launch
import com.rbn.qtsettings.utils.Constants.DNS_MODE_AUTO
import com.rbn.qtsettings.utils.Constants.DNS_MODE_OFF
import com.rbn.qtsettings.platform.permissions.PermissionUtils
import com.rbn.qtsettings.platform.shortcuts.SystemQuickActionResult
import com.rbn.qtsettings.platform.shortcuts.SystemQuickActions
import com.rbn.qtsettings.platform.tiles.TileAvailability

class QuickActionDialogActivity : ComponentActivity() {

    private val container get() = (application as QuickTileSettingsApplication).container
    private val wifiScanSupported get() = TileAvailability.wifiScan(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)

        when (resolveTileType()) {
            // Keeping the screen on needs no permission at all.
            TileType.KEEP_SCREEN_ON -> Unit
            // Wi-Fi scan throttling needs a chosen Root/Shizuku method, not WRITE_SECURE_SETTINGS.
            TileType.WIFI_SCAN -> {
                // The tile service is disabled on Android 10; a stale request has nothing to offer.
                if (!wifiScanSupported) {
                    Toast.makeText(this, R.string.shortcut_wifi_scan_unsupported, Toast.LENGTH_LONG).show()
                    finish()
                    return
                }
                if (container.privilegedAccess.state.value.method == null) {
                    openApp(TileType.WIFI_SCAN, setup = true)
                    return
                }
            }
            else -> if (!PermissionUtils.hasWriteSecureSettingsPermission(this)) {
                Toast.makeText(this, R.string.toast_permission_not_granted_adb, Toast.LENGTH_LONG)
                    .show()
                openApp(resolveTileType())
                return
            }
        }

        setContent {
            QuickTileSettingsTheme {
                val tileType = remember { resolveTileType() }
                val actions = remember(tileType) { buildQuickActions(tileType) }
                QuickActionsDialog(
                    tileType = tileType,
                    actions = actions,
                    onDismiss = { finish() },
                    onOpenApp = { openApp(tileType) },
                    onActionClick = { action -> runQuickAction(action) }
                )
            }
        }
    }

    private fun resolveTileType(): TileType {
        return QuickActionResolver.resolveTileType(
            componentName = intent.resolveTileComponentName(),
            componentNameText = intent.getStringExtra(Intent.EXTRA_COMPONENT_NAME)
        )
    }

    private fun Intent.resolveTileComponentName(): ComponentName? {
        val component = IntentCompat.getParcelableExtra(
            this,
            Intent.EXTRA_COMPONENT_NAME,
            ComponentName::class.java
        )
        if (component != null) {
            return component
        }

        val flattenedComponent = getStringExtra(Intent.EXTRA_COMPONENT_NAME) ?: return null
        return ComponentName.unflattenFromString(flattenedComponent)
            ?: when {
                flattenedComponent.contains(UsbDebuggingTileService::class.java.name) ->
                    ComponentName(this@QuickActionDialogActivity, UsbDebuggingTileService::class.java)

                flattenedComponent.contains(PrivateDnsTileService::class.java.name) ->
                    ComponentName(this@QuickActionDialogActivity, PrivateDnsTileService::class.java)

                flattenedComponent.contains(WifiScanThrottleTileService::class.java.name) ->
                    ComponentName(this@QuickActionDialogActivity, WifiScanThrottleTileService::class.java)

                flattenedComponent.contains(KeepScreenOnTileService::class.java.name) ->
                    ComponentName(this@QuickActionDialogActivity, KeepScreenOnTileService::class.java)

                else -> null
            }
    }

    private fun buildQuickActions(tileType: TileType): List<QuickAction> {
        return QuickActionResolver.buildQuickActions(this, container.dnsSettingsStore.read(), container.usbSettingsStore.read(),
            tileType, scanThrottleConfigured = container.privilegedAccess.state.value.method != null,
            wifiScanSupported = wifiScanSupported, keepScreenOn = container.stores.keepScreenOn.read())
    }

    private fun runQuickAction(action: QuickAction) {
        val requiresUnlock = when (action.kind) {
            QuickActionKind.DnsAuto,
            is QuickActionKind.DnsHostname,
            QuickActionKind.DnsOff -> container.dnsSettingsStore.read().requireUnlock

            is QuickActionKind.UsbDebugging -> container.usbSettingsStore.read().requireUnlock
            is QuickActionKind.ScanThrottle -> container.scanThrottleActions.state.value.requireUnlock
            is QuickActionKind.KeepScreenOn -> container.stores.keepScreenOn.read().requireUnlock
        }

        val keyguardManager = getSystemService(KeyguardManager::class.java)
        if (requiresUnlock && keyguardManager?.isKeyguardLocked == true) {
            keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        executeQuickAction(action)
                    }

                    override fun onDismissCancelled() {
                        finish()
                    }

                    override fun onDismissError() {
                        finish()
                    }
                }
            )
            return
        }

        executeQuickAction(action)
    }

    private fun executeQuickAction(action: QuickAction) {
        val kind = action.kind
        if (kind is QuickActionKind.ScanThrottle) {
            // Root or Shizuku answers asynchronously; the dialog closes once it has.
            lifecycleScope.launch {
                try { ScanThrottleQuickActions.apply(this@QuickActionDialogActivity, container.scanThrottleActions, kind.enable) }
                finally { finish() }
            }
            return
        }
        if (kind is QuickActionKind.KeepScreenOn) {
            // The dialog is in the foreground, so Android lets the keeper service start.
            try { runKeepScreenOn(kind.duration) } finally { finish() }
            return
        }
        try {
            when (kind) {
                QuickActionKind.DnsOff -> {
                    handleDnsActionResult(
                        result = SystemQuickActions.setDnsMode(this, DNS_MODE_OFF),
                        successMessage = getString(R.string.shortcut_toast_dns_off)
                    )
                }

                QuickActionKind.DnsAuto -> {
                    handleDnsActionResult(
                        result = SystemQuickActions.setDnsMode(this, DNS_MODE_AUTO),
                        successMessage = getString(R.string.shortcut_toast_dns_auto)
                    )
                }

                is QuickActionKind.DnsHostname -> {
                    handleDnsActionResult(
                        result = SystemQuickActions.setActiveDns(this, kind.entry.target.value),
                        successMessage = getString(
                            R.string.shortcut_toast_dns_hostname,
                            kind.entry.name
                        )
                    )
                }

                is QuickActionKind.UsbDebugging -> {
                    val usbSettings = container.usbSettingsStore.read()
                    val result = SystemQuickActions.setUsbDebuggingEnabled(
                        context = this,
                        enabled = kind.enable,
                        toggleDeveloperOptions = usbSettings.alsoHideDevOptions,
                        toggleWirelessDebugging = usbSettings.alsoDisableWirelessDebugging,
                        allowWithoutDeveloperOptions = usbSettings.allowWithoutDevOptions
                    )
                    when (result) {
                        SystemQuickActionResult.SUCCESS -> {
                            container.usbSettingsStore.setWithoutDevOptionsUnsupported(false)
                            Toast.makeText(
                                this,
                                if (kind.enable) {
                                    R.string.shortcut_toast_usb_on
                                } else {
                                    R.string.shortcut_toast_usb_off
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                            requestTileRefresh(UsbDebuggingTileService::class.java)
                        }

                        SystemQuickActionResult.PERMISSION_MISSING ->
                            Toast.makeText(
                                this,
                                R.string.toast_permission_not_granted_adb,
                                Toast.LENGTH_LONG
                            ).show()

                        SystemQuickActionResult.DEVELOPER_OPTIONS_DISABLED ->
                            Toast.makeText(
                                this,
                                R.string.toast_developer_options_disabled,
                                Toast.LENGTH_LONG
                            ).show()

                        SystemQuickActionResult.UNSUPPORTED_WITHOUT_DEVELOPER_OPTIONS -> {
                            container.usbSettingsStore.setWithoutDevOptionsUnsupported(true)
                            Toast.makeText(
                                this,
                                R.string.toast_usb_without_dev_options_unsupported,
                                Toast.LENGTH_LONG
                            ).show()
                        }

                        SystemQuickActionResult.INVALID_DNS_HOSTNAME,
                        SystemQuickActionResult.FAILED ->
                            Toast.makeText(
                                this,
                                R.string.toast_error_saving_settings,
                                Toast.LENGTH_SHORT
                            ).show()
                    }
                }

                is QuickActionKind.ScanThrottle, is QuickActionKind.KeepScreenOn -> Unit // Handled above.
            }
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_error_saving_settings, Toast.LENGTH_SHORT).show()
        } finally {
            finish()
        }
    }

    private fun runKeepScreenOn(duration: KeepScreenOnDuration?) {
        val controller = container.keepScreenOn
        if (duration == null) {
            controller.stop()
            Toast.makeText(this, R.string.keep_screen_on_toast_off, Toast.LENGTH_SHORT).show()
        } else if (controller.start(duration) == KeepScreenOnResult.Started) {
            Toast.makeText(this, getString(R.string.keep_screen_on_toast_on, duration.label(resources)), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, R.string.keep_screen_on_start_refused, Toast.LENGTH_LONG).show()
        }
        requestTileRefresh(KeepScreenOnTileService::class.java)
    }

    private fun handleDnsActionResult(
        result: SystemQuickActionResult,
        successMessage: String
    ) {
        when (result) {
            SystemQuickActionResult.SUCCESS -> {
                Toast.makeText(this, successMessage, Toast.LENGTH_SHORT).show()
                requestTileRefresh(PrivateDnsTileService::class.java)
            }

            SystemQuickActionResult.PERMISSION_MISSING ->
                Toast.makeText(
                    this,
                    R.string.toast_permission_not_granted_adb,
                    Toast.LENGTH_LONG
                ).show()

            SystemQuickActionResult.INVALID_DNS_HOSTNAME,
            SystemQuickActionResult.DEVELOPER_OPTIONS_DISABLED,
            SystemQuickActionResult.UNSUPPORTED_WITHOUT_DEVELOPER_OPTIONS,
            SystemQuickActionResult.FAILED ->
                Toast.makeText(
                    this,
                    R.string.toast_error_saving_settings,
                    Toast.LENGTH_SHORT
                ).show()
        }
    }

    private fun requestTileRefresh(serviceClass: Class<out TileService>) {
        TileService.requestListeningState(this, ComponentName(this, serviceClass))
    }

    private fun openApp(tileType: TileType, setup: Boolean = false) {
        val tileSource = when (tileType) {
            TileType.DNS -> PrivateDnsTileService::class.java.name
            TileType.USB -> UsbDebuggingTileService::class.java.name
            TileType.WIFI_SCAN -> WifiScanThrottleTileService::class.java.name.takeIf { wifiScanSupported }
            TileType.KEEP_SCREEN_ON -> KeepScreenOnTileService::class.java.name
            TileType.ALL -> null
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (setup) putExtra(EXTRA_OPEN_ACCESS_SETUP, true)
            tileSource?.let { putExtra(Intent.EXTRA_COMPONENT_NAME, it) }
        }

        val keyguardManager = getSystemService(KeyguardManager::class.java)
        if (keyguardManager?.isKeyguardLocked == true) {
            keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        startActivity(intent)
                        finish()
                    }

                    override fun onDismissCancelled() {
                        finish()
                    }

                    override fun onDismissError() {
                        finish()
                    }
                }
            )
        } else {
            startActivity(intent)
            finish()
        }
    }

}
