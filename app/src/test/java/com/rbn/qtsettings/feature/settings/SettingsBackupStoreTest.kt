package com.rbn.qtsettings.feature.settings

import android.content.Context
import android.net.Uri
import com.google.gson.JsonParser
import com.rbn.qtsettings.feature.automation.data.AutomationSettingsStore
import com.rbn.qtsettings.feature.dns.data.DnsSettingsStore
import com.rbn.qtsettings.feature.keepscreenon.data.KeepScreenOnSettingsStore
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.settings.data.AppSettingsStore
import com.rbn.qtsettings.feature.settings.data.SettingsBackupStore
import com.rbn.qtsettings.feature.shortcuts.ShortcutSettingsStoreTest.RecordingPublisher
import com.rbn.qtsettings.feature.shortcuts.data.ShortcutSettingsStore
import com.rbn.qtsettings.feature.shortcuts.domain.ShortcutCatalog
import com.rbn.qtsettings.feature.usb.data.UsbSettingsStore
import com.rbn.qtsettings.platform.backup.AndroidBackupDocuments
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SettingsBackupStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("backup-owner-test", Context.MODE_PRIVATE)
    private val publisher = RecordingPublisher()
    private val dns = DnsSettingsStore(preferences)
    private val usb = UsbSettingsStore(preferences)
    private val automation = AutomationSettingsStore(preferences)
    private val keepScreenOn = KeepScreenOnSettingsStore(preferences)
    private val shortcuts = ShortcutSettingsStore(preferences, dns.dnsHostnames, publisher) {
        keepScreenOn.state.value.timeouts.map { it.duration }
    }
    private val backup = SettingsBackupStore(preferences, dns, usb, automation, shortcuts, keepScreenOn)
    // Same wiring as AppStores: timeout shortcuts follow the kept timeouts.
    init { keepScreenOn.onTimeoutsChanged = shortcuts::reconcileProviders }

    @Test fun keepScreenOnTimeouts_travelWithTheBackup() {
        val custom = KeepScreenOnSettings().withTimeout(45).withoutTimeout(KeepScreenOnDuration.Minutes(10))
            .withInCycle(KeepScreenOnDuration.Unlimited, false).copy(turnOffOnLock = false, requireUnlock = true)
        keepScreenOn.write(custom)
        val json = backup.exportSettingsBackupJson()
        val exported = JsonParser.parseString(json).asJsonObject.getAsJsonObject("keep_screen_on")
        assertFalse(exported.get("turnOffOnLock").asBoolean)
        assertTrue(exported.get("requireUnlock").asBoolean)
        assertEquals("[" +
            "{\"minutes\":5,\"inCycle\":true},{\"minutes\":30,\"inCycle\":true},{\"minutes\":45,\"inCycle\":true}," +
            "{\"minutes\":60,\"inCycle\":true},{\"minutes\":0,\"inCycle\":false}]", exported.get("timeouts").toString())
        keepScreenOn.write(KeepScreenOnSettings())
        backup.restoreSettingsBackupJson(json)
        assertEquals(custom, keepScreenOn.state.value)
        assertEquals(custom, KeepScreenOnSettingsStore(preferences).read())
    }

    @Test fun manualOrderAndTimeoutShortcuts_travelWithTheBackup() {
        val manual = KeepScreenOnSettings().withManualOrder(true).withTimeout(45)
            .withOrder(listOf(KeepScreenOnDuration.Unlimited, KeepScreenOnDuration.Minutes(60), KeepScreenOnDuration.Minutes(5),
                KeepScreenOnDuration.Minutes(10), KeepScreenOnDuration.Minutes(30), KeepScreenOnDuration.Minutes(45)))!!
        keepScreenOn.write(manual)
        val timeoutShortcut = ShortcutCatalog.getShortcutIdForKeepScreenOnTimeout(KeepScreenOnDuration.Minutes(45))
        assertTrue(shortcuts.setShortcutExposureEnabled(timeoutShortcut, true))
        val json = backup.exportSettingsBackupJson()

        keepScreenOn.write(KeepScreenOnSettings())
        assertFalse("The 45 min action leaves with its timeout", timeoutShortcut in shortcuts.state.value.enabledIds)
        backup.restoreSettingsBackupJson(json)
        assertEquals(manual, keepScreenOn.state.value)
        assertTrue(timeoutShortcut in shortcuts.state.value.enabledIds)
    }

    @Test fun backupWithoutKeepScreenOn_keepsTheCurrentTimeouts_andBadEntriesAreDropped() {
        val custom = KeepScreenOnSettings().withTimeout(2)
        keepScreenOn.write(custom)
        val json = JsonParser.parseString(backup.exportSettingsBackupJson()).asJsonObject
        // A backup made before the Keep screen on tile existed.
        json.remove("keep_screen_on")
        backup.restoreSettingsBackupJson(json.toString())
        assertEquals(custom, keepScreenOn.state.value)

        json.add("keep_screen_on", JsonParser.parseString("{\"timeouts\":[{\"minutes\":-1},null,{\"minutes\":99999}," +
            "{\"minutes\":15,\"inCycle\":false},{\"minutes\":15}]}"))
        backup.restoreSettingsBackupJson(json.toString())
        assertEquals(listOf(KeepScreenOnDuration.Minutes(15), KeepScreenOnDuration.Unlimited),
            keepScreenOn.state.value.timeouts.map { it.duration })
        assertFalse(keepScreenOn.state.value.timeouts.first().inCycle)
        assertTrue(keepScreenOn.state.value.turnOffOnLock)
        assertFalse(keepScreenOn.state.value.requireUnlock)
    }

    @Test fun portableRestore_doesNotCompleteOrRestartTheLocalOnboarding() {
        val app = AppSettingsStore(preferences)
        for (sourceCompleted in listOf(false, true)) {
            app.setOnboardingCompleted(sourceCompleted)
            app.setHelpShown(sourceCompleted)
            val json = backup.exportSettingsBackupJson()
            assertFalse(json.contains("onboarding", ignoreCase = true))
            // The destination device is at a different point in setup than the backup source.
            app.setOnboardingCompleted(!sourceCompleted)
            app.setHelpShown(!sourceCompleted)
            backup.restoreSettingsBackupJson(json)
            val reopened = AppSettingsStore(preferences)
            assertEquals(!sourceCompleted, reopened.onboardingCompleted.value)
            assertEquals(!sourceCompleted, reopened.helpShown.value)
        }
    }

    @Test fun invalidDocument_changesNeitherPersistentDataNorOwnersOrPublishing() {
        dns.addCustomDnsHostname("Home", "dns.example.com")
        usb.setRequireUnlock(true)
        automation.setNetworkTypeDetectionEnabled(true)
        shortcuts.setShortcutExposureEnabled(ShortcutCatalog.SHORTCUT_ID_DNS_OFF, true)
        val before = preferences.all.toMap()
        val beforeDns = dns.state.value
        val beforeUsb = usb.state.value
        val beforeShortcuts = shortcuts.state.value
        val publishes = publisher.history.size
        for (invalid in listOf("not json", "{}", backup.exportSettingsBackupJson().replace("\"schemaVersion\":1", "\"schemaVersion\":999"))) {
            assertThrows(IllegalArgumentException::class.java) { backup.restoreSettingsBackupJson(invalid) }
            assertEquals(before, preferences.all)
            assertEquals(beforeDns, dns.state.value)
            assertEquals(beforeUsb, usb.state.value)
            assertEquals(beforeShortcuts, shortcuts.state.value)
            assertTrue(automation.networkTypeDetectionEnabled.value)
            assertEquals(publishes, publisher.history.size)
        }
    }

    @Test fun documentRoundtrip_restoresOwnersAndPublisher_andSurvivesStoreRestart() {
        val app = AppSettingsStore(preferences)
        app.setHelpShown(true)
        dns.addCustomDnsHostname("Home", "dns.example.com")
        usb.setRequireUnlock(true)
        automation.setDnsStateOnMobile("off")
        val id = ShortcutCatalog.getShortcutIdForDnsEntry(dns.dnsHostnames.value.last { !it.isPredefined })
        shortcuts.setShortcutExposureEnabled(id, true)
        shortcuts.setShortcutFavorite(id, true)
        val file = File.createTempFile("backup-roundtrip", ".json", context.cacheDir)
        val documents = AndroidBackupDocuments(context, backup)
        try {
            documents.export(Uri.fromFile(file).toString())
            assertFalse(JsonParser.parseString(file.readText()).asJsonObject.has("helpShown"))
            dns.deleteCustomDnsHostname(dns.dnsHostnames.value.last { !it.isPredefined }.id)
            usb.setRequireUnlock(false)
            automation.setDnsStateOnMobile("auto")
            shortcuts.setShortcutExposureEnabled(id, false)
            documents.restore(Uri.fromFile(file).toString())
            assertTrue(usb.state.value.requireUnlock)
            assertEquals("off", automation.dnsStateOnMobile.value)
            assertEquals(setOf(id), shortcuts.state.value.enabledIds)
            assertEquals(setOf(id), publisher.history.last().first)
            assertTrue(publisher.entries.any { it.hostname == "dns.example.com" })
            assertTrue(AppSettingsStore(preferences).helpShown.value)
            val restartedDns = DnsSettingsStore(preferences)
            assertEquals(dns.dnsHostnames.value, restartedDns.dnsHostnames.value)
            assertEquals(usb.state.value, UsbSettingsStore(preferences).state.value)
            assertEquals(shortcuts.state.value, ShortcutSettingsStore(preferences, restartedDns.dnsHostnames, publisher).state.value)
        } finally { file.delete() }
    }
}
