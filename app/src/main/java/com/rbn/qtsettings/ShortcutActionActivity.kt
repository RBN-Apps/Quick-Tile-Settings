package com.rbn.qtsettings

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.rbn.qtsettings.data.DnsHostnameEntry
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutExecutionPolicy
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutGate
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutRequest
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutTile
import com.rbn.qtsettings.platform.permissions.PermissionUtils
import com.rbn.qtsettings.platform.shortcuts.ScanThrottleQuickActions
import com.rbn.qtsettings.platform.shortcuts.SystemQuickActionResult
import com.rbn.qtsettings.platform.shortcuts.SystemQuickActions
import com.rbn.qtsettings.platform.shortcuts.WirelessQuickActions
import com.rbn.qtsettings.platform.tiles.TileAvailability
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_ADGUARD
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_AUTO
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_CLOUDFLARE
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_CUSTOM
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_OFF
import com.rbn.qtsettings.utils.Constants.ACTION_DNS_QUAD9
import com.rbn.qtsettings.utils.Constants.ACTION_USB_OFF
import com.rbn.qtsettings.utils.Constants.ACTION_USB_ON
import com.rbn.qtsettings.utils.Constants.ACTION_WIRELESS_ON
import com.rbn.qtsettings.utils.Constants.ACTION_WIFI_SCAN_THROTTLE_ON
import com.rbn.qtsettings.utils.Constants.DNS_MODE_AUTO
import com.rbn.qtsettings.utils.Constants.DNS_MODE_OFF
import com.rbn.qtsettings.utils.Constants.EXTRA_DNS_ENTRY_ID
import kotlinx.coroutines.launch

/**
 * Target of the app's launcher shortcuts, dynamic and pinned. The manifest keeps it unexported:
 * launchers start shortcuts through LauncherApps as this package, so no other app can reach the
 * privileged actions here. Each run still passes [ShortcutExecutionPolicy]: the device must support
 * the action, the permission must be held, the shortcut must be exposed (or pinned ones allowed),
 * and the tile's "require unlock" setting is honored when the keyguard is up.
 */
class ShortcutActionActivity : ComponentActivity() {

    private val container get() = (application as QuickTileSettingsApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated instance must not repeat an action the first one already started or prompted for.
        if (savedInstanceState != null) return finish()
        val request = ShortcutRequest.from(intent?.action) ?: return finish()
        val customEntry = if (request.action == ACTION_DNS_CUSTOM) {
            container.shortcutSettingsStore.resolveCustomDnsShortcutEntry(intent?.getStringExtra(EXTRA_DNS_ENTRY_ID))
        } else null

        val keyguard = getSystemService(KeyguardManager::class.java)
        val gate = ShortcutExecutionPolicy.gate(
            supported = when (request.tile) {
                ShortcutTile.WifiScan -> TileAvailability.wifiScan(this)
                ShortcutTile.Wireless -> TileAvailability.wireless(this)
                else -> true
            },
            permitted = request.tile == ShortcutTile.WifiScan || request.tile == ShortcutTile.Wireless ||
                PermissionUtils.hasWriteSecureSettingsPermission(this),
            allowed = request.shortcutId?.let(container.shortcutSettingsStore::canExecuteShortcutId) ?: (customEntry != null),
            requireUnlock = requiresUnlock(request.tile),
            locked = keyguard?.isKeyguardLocked == true
        )
        when (gate) {
            ShortcutGate.Unsupported -> {
                toast(if (request.tile == ShortcutTile.Wireless) R.string.shortcut_wireless_unsupported
                    else R.string.shortcut_wifi_scan_unsupported, Toast.LENGTH_LONG)
                finish()
            }
            ShortcutGate.PermissionMissing -> {
                toast(R.string.shortcut_toast_permission_missing, Toast.LENGTH_LONG)
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            }
            ShortcutGate.Disabled -> {
                toast(if (request.shortcutId == null) R.string.shortcut_toast_action_unavailable
                    else R.string.shortcut_toast_action_disabled, Toast.LENGTH_LONG)
                finish()
            }
            ShortcutGate.NeedsUnlock -> requestUnlock(checkNotNull(keyguard)) { run(request, customEntry) }
            ShortcutGate.Run -> run(request, customEntry)
        }
    }

    private fun requiresUnlock(tile: ShortcutTile): Boolean = when (tile) {
        ShortcutTile.Dns -> container.dnsSettingsStore.read().requireUnlock
        ShortcutTile.Usb -> container.usbSettingsStore.read().requireUnlock
        ShortcutTile.Wireless -> container.stores.wireless.read().requireUnlock
        ShortcutTile.WifiScan -> container.scanThrottleActions.state.value.requireUnlock
    }

