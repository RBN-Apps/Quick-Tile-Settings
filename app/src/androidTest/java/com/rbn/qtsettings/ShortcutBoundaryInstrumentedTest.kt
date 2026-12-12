package com.rbn.qtsettings

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.rbn.qtsettings.platform.tiles.TileAvailability
import com.rbn.qtsettings.services.WifiScanThrottleTileService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** No permission grants, app preference changes or writes to system settings are needed here. */
class ShortcutBoundaryInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val component get() = ComponentName(context, ShortcutActionActivity::class.java)

    @Test fun shortcutTargetIsPrivate() {
        assertFalse(context.packageManager.getActivityInfo(component, 0).exported)
    }

    @SdkSuppress(minSdkVersion = 34)
    @Test fun startFromAnotherUidIsRejected() {
        // Use an inert request. ActivityManager reports permission denials on stderr.
        val (stdout, stdin, stderr) = instrumentation.uiAutomation.executeShellCommandRwe(
            "am start -W -n ${component.flattenToShortString()}"
        )
        stdin.close()
        val output = ParcelFileDescriptor.AutoCloseInputStream(stdout).bufferedReader().use { it.readText() } +
            ParcelFileDescriptor.AutoCloseInputStream(stderr).bufferedReader().use { it.readText() }
        assertTrue("Expected a permission denial, got $output",
            output.contains("Permission Denial", ignoreCase = true) || output.contains("not exported", ignoreCase = true))
    }

    @Test
    fun wifiScanTileService_isEnabledExactlyWhereTheTileCanRun() {
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, WifiScanThrottleTileService::class.java), PackageManager.MATCH_DISABLED_COMPONENTS)
        assertEquals(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R, TileAvailability.wifiScan(context))
        assertEquals(TileAvailability.wifiScan(context), info.enabled)
    }

}
