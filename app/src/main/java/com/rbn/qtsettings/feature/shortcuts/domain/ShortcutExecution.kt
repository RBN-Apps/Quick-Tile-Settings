package com.rbn.qtsettings.feature.shortcuts.domain

import com.rbn.qtsettings.utils.Constants

/** The tile whose settings (permission, unlock requirement) govern a launcher shortcut. */
enum class ShortcutTile { Dns, Usb, WifiScan, KeepScreenOn }

/**
 * What a launcher shortcut intent asks for. [shortcutId] is null for custom DNS entries and Keep screen on
 * timeouts, whose ID depends on the entry the intent names, and for the Keep screen on tile's locked tap.
 */
data class ShortcutRequest(val action: String, val tile: ShortcutTile, val shortcutId: String?) {
    companion object {
        /** Null for anything that is not one of our shortcut actions. */
        fun from(action: String?): ShortcutRequest? = when (action) {
            Constants.ACTION_DNS_OFF -> ShortcutRequest(action, ShortcutTile.Dns, ShortcutCatalog.SHORTCUT_ID_DNS_OFF)
            Constants.ACTION_DNS_AUTO -> ShortcutRequest(action, ShortcutTile.Dns, ShortcutCatalog.SHORTCUT_ID_DNS_AUTO)
            Constants.ACTION_DNS_ADGUARD -> ShortcutRequest(action, ShortcutTile.Dns, ShortcutCatalog.SHORTCUT_ID_DNS_ADGUARD)
            Constants.ACTION_DNS_CLOUDFLARE -> ShortcutRequest(action, ShortcutTile.Dns, ShortcutCatalog.SHORTCUT_ID_DNS_CLOUDFLARE)
            Constants.ACTION_DNS_QUAD9 -> ShortcutRequest(action, ShortcutTile.Dns, ShortcutCatalog.SHORTCUT_ID_DNS_QUAD9)
            Constants.ACTION_DNS_CUSTOM -> ShortcutRequest(action, ShortcutTile.Dns, null)
            Constants.ACTION_USB_ON -> ShortcutRequest(action, ShortcutTile.Usb, ShortcutCatalog.SHORTCUT_ID_USB_ON)
            Constants.ACTION_USB_OFF -> ShortcutRequest(action, ShortcutTile.Usb, ShortcutCatalog.SHORTCUT_ID_USB_OFF)
            Constants.ACTION_WIFI_SCAN_THROTTLE_ON ->
                ShortcutRequest(action, ShortcutTile.WifiScan, ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON)
            Constants.ACTION_WIFI_SCAN_THROTTLE_OFF ->
                ShortcutRequest(action, ShortcutTile.WifiScan, ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_OFF)
            Constants.ACTION_KEEP_SCREEN_ON_NEXT, Constants.ACTION_KEEP_SCREEN_ON_START ->
                ShortcutRequest(action, ShortcutTile.KeepScreenOn, null)
            Constants.ACTION_KEEP_SCREEN_ON_OFF ->
                ShortcutRequest(action, ShortcutTile.KeepScreenOn, ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_OFF)
            else -> null
        }
    }
}

/** The first check a shortcut fails, or [Run]. */
enum class ShortcutGate { Unsupported, PermissionMissing, Disabled, NeedsUnlock, Run }

object ShortcutExecutionPolicy {
    /**
     * Order matters: a device that cannot run the action says so before anything else; a missing
     * permission is reported before the exposure setting (the app has to be opened either way);
     * the unlock prompt comes last, so the user never unlocks for an action that would be refused.
     * The unlock requirement is the tile's own setting, the same one its tile and Quick Actions honor.
     */
    fun gate(supported: Boolean, permitted: Boolean, allowed: Boolean, requireUnlock: Boolean, locked: Boolean) = when {
        !supported -> ShortcutGate.Unsupported
        !permitted -> ShortcutGate.PermissionMissing
        !allowed -> ShortcutGate.Disabled
        requireUnlock && locked -> ShortcutGate.NeedsUnlock
        else -> ShortcutGate.Run
    }
}