    /** Same prompt as the Quick Actions dialog; cancelling it runs nothing. */
    private fun requestUnlock(keyguard: KeyguardManager, onUnlocked: () -> Unit) {
        // The prompt needs a window above the keyguard; the theme keeps it invisible.
        setShowWhenLocked(true)
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = onUnlocked()
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
    }

    private fun run(request: ShortcutRequest, customEntry: DnsHostnameEntry?) {
        if (request.tile == ShortcutTile.Wireless) {
            lifecycleScope.launch {
                try {
                    WirelessQuickActions.apply(this@ShortcutActionActivity, container.wirelessActions,
                        enabled = request.action == ACTION_WIRELESS_ON)
                } finally { finish() }
            }
            return
        }
        if (request.tile == ShortcutTile.WifiScan) {
            // Root or Shizuku answers asynchronously; the transparent activity stays until it has.
            lifecycleScope.launch {
                try {
                    ScanThrottleQuickActions.apply(this@ShortcutActionActivity, container.scanThrottleActions,
                        enabled = request.action == ACTION_WIFI_SCAN_THROTTLE_ON)
                } finally { finish() }
            }
            return
        }
        try {
            when (request.action) {
                ACTION_DNS_OFF -> toast(if (SystemQuickActions.setDnsMode(this, DNS_MODE_OFF) == SystemQuickActionResult.SUCCESS)
                    R.string.shortcut_toast_dns_off else R.string.shortcut_toast_action_failed)
                ACTION_DNS_AUTO -> toast(if (SystemQuickActions.setDnsMode(this, DNS_MODE_AUTO) == SystemQuickActionResult.SUCCESS)
                    R.string.shortcut_toast_dns_auto else R.string.shortcut_toast_action_failed)
                ACTION_DNS_ADGUARD -> setDnsHostname("dns.adguard-dns.com", getString(R.string.shortcut_dns_adguard_short))
                ACTION_DNS_CLOUDFLARE -> setDnsHostname("one.one.one.one", getString(R.string.shortcut_dns_cloudflare_short))
                ACTION_DNS_QUAD9 -> setDnsHostname("dns.quad9.net", getString(R.string.shortcut_dns_quad9_short))
                ACTION_DNS_CUSTOM -> customEntry?.let { setDnsHostname(it.hostname, it.name) }
                ACTION_USB_ON -> handleUsbDebuggingAction(enable = true)
                ACTION_USB_OFF -> handleUsbDebuggingAction(enable = false)
            }
        } finally {
            finish()
        }
    }

    private fun toast(message: Int, duration: Int = Toast.LENGTH_SHORT) =
        Toast.makeText(this, message, duration).show()

    private fun setDnsHostname(hostname: String, displayName: String) {
        val result = SystemQuickActions.setActiveDns(this, hostname)
        Toast.makeText(
            this,
            if (result == SystemQuickActionResult.SUCCESS) getString(R.string.shortcut_toast_dns_hostname, displayName)
            else getString(R.string.shortcut_toast_action_failed),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun handleUsbDebuggingAction(enable: Boolean) {
        val usbStore = container.usbSettingsStore
        val usbSettings = usbStore.read()
        val result = SystemQuickActions.setUsbDebuggingEnabled(
            context = this,
            enabled = enable,
            toggleDeveloperOptions = false,
            toggleWirelessDebugging = false,
            allowWithoutDeveloperOptions = usbSettings.allowWithoutDevOptions
        )
        if (result == SystemQuickActionResult.UNSUPPORTED_WITHOUT_DEVELOPER_OPTIONS) {
            usbStore.setWithoutDevOptionsUnsupported(true)
        } else if (result == SystemQuickActionResult.SUCCESS) {
            usbStore.setWithoutDevOptionsUnsupported(false)
        }
        val message = when (result) {
            SystemQuickActionResult.SUCCESS ->
                if (enable) R.string.shortcut_toast_usb_on else R.string.shortcut_toast_usb_off
            SystemQuickActionResult.DEVELOPER_OPTIONS_DISABLED -> R.string.toast_developer_options_disabled
            SystemQuickActionResult.UNSUPPORTED_WITHOUT_DEVELOPER_OPTIONS -> R.string.toast_usb_without_dev_options_unsupported
            SystemQuickActionResult.PERMISSION_MISSING -> R.string.toast_permission_not_granted_adb
            else -> R.string.toast_error_saving_settings
        }
        toast(
            message,
            if (result == SystemQuickActionResult.UNSUPPORTED_WITHOUT_DEVELOPER_OPTIONS) Toast.LENGTH_LONG
            else Toast.LENGTH_SHORT
        )
    }
}
