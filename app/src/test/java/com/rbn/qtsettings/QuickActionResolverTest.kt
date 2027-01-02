package com.rbn.qtsettings

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.app.AppStores
import com.rbn.qtsettings.feature.shortcuts.presentation.QuickActionKind
import com.rbn.qtsettings.feature.shortcuts.presentation.QuickActionResolver
import com.rbn.qtsettings.feature.shortcuts.presentation.TileType
import com.rbn.qtsettings.services.PrivateDnsTileService
import com.rbn.qtsettings.services.UsbDebuggingTileService
import com.rbn.qtsettings.services.WifiScanThrottleTileService
import com.rbn.qtsettings.services.KeepScreenOnTileService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class QuickActionResolverTest {

    private lateinit var context: Context
    private lateinit var prefsManager: AppStores

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        resetAppStoresSingleton()
        clearPreferences()
        prefsManager = AppStores.getInstance(context)
    }

    @After
    fun tearDown() {
        clearPreferences()
        resetAppStoresSingleton()
    }

    @Test
    fun resolveTileType_privateDnsComponent_returnsDns() {
        val componentName = ComponentName(context, PrivateDnsTileService::class.java)

        val tileType = QuickActionResolver.resolveTileType(componentName, null)

        assertEquals(TileType.DNS, tileType)
    }

    @Test
    fun resolveTileType_usbComponent_returnsUsb() {
        val componentName = ComponentName(context, UsbDebuggingTileService::class.java)

        val tileType = QuickActionResolver.resolveTileType(componentName, null)

        assertEquals(TileType.USB, tileType)
    }

    @Test
    fun resolveTileType_flattenedPrivateDnsComponent_returnsDns() {
        val componentNameText = ComponentName(context, PrivateDnsTileService::class.java)
            .flattenToString()

        val tileType = QuickActionResolver.resolveTileType(null, componentNameText)

        assertEquals(TileType.DNS, tileType)
    }

    @Test
    fun resolveTileType_unknownComponent_returnsAllFallback() {
        val tileType = QuickActionResolver.resolveTileType(null, "unknown")

        assertEquals(TileType.ALL, tileType)
    }

    @Test
    fun quickActionDialog_withoutPermission_opensAppForTileConfiguration() {
        val application = context as Application
        shadowOf(application).denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        val tileServiceName = PrivateDnsTileService::class.java.name
        val launchIntent = Intent(application, QuickActionDialogActivity::class.java).apply {
            putExtra(Intent.EXTRA_COMPONENT_NAME, tileServiceName)
        }

        val activity = Robolectric.buildActivity(QuickActionDialogActivity::class.java, launchIntent)
            .create()
            .get()
        val openedIntent = shadowOf(activity).nextStartedActivity

        assertEquals(ComponentName(application, MainActivity::class.java), openedIntent.component)
        assertEquals(tileServiceName, openedIntent.getStringExtra(Intent.EXTRA_COMPONENT_NAME))
        assertTrue(activity.isFinishing)
    }

    @Test
    fun buildQuickActions_dnsTile_returnsOnlyConfiguredDnsActions() {
        prefsManager.dns.setDnsToggleAuto(false)
        val cloudflare = prefsManager.dns.dnsHostnames.value.first { it.id == "cloudflare_default" }
        prefsManager.dns.updateDnsHostnameEntry(cloudflare.copy(isSelectedForCycle = false))

        val actions = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(), TileType.DNS)

        assertTrue(actions.any { it.kind == QuickActionKind.DnsOff })
        assertFalse(actions.any { it.kind == QuickActionKind.DnsAuto })
        assertTrue(
            actions.any {
                (it.kind as? QuickActionKind.DnsHostname)?.entry?.target?.value == "dns.adguard-dns.com"
            }
        )
        assertFalse(
            actions.any {
                (it.kind as? QuickActionKind.DnsHostname)?.entry?.target?.value == "one.one.one.one"
            }
        )
        assertFalse(actions.any { it.kind is QuickActionKind.UsbDebugging })
    }

    @Test
    fun buildQuickActions_usbTile_returnsOnlyConfiguredUsbActions() {
        prefsManager.usb.setToggleEnable(false)
        prefsManager.usb.setToggleDisable(true)

        val actions = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(), TileType.USB)

        assertFalse(actions.any { it.kind == QuickActionKind.DnsOff })
        assertFalse(actions.any { it.kind == QuickActionKind.DnsAuto })
        assertFalse(actions.any { it.kind is QuickActionKind.DnsHostname })
        assertFalse(actions.any { (it.kind as? QuickActionKind.UsbDebugging)?.enable == true })
        assertTrue(actions.any { (it.kind as? QuickActionKind.UsbDebugging)?.enable == false })
    }

    @Test
    fun buildQuickActions_allFallback_includesDnsAndUsbActions() {
        val actions = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(), TileType.ALL)

        assertTrue(actions.any { it.kind == QuickActionKind.DnsOff })
        assertTrue(actions.any { it.kind == QuickActionKind.DnsAuto })
        assertTrue(actions.any { it.kind is QuickActionKind.DnsHostname })
        assertTrue(actions.any { it.kind is QuickActionKind.UsbDebugging })
    }

    @Test
    fun resolveTileType_wifiScanComponent_returnsWifiScan() {
        val componentName = ComponentName(context, WifiScanThrottleTileService::class.java)

        assertEquals(TileType.WIFI_SCAN, QuickActionResolver.resolveTileType(componentName, null))
        assertEquals(TileType.WIFI_SCAN, QuickActionResolver.resolveTileType(null, componentName.flattenToString()))
    }

    @Test
    fun resolveTileType_keep_screen_onComponent() {
        val componentName = ComponentName(context, KeepScreenOnTileService::class.java)

        assertEquals(TileType.KEEP_SCREEN_ON, QuickActionResolver.resolveTileType(componentName, null))
        assertEquals(TileType.KEEP_SCREEN_ON, QuickActionResolver.resolveTileType(null, componentName.flattenToString()))
    }

    @Test
    fun buildQuickActions_keep_screen_onTile_offersEveryKeptTimeoutThenOff() {
        // Timeouts outside the tile cycle are still kept, so they stay one tap away here.
        val keepScreenOn = KeepScreenOnSettings().withTimeout(15).withInCycle(KeepScreenOnDuration.Minutes(5), false)
        val actions = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(),
            TileType.KEEP_SCREEN_ON, keepScreenOn = keepScreenOn)

        assertEquals(keepScreenOn.timeouts.map { QuickActionKind.KeepScreenOn(it.duration) } + QuickActionKind.KeepScreenOn(null),
            actions.map { it.kind })
        assertEquals(context.getString(R.string.keep_screen_on_duration_minutes, 15), actions[2].label)
        assertEquals(context.getString(R.string.keep_screen_on_unlimited), actions[actions.lastIndex - 1].label)
    }

    @Test
    fun buildQuickActions_allFallback_leavesKeepScreenOnToItsOwnTile() {
        val actions = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(),
            TileType.ALL, scanThrottleConfigured = true)

        assertTrue(actions.none { it.kind is QuickActionKind.KeepScreenOn })
    }

    @Test
    fun buildQuickActions_wifiScanTile_offersBothStatesOnly() {
        val actions = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(), TileType.WIFI_SCAN)

        assertEquals(listOf(QuickActionKind.ScanThrottle(true), QuickActionKind.ScanThrottle(false)), actions.map { it.kind })
    }

    @Test
    fun buildQuickActions_allFallback_offersScanThrottleOnlyOnceAMethodIsChosen() {
        val unconfigured = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(), TileType.ALL)
        val configured = QuickActionResolver.buildQuickActions(context, prefsManager.dns.read(), prefsManager.usb.read(),
            TileType.ALL, scanThrottleConfigured = true)

        assertFalse(unconfigured.any { it.kind is QuickActionKind.ScanThrottle })
        assertEquals(listOf(QuickActionKind.ScanThrottle(true), QuickActionKind.ScanThrottle(false)),
            configured.map { it.kind }.filterIsInstance<QuickActionKind.ScanThrottle>())
    }

    @Test
    fun buildQuickActions_wifiScanUnsupported_neverOffersScanThrottle() {
        val dns = prefsManager.dns.read()
        val usb = prefsManager.usb.read()
        val tile = QuickActionResolver.buildQuickActions(context, dns, usb, TileType.WIFI_SCAN, wifiScanSupported = false)
        val all = QuickActionResolver.buildQuickActions(context, dns, usb, TileType.ALL,
            scanThrottleConfigured = true, wifiScanSupported = false)

        assertTrue(tile.isEmpty())
        assertFalse(all.any { it.kind is QuickActionKind.ScanThrottle })
        assertTrue(all.any { it.kind is QuickActionKind.UsbDebugging })
    }

    private fun clearPreferences() {
        context.getSharedPreferences("qt_settings_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun resetAppStoresSingleton() {
        val instanceField = com.rbn.qtsettings.app.AppStores::class.java.getDeclaredField("INSTANCE")
        instanceField.isAccessible = true
        instanceField.set(null, null)
    }
}
