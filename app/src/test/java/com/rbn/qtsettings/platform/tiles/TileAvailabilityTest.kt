package com.rbn.qtsettings.platform.tiles

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import org.robolectric.RuntimeEnvironment
import com.rbn.qtsettings.ShortcutActionActivity
import com.rbn.qtsettings.utils.Constants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.content.Context

@RunWith(RobolectricTestRunner::class)
class TileAvailabilityTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Config(sdk = [29])
    @Test fun android10_hasNoWifiScanTile() {
        assertFalse(TileAvailability.wifiScan(context))
    }

    @Config(sdk = [30, 36])
    @Test fun android11AndNewer_offerTheWifiScanTile() {
        assertTrue(TileAvailability.wifiScan(context))
    }

    /** Only launchers, which start shortcuts as this package, may reach the privileged actions. */
    @Config(sdk = [36])
    @Test fun shortcutTarget_isNotExportedAndAnswersNoImplicitIntent() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, ShortcutActionActivity::class.java), 0)
        assertFalse(info.exported)
        listOf(Constants.ACTION_WIFI_SCAN_THROTTLE_ON, Constants.ACTION_WIFI_SCAN_THROTTLE_OFF,
            Constants.ACTION_USB_ON, Constants.ACTION_DNS_OFF, Constants.ACTION_KEEP_SCREEN_ON_START).forEach { action ->
            val matches = context.packageManager.queryIntentActivities(Intent(action), PackageManager.MATCH_ALL)
            assertTrue("$action must not resolve to an activity", matches.isEmpty())
        }
    }
}
