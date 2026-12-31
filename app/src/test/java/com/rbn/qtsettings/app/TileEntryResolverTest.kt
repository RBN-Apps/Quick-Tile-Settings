package com.rbn.qtsettings.app

import android.content.ComponentName
import android.content.Intent
import com.rbn.qtsettings.app.navigation.AppArea
import com.rbn.qtsettings.app.navigation.resolveTileArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TileEntryResolverTest {
    @Test fun componentAndStringFormsResolveEveryTileArea() {
        for ((service, area) in listOf("PrivateDnsTileService" to AppArea.Dns, "UsbDebuggingTileService" to AppArea.Usb,
            "WirelessDebuggingTileService" to AppArea.Wireless, "WifiScanThrottleTileService" to AppArea.WifiScan)) {
            val component = ComponentName("com.rbn.qtsettings", "com.rbn.qtsettings.services.$service")
            assertEquals(area, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component).resolveTileArea(wifiScanSupported = true, wirelessSupported = true))
            assertEquals(area, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString()).resolveTileArea(wifiScanSupported = true, wirelessSupported = true))
            assertEquals(area, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component.className).resolveTileArea(wifiScanSupported = true, wirelessSupported = true))
        }
    }

    @Test fun unsupportedWirelessTileIsIgnored() {
        val intent = Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, "com.rbn.qtsettings.services.WirelessDebuggingTileService")
        assertNull(intent.resolveTileArea(wifiScanSupported = true, wirelessSupported = false))
    }

    @Test fun unsupportedWifiScanTileIsIgnoredNotOpened() {
        val component = ComponentName("com.rbn.qtsettings", "com.rbn.qtsettings.services.WifiScanThrottleTileService")
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component).resolveTileArea(wifiScanSupported = false, wirelessSupported = true))
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component.className).resolveTileArea(wifiScanSupported = false, wirelessSupported = true))
        val dns = ComponentName("com.rbn.qtsettings", "com.rbn.qtsettings.services.PrivateDnsTileService")
        assertEquals(AppArea.Dns, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, dns).resolveTileArea(wifiScanSupported = false, wirelessSupported = true))
    }

    @Test fun absentUnknownAndWrongTypeExtrasDoNotRedirect() {
        assertNull(Intent().resolveTileArea(wifiScanSupported = true, wirelessSupported = true))
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, "unrelated.Component").resolveTileArea(wifiScanSupported = true, wirelessSupported = true))
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, 42).resolveTileArea(wifiScanSupported = true, wirelessSupported = true))
    }
}
