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
        for ((service, area) in listOf("PrivateDnsTileService" to AppArea.Dns, "UsbDebuggingTileService" to AppArea.Usb, "WifiScanThrottleTileService" to AppArea.WifiScan, "KeepScreenOnTileService" to AppArea.KeepScreenOn)) {
            val component = ComponentName("com.rbn.qtsettings", "com.rbn.qtsettings.services.$service")
            assertEquals(area, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component).resolveTileArea(wifiScanSupported = true))
            assertEquals(area, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString()).resolveTileArea(wifiScanSupported = true))
            assertEquals(area, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component.className).resolveTileArea(wifiScanSupported = true))
        }
    }

    @Test fun unsupportedWifiScanTileIsIgnoredNotOpened() {
        val component = ComponentName("com.rbn.qtsettings", "com.rbn.qtsettings.services.WifiScanThrottleTileService")
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component).resolveTileArea(wifiScanSupported = false))
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, component.className).resolveTileArea(wifiScanSupported = false))
        val dns = ComponentName("com.rbn.qtsettings", "com.rbn.qtsettings.services.PrivateDnsTileService")
        assertEquals(AppArea.Dns, Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, dns).resolveTileArea(wifiScanSupported = false))
    }

    @Test fun absentUnknownAndWrongTypeExtrasDoNotRedirect() {
        assertNull(Intent().resolveTileArea(wifiScanSupported = true))
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, "unrelated.Component").resolveTileArea(wifiScanSupported = true))
        assertNull(Intent().putExtra(Intent.EXTRA_COMPONENT_NAME, 42).resolveTileArea(wifiScanSupported = true))
    }
}
