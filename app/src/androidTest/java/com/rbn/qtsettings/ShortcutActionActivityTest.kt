package com.rbn.qtsettings

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rbn.qtsettings.app.AppStores
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.keepScreenOnDurationOf
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutCatalog
import com.rbn.qtsettings.utils.Constants
import com.rbn.qtsettings.platform.permissions.PermissionUtils
import com.rbn.qtsettings.platform.tiles.TileAvailability
import java.io.BufferedReader
import java.io.InputStreamReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests for [ShortcutActionActivity].
 *
 * [setUp] always grants [android.Manifest.permission.WRITE_SECURE_SETTINGS] so every
 * test starts from a known, permitted state. Tests that verify the no-permission path
 * revoke the permission at the start and rely on [setUp] to re-grant it before the
 * next test. Tests that require specific developer-options state set it explicitly.
 */
@RunWith(AndroidJUnit4::class)
class ShortcutActionActivityTest {

    private lateinit var context: Context
    private lateinit var prefsManager: AppStores

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        prefsManager = AppStores.getInstance(context)
        grantWriteSecureSettings()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefsManager.dns.dnsHostnames.value
                .filter { !it.isPredefined }
                .forEach { prefsManager.dns.deleteCustomDnsHostname(it.id) }
            prefsManager.shortcuts.setAllowPinnedShortcutsWhenDisabled(false)
            ShortcutCatalog.getAvailableShortcutIds(prefsManager.dns.dnsHostnames.value)
                .forEach { prefsManager.shortcuts.setShortcutExposureEnabled(it, true) }
        }
    }

    // === Helpers ===

    private fun shellCommand(cmd: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(cmd)
            .use { fd ->
                ParcelFileDescriptor.AutoCloseInputStream(fd).use { inputStream ->
                    BufferedReader(InputStreamReader(inputStream)).use { reader ->
                        while (reader.readLine() != null) { /* drain */
                        }
                    }
                }
            }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun grantWriteSecureSettings() {
        if (PermissionUtils.hasWriteSecureSettingsPermission(context)) return
        runCatching {
            shellCommand(
                "pm grant ${context.packageName} ${android.Manifest.permission.WRITE_SECURE_SETTINGS}"
            )
        }.onFailure { Log.w(TAG, "Could not grant WRITE_SECURE_SETTINGS: ${it.message}") }
    }

    private fun revokeWriteSecureSettings() {
        runCatching {
            shellCommand(
                "pm revoke ${context.packageName} ${android.Manifest.permission.WRITE_SECURE_SETTINGS}"
            )
        }.onFailure { Log.w(TAG, "Could not revoke WRITE_SECURE_SETTINGS: ${it.message}") }
    }

    private fun setDeveloperOptionsEnabled(enabled: Boolean) {
        Settings.Global.putInt(
            context.contentResolver,
            Constants.DEVELOPMENT_SETTINGS_ENABLED,
            if (enabled) 1 else 0
        )
    }

    private fun launchWithAction(
        action: String,
        block: Intent.() -> Unit = {}
    ): ActivityScenario<ShortcutActionActivity> {
        val intent = Intent(context, ShortcutActionActivity::class.java).apply {
            this.action = action
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            block()
        }
        return ActivityScenario.launch(intent)
    }

    private fun getGlobalString(key: String): String? =
        Settings.Global.getString(context.contentResolver, key)

    private fun getGlobalInt(key: String): Int =
        Settings.Global.getInt(context.contentResolver, key, -1)

    private fun setShortcutEnabled(shortcutId: String, enabled: Boolean) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefsManager.shortcuts.setShortcutExposureEnabled(shortcutId, enabled)
        }
    }

    /** The launcher shows a limited number of shortcuts, so expose exactly the ones a test needs. */
    private fun exposeOnly(vararg ids: String) = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        prefsManager.shortcuts.state.value.enabledIds.forEach { prefsManager.shortcuts.setShortcutExposureEnabled(it, false) }
        ids.forEach { assertTrue(it, prefsManager.shortcuts.setShortcutExposureEnabled(it, true)) }
    }

    private fun setAllowPinnedShortcutsWhenDisabled(enabled: Boolean) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefsManager.shortcuts.setAllowPinnedShortcutsWhenDisabled(enabled)
        }
    }

    // === No-permission path ===

    @Test
    fun shortcutActionActivity_withoutPermission_dnsOff_shouldNotModifySettings() {
        revokeWriteSecureSettings()

        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)
        launchWithAction(Constants.ACTION_DNS_OFF).use { }
        val dnsAfter = getGlobalString(Constants.PRIVATE_DNS_MODE)

        assertEquals(
            "DNS mode must not change without WRITE_SECURE_SETTINGS (before='$dnsBefore', after='$dnsAfter')",
            dnsBefore,
            dnsAfter
        )
        Log.i(TAG, "Without permission: DNS setting unchanged after ACTION_DNS_OFF")
    }

    @Test
    fun shortcutActionActivity_withoutPermission_usbOn_shouldNotModifySettings() {
        revokeWriteSecureSettings()

        val adbBefore = getGlobalInt(Constants.ADB_ENABLED)
        launchWithAction(Constants.ACTION_USB_ON).use { }
        val adbAfter = getGlobalInt(Constants.ADB_ENABLED)

        assertEquals(
            "ADB_ENABLED must not change without WRITE_SECURE_SETTINGS (before=$adbBefore, after=$adbAfter)",
            adbBefore,
            adbAfter
        )
        Log.i(TAG, "Without permission: USB setting unchanged after ACTION_USB_ON")
    }

    // === DNS actions ===

    @Test
    fun shortcutActionActivity_dnsOff_shouldSetPrivateDnsModeToOff() {
        // Set a known non-off starting state so the change is always observable.
        if (getGlobalString(Constants.PRIVATE_DNS_MODE) == Constants.DNS_MODE_OFF) {
            Settings.Global.putString(
                context.contentResolver,
                Constants.PRIVATE_DNS_MODE,
                Constants.DNS_MODE_AUTO
            )
        }

        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)
        assertNotEquals(
            "DNS mode must not be 'off' before test starts (before='$dnsBefore')",
            Constants.DNS_MODE_OFF,
            dnsBefore
        )

        launchWithAction(Constants.ACTION_DNS_OFF).use { }
        val dnsAfter = getGlobalString(Constants.PRIVATE_DNS_MODE)

        assertEquals(
            "Expected PRIVATE_DNS_MODE='${Constants.DNS_MODE_OFF}', got '$dnsAfter'",
            Constants.DNS_MODE_OFF,
            dnsAfter
        )
        Log.i(TAG, "ACTION_DNS_OFF sets PRIVATE_DNS_MODE to 'off'")
    }

    @Test
    fun shortcutActionActivity_dnsAuto_shouldSetPrivateDnsModeToOpportunistic() {
        // Set a known non-auto starting state so the change is always observable.
        if (getGlobalString(Constants.PRIVATE_DNS_MODE) == Constants.DNS_MODE_AUTO) {
            Settings.Global.putString(
                context.contentResolver,
                Constants.PRIVATE_DNS_MODE,
                Constants.DNS_MODE_OFF
            )
        }

        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)
        assertNotEquals(
            "DNS mode must not be 'auto' before test starts (before='$dnsBefore')",
            Constants.DNS_MODE_AUTO,
            dnsBefore
        )
        launchWithAction(Constants.ACTION_DNS_AUTO).use { }
        val dnsAfter = getGlobalString(Constants.PRIVATE_DNS_MODE)

        assertEquals(
            "Expected PRIVATE_DNS_MODE='${Constants.DNS_MODE_AUTO}', got '$dnsAfter'",
            Constants.DNS_MODE_AUTO,
            dnsAfter
        )
        Log.i(TAG, "ACTION_DNS_AUTO sets PRIVATE_DNS_MODE to 'opportunistic'")
    }

    @Test
    fun shortcutActionActivity_dnsAdguard_shouldSetAdguardHostname() {
        // Set a known non-on starting state so the change is always observable.
        if (getGlobalString(Constants.PRIVATE_DNS_MODE) == Constants.DNS_MODE_ON) {
            Settings.Global.putString(
                context.contentResolver,
                Constants.PRIVATE_DNS_MODE,
                Constants.DNS_MODE_AUTO
            )
        }

        assertNotEquals(
            "Expected mode not to be '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )

        launchWithAction(Constants.ACTION_DNS_ADGUARD).use { }

        assertEquals(
            "Expected mode '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        assertEquals(
            "Expected specifier 'dns.adguard-dns.com', got '${getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)}'",
            "dns.adguard-dns.com",
            getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)
        )
        Log.i(TAG, "ACTION_DNS_ADGUARD sets AdGuard DNS")
    }

    @Test
    fun shortcutActionActivity_dnsCloudflare_shouldSetCloudflareHostname() {
        // Set a known non-on starting state so the change is always observable.
        if (getGlobalString(Constants.PRIVATE_DNS_MODE) == Constants.DNS_MODE_ON) {
            Settings.Global.putString(
                context.contentResolver,
                Constants.PRIVATE_DNS_MODE,
                Constants.DNS_MODE_AUTO
            )
        }

        assertNotEquals(
            "Expected mode not to be '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )

        launchWithAction(Constants.ACTION_DNS_CLOUDFLARE).use { }

        assertEquals(
            "Expected mode '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        assertEquals(
            "Expected specifier 'one.one.one.one', got '${getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)}'",
            "one.one.one.one",
            getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)
        )
        Log.i(TAG, "ACTION_DNS_CLOUDFLARE sets Cloudflare DNS")
    }

    @Test
    fun shortcutActionActivity_dnsQuad9_shouldSetQuad9Hostname() {
        // Set a known non-on starting state so the change is always observable.
        if (getGlobalString(Constants.PRIVATE_DNS_MODE) == Constants.DNS_MODE_ON) {
            Settings.Global.putString(
                context.contentResolver,
                Constants.PRIVATE_DNS_MODE,
                Constants.DNS_MODE_AUTO
            )
        }

        assertNotEquals(
            "Expected mode not to be '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )

        launchWithAction(Constants.ACTION_DNS_QUAD9).use { }

        assertEquals(
            "Expected mode '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        assertEquals(
            "Expected specifier 'dns.quad9.net', got '${getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)}'",
            "dns.quad9.net",
            getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)
        )
        Log.i(TAG, "ACTION_DNS_QUAD9 sets Quad9 DNS")
    }

    // === Custom DNS ===

    @Test
    fun shortcutActionActivity_dnsCustom_withKnownEntryId_shouldSetCustomDns() {
        // Set a known non-on starting state so the change is always observable.
        if (getGlobalString(Constants.PRIVATE_DNS_MODE) == Constants.DNS_MODE_ON) {
            Settings.Global.putString(
                context.contentResolver,
                Constants.PRIVATE_DNS_MODE,
                Constants.DNS_MODE_AUTO
            )
        }

        assertNotEquals(
            "Expected mode not to be '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )

        val customHostname = "dns.example.com"
        val customDisplayName = "Example DNS"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefsManager.dns.addCustomDnsHostname(customDisplayName, customHostname)
        }
        val customEntry = prefsManager.dns.dnsHostnames.value.first {
            !it.isPredefined && it.hostname == customHostname
        }
        // setUp fills the launcher's limit with the built-in actions, so a new entry needs its own slot.
        exposeOnly(ShortcutCatalog.getShortcutIdForDnsEntry(customEntry))

        launchWithAction(Constants.ACTION_DNS_CUSTOM) {
            putExtra(Constants.EXTRA_DNS_ENTRY_ID, customEntry.id)
        }.use { }

        assertEquals(
            "Expected mode '${Constants.DNS_MODE_ON}', got '${getGlobalString(Constants.PRIVATE_DNS_MODE)}'",
            Constants.DNS_MODE_ON,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        assertEquals(
            "Expected specifier '$customHostname', got '${getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)}'",
            customHostname,
            getGlobalString(Constants.PRIVATE_DNS_SPECIFIER)
        )
        Log.i(TAG, "ACTION_DNS_CUSTOM with known entry ID sets custom DNS")
    }

    @Test
    fun shortcutActionActivity_dnsCustom_withMissingEntryId_shouldNotModifySettings() {
        Settings.Global.putString(
            context.contentResolver, Constants.PRIVATE_DNS_MODE, Constants.DNS_MODE_OFF
        )
        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)

        launchWithAction(Constants.ACTION_DNS_CUSTOM).use { }

        assertEquals(
            "DNS mode must not change when entry ID extra is missing",
            dnsBefore,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        Log.i(TAG, "ACTION_DNS_CUSTOM without entry ID leaves settings unchanged")
    }

    @Test
    fun shortcutActionActivity_dnsCustom_withUnknownEntryId_shouldNotModifySettings() {
        Settings.Global.putString(
            context.contentResolver, Constants.PRIVATE_DNS_MODE, Constants.DNS_MODE_OFF
        )
        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)

        launchWithAction(Constants.ACTION_DNS_CUSTOM) {
            putExtra(Constants.EXTRA_DNS_ENTRY_ID, "missing-entry-id")
        }.use { }

        assertEquals(
            "DNS mode must not change when custom entry ID is unknown",
            dnsBefore,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        Log.i(TAG, "ACTION_DNS_CUSTOM with unknown entry ID leaves settings unchanged")
    }

    @Test
    fun shortcutActionActivity_dnsCustom_whenShortcutDisabled_shouldNotModifySettings() {
        val customHostname = "dns.disabled.example.com"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            prefsManager.dns.addCustomDnsHostname("Disabled DNS", customHostname)
        }
        val customEntry = prefsManager.dns.dnsHostnames.value.first {
            !it.isPredefined && it.hostname == customHostname
        }
        setShortcutEnabled(ShortcutCatalog.getShortcutIdForDnsEntry(customEntry), false)

        Settings.Global.putString(
            context.contentResolver, Constants.PRIVATE_DNS_MODE, Constants.DNS_MODE_OFF
        )
        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)

        launchWithAction(Constants.ACTION_DNS_CUSTOM) {
            putExtra(Constants.EXTRA_DNS_ENTRY_ID, customEntry.id)
        }.use { }

        assertEquals(
            "DNS mode must not change when the custom shortcut is disabled",
            dnsBefore,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
    }

    @Test
    fun shortcutActionActivity_dnsOff_whenShortcutDisabled_shouldNotModifySettings() {
        setShortcutEnabled(ShortcutCatalog.SHORTCUT_ID_DNS_OFF, false)

        Settings.Global.putString(
            context.contentResolver,
            Constants.PRIVATE_DNS_MODE,
            Constants.DNS_MODE_AUTO
        )

        launchWithAction(Constants.ACTION_DNS_OFF).use { }

        assertEquals(
            "Disabled built-in shortcuts must not execute",
            Constants.DNS_MODE_AUTO,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
    }

    @Test
    fun shortcutActionActivity_dnsOff_whenPinnedFallbackEnabled_shouldStillExecute() {
        setShortcutEnabled(ShortcutCatalog.SHORTCUT_ID_DNS_OFF, false)
        setAllowPinnedShortcutsWhenDisabled(true)

        Settings.Global.putString(
            context.contentResolver,
            Constants.PRIVATE_DNS_MODE,
            Constants.DNS_MODE_AUTO
        )

        launchWithAction(Constants.ACTION_DNS_OFF).use { }

        assertEquals(
            "Disabled shortcut should execute when pinned fallback is enabled",
            Constants.DNS_MODE_OFF,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
    }

    // === USB actions ===

    @Test
    fun shortcutActionActivity_usbOn_whenDeveloperOptionsEnabled_shouldEnableAdb() {
        setDeveloperOptionsEnabled(true)

        launchWithAction(Constants.ACTION_USB_ON).use { }
        val adbAfter = getGlobalInt(Constants.ADB_ENABLED)

        assertEquals("Expected ADB_ENABLED=1, got $adbAfter", 1, adbAfter)
        Log.i(TAG, "ACTION_USB_ON with developer options enabled sets ADB_ENABLED=1")
    }

    // NOTE: ACTION_USB_OFF is intentionally not launched here, with Developer Options on or off.
    // Setting ADB_ENABLED=0 while tests run over ADB drops the transport that the test runner
    // uses, making the test run incomplete.

    @Test
    fun shortcutActionActivity_usbOn_whenDeveloperOptionsDisabled_shouldNotModifyAdb() {
        setDeveloperOptionsEnabled(false)

        val adbBefore = getGlobalInt(Constants.ADB_ENABLED)
        launchWithAction(Constants.ACTION_USB_ON).use { }
        val adbAfter = getGlobalInt(Constants.ADB_ENABLED)

        setDeveloperOptionsEnabled(true) // restore

        assertEquals(
            "ADB_ENABLED must not change when developer options disabled (before=$adbBefore, after=$adbAfter)",
            adbBefore,
            adbAfter
        )
        Log.i(TAG, "ACTION_USB_ON with developer options disabled leaves ADB_ENABLED unchanged")
    }

    // === Edge cases ===

    @Test
    fun shortcutActionActivity_withNullAction_shouldNotCrash() {
        val intent = Intent(context, ShortcutActionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // ActivityScenario.launch throws if the activity crashes
        ActivityScenario.launch<ShortcutActionActivity>(intent).use { }
        Log.i(TAG, "Activity handles null action without crashing")
    }

    @Test
    fun shortcutActionActivity_withUnknownAction_shouldNotModifySettings() {
        val dnsBefore = getGlobalString(Constants.PRIVATE_DNS_MODE)

        launchWithAction("com.rbn.qtsettings.action.UNKNOWN_ACTION").use { }

        assertEquals(
            "Settings must not change for an unrecognised action",
            dnsBefore,
            getGlobalString(Constants.PRIVATE_DNS_MODE)
        )
        Log.i(TAG, "Unknown action leaves system settings unchanged")
    }

    // === Keep screen on actions ===

    private val keepScreenOn get() = (context.applicationContext as QuickTileSettingsApplication).container.keepScreenOn

    private fun stopKeepScreenOn() = InstrumentationRegistry.getInstrumentation().runOnMainSync { keepScreenOn.stop() }

    private fun useDefaultKeepScreenOnSettings() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        prefsManager.keepScreenOn.write(KeepScreenOnSettings())
    }

    private fun timeoutShortcut(minutes: Int) =
        ShortcutCatalog.getShortcutIdForKeepScreenOnTimeout(checkNotNull(keepScreenOnDurationOf(minutes)))

    private fun startTimeout(minutes: Int) =
        launchWithAction(Constants.ACTION_KEEP_SCREEN_ON_START) { putExtra(Constants.EXTRA_KEEP_SCREEN_ON_MINUTES, minutes) }

    /** Needs no permission; the transparent activity is in the foreground, so the keeper may start. */
    @Test
    fun shortcutActionActivity_keep_screen_onActions_matchTheTilesLongPressChoices() {
        useDefaultKeepScreenOnSettings()
        stopKeepScreenOn()
        exposeOnly(timeoutShortcut(0), timeoutShortcut(10), ShortcutCatalog.SHORTCUT_ID_KEEP_SCREEN_ON_OFF)
        try {
            startTimeout(0).use { }
            assertEquals(KeepScreenOnDuration.Unlimited, keepScreenOn.state.value.active)
            startTimeout(10).use { }
            assertEquals(KeepScreenOnDuration.Minutes(10), keepScreenOn.state.value.active)
            launchWithAction(Constants.ACTION_KEEP_SCREEN_ON_OFF).use { }
            assertFalse(keepScreenOn.state.value.isActive)
            // The tile's own step is not a launcher shortcut; without the tile's mark it is refused.
            launchWithAction(Constants.ACTION_KEEP_SCREEN_ON_NEXT).use { }
            assertFalse(keepScreenOn.state.value.isActive)
        } finally {
            stopKeepScreenOn()
        }
    }

    @Test
    fun shortcutActionActivity_hiddenOrRemovedKeepScreenOnTimeout_isRefused() {
        useDefaultKeepScreenOnSettings()
        stopKeepScreenOn()
        exposeOnly(timeoutShortcut(30))
        try {
            startTimeout(10).use { }
            assertFalse("A hidden timeout shortcut must not run", keepScreenOn.state.value.isActive)

            // A pinned shortcut may run while hidden, but not once its timeout is gone.
            setAllowPinnedShortcutsWhenDisabled(true)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                prefsManager.keepScreenOn.write(KeepScreenOnSettings().withoutTimeout(KeepScreenOnDuration.Minutes(30)))
            }
            assertFalse(timeoutShortcut(30) in prefsManager.shortcuts.state.value.enabledIds)
            startTimeout(30).use { }
            assertFalse("A removed timeout must not run", keepScreenOn.state.value.isActive)
            startTimeout(10).use { }
            assertEquals(KeepScreenOnDuration.Minutes(10), keepScreenOn.state.value.active)
        } finally {
            stopKeepScreenOn()
            useDefaultKeepScreenOnSettings()
        }
    }

    /** A locked tap on the tile is not a launcher shortcut, so hiding the shortcuts does not block it. */
    @Test
    fun shortcutActionActivity_keep_screen_onTapFromTile_ignoresShortcutExposure() {
        useDefaultKeepScreenOnSettings()
        stopKeepScreenOn()
        exposeOnly()
        try {
            launchWithAction(Constants.ACTION_KEEP_SCREEN_ON_NEXT) { putExtra(Constants.EXTRA_FROM_TILE, true) }.use { }
            assertEquals(KeepScreenOnDuration.Minutes(5), keepScreenOn.state.value.active)
        } finally {
            stopKeepScreenOn()
        }
    }

    // === Untrusted callers and unsupported devices ===

    @Test
    fun shortcutActionActivity_wifiScanOnAndroid10_isRefusedEvenWithPinnedFallback() {
        assumeFalse(TileAvailability.wifiScan(context))
        setAllowPinnedShortcutsWhenDisabled(true)
        launchWithAction(Constants.ACTION_WIFI_SCAN_THROTTLE_ON).use { }
        assertFalse(prefsManager.shortcuts.canExecuteShortcutId(ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON))
        assertFalse(ShortcutCatalog.SHORTCUT_ID_WIFI_SCAN_ON in prefsManager.shortcuts.state.value.enabledIds)
    }

    companion object {
        private const val TAG = "ShortcutActionActivityTest"
    }
}
