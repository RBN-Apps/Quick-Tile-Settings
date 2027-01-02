package com.rbn.qtsettings.feature.shortcuts

import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutCatalog
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutExecutionPolicy
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutGate
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutRequest
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutTile
import com.rbn.qtsettings.utils.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutExecutionPolicyTest {
    private fun gate(supported: Boolean = true, permitted: Boolean = true, allowed: Boolean = true,
                     requireUnlock: Boolean = false, locked: Boolean = false) =
        ShortcutExecutionPolicy.gate(supported, permitted, allowed, requireUnlock, locked)

    @Test fun wifiScanActionsMapToTheirTileAndShortcutIds() {
        assertEquals(ShortcutRequest(Constants.ACTION_WIFI_SCAN_THROTTLE_ON, ShortcutTile.WifiScan,
            ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON), ShortcutRequest.from(Constants.ACTION_WIFI_SCAN_THROTTLE_ON))
        assertEquals(ShortcutRequest(Constants.ACTION_WIFI_SCAN_THROTTLE_OFF, ShortcutTile.WifiScan,
            ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_OFF), ShortcutRequest.from(Constants.ACTION_WIFI_SCAN_THROTTLE_OFF))
    }

    /** A timeout's ID depends on the minutes its intent names, so START resolves it later, like custom DNS. */
    @Test fun keepScreenOnActionsMapToTheirTileAndShortcutIds() {
        assertEquals(ShortcutRequest(Constants.ACTION_KEEP_SCREEN_ON_START, ShortcutTile.KeepScreenOn, null),
            ShortcutRequest.from(Constants.ACTION_KEEP_SCREEN_ON_START))
        assertEquals(ShortcutRequest(Constants.ACTION_KEEP_SCREEN_ON_NEXT, ShortcutTile.KeepScreenOn, null),
            ShortcutRequest.from(Constants.ACTION_KEEP_SCREEN_ON_NEXT))
        assertEquals(ShortcutRequest(Constants.ACTION_KEEP_SCREEN_ON_OFF, ShortcutTile.KeepScreenOn,
            ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_OFF), ShortcutRequest.from(Constants.ACTION_KEEP_SCREEN_ON_OFF))
    }

    @Test fun everyPublishedActionIsRecognised_andOthersAreIgnored() {
        listOf(Constants.ACTION_DNS_OFF, Constants.ACTION_DNS_AUTO, Constants.ACTION_DNS_ADGUARD,
            Constants.ACTION_DNS_CLOUDFLARE, Constants.ACTION_DNS_QUAD9, Constants.ACTION_DNS_CUSTOM)
            .forEach { assertEquals(ShortcutTile.Dns, ShortcutRequest.from(it)?.tile) }
        listOf(Constants.ACTION_USB_ON, Constants.ACTION_USB_OFF)
            .forEach { assertEquals(ShortcutTile.Usb, ShortcutRequest.from(it)?.tile) }
        assertNull("Custom DNS IDs depend on the entry", ShortcutRequest.from(Constants.ACTION_DNS_CUSTOM)?.shortcutId)
        assertNull(ShortcutRequest.from(null))
        assertNull(ShortcutRequest.from("com.rbn.qtsettings.action.UNKNOWN"))
    }

    @Test fun lockedDeviceAsksForUnlockOnlyWhenTheTileRequiresIt() {
        assertEquals(ShortcutGate.NeedsUnlock, gate(requireUnlock = true, locked = true))
        assertEquals(ShortcutGate.Run, gate(requireUnlock = true, locked = false))
        assertEquals(ShortcutGate.Run, gate(requireUnlock = false, locked = true))
    }

    @Test fun refusalsComeBeforeTheUnlockPrompt() {
        // The user must never unlock for an action that is then refused.
        assertEquals(ShortcutGate.Unsupported, gate(supported = false, permitted = false, allowed = false,
            requireUnlock = true, locked = true))
        assertEquals(ShortcutGate.PermissionMissing, gate(permitted = false, allowed = false, requireUnlock = true, locked = true))
        assertEquals(ShortcutGate.Disabled, gate(allowed = false, requireUnlock = true, locked = true))
    }
}
