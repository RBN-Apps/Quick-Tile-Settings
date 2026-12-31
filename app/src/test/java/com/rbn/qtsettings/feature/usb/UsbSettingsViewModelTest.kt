package com.rbn.qtsettings.feature.usb

import android.content.Context
import com.rbn.qtsettings.feature.usb.data.UsbSettingsStore
import com.rbn.qtsettings.feature.usb.domain.UsbActions
import com.rbn.qtsettings.feature.usb.domain.UsbAutoRevert
import com.rbn.qtsettings.feature.usb.presentation.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

@RunWith(RobolectricTestRunner::class)
class UsbSettingsViewModelTest {

    @Test fun legacyUnlockSettingIsCopiedOnceAndThenIndependent() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("qt_settings_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear()
            .putBoolean("usb_toggle_enable", false)
            .putBoolean("usb_toggle_disable", false)
            .putBoolean("usb_also_hide_dev_options", true)
            .putBoolean("usb_also_disable_wireless_debugging", true)
            .putBoolean("usb_enable_auto_revert", true)
            .putInt("usb_auto_revert_delay_seconds", 27)
            .putBoolean("usb_require_unlock", true).commit()
        val store = UsbSettingsStore(prefs)
        assertEquals(com.rbn.qtsettings.feature.usb.domain.UsbSettings(false, false, true, true, true, 27, true,
            wirelessRequireUnlock = true), store.read())
        store.setRequireUnlock(false)
        assertTrue(UsbSettingsStore(prefs).read().wirelessRequireUnlock)
        store.setRequireUnlock(true)
        store.setWirelessRequireUnlock(false)
        assertTrue(store.read().requireUnlock)
        assertFalse(UsbSettingsStore(prefs).read().wirelessRequireUnlock)
        store.setToggleEnable(true)
        assertTrue(prefs.getBoolean("usb_toggle_enable", false))
        prefs.edit().clear().commit()
        store.refresh()
        assertEquals(com.rbn.qtsettings.feature.usb.domain.UsbSettings(), store.state.value)
    }

    @Test fun wirelessSwitchUpdatesOnlyWirelessAndReportsMissingPermission() = runBlocking {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("wireless-vm-test", Context.MODE_PRIVATE)
        val gateway = UsbActionsTest.FakeGateway()
        val actions = UsbActions(gateway)
        val vm = UsbSettingsViewModel(UsbSettingsStore(prefs), actions, UsbAutoRevert(actions, CoroutineScope(Dispatchers.Unconfined)))
        val before = gateway.snapshot
        vm.onAction(UsbSettingsAction.ToggleWireless)
        assertEquals(before.copy(wireless = true), vm.state.value.system)
        vm.onAction(UsbSettingsAction.ToggleWireless)
        assertEquals(before, vm.state.value.system)
        gateway.permission = false
        vm.onAction(UsbSettingsAction.ToggleWireless)
        assertEquals(com.rbn.qtsettings.R.string.toast_permission_not_granted_adb, vm.events.first())
        assertFalse(vm.state.value.hasPermission)
        assertEquals(before, gateway.snapshot)
    }

    @Test fun cycleFromOverview_advancesTheSameCycleAsTheTile() = runBlocking {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("usb-vm-cycle-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = UsbSettingsStore(prefs)
        val gateway = UsbActionsTest.FakeGateway()
        val actions = UsbActions(gateway)
        val vm = UsbSettingsViewModel(store, actions, UsbAutoRevert(actions, CoroutineScope(Dispatchers.Unconfined)))
        assertFalse(gateway.snapshot.usb)
        vm.onAction(UsbSettingsAction.Cycle)
        assertTrue(gateway.snapshot.usb)
        assertTrue(vm.state.value.system.active)
        assertEquals(com.rbn.qtsettings.R.string.shortcut_toast_usb_on, vm.events.first())
        vm.onAction(UsbSettingsAction.Cycle)
        assertFalse(gateway.snapshot.usb)
    }

    @Test fun cycleSelectionPersists_withoutChangingSystem_andDirectActionRefreshesStateAndEmitsOnce() = runBlocking {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("usb-vm-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = UsbSettingsStore(prefs)
        val gateway = UsbActionsTest.FakeGateway()
        val actions = UsbActions(gateway)
        val vm = UsbSettingsViewModel(store, actions, UsbAutoRevert(actions, CoroutineScope(Dispatchers.Unconfined)))
        vm.onAction(UsbSettingsAction.ToggleEnable(false))
        assertFalse(vm.state.value.settings.toggleEnable)
        assertFalse(UsbSettingsStore(prefs).read().toggleEnable)
        assertTrue(gateway.writes.isEmpty())
        vm.onAction(UsbSettingsAction.SetActive(true))
        assertTrue(vm.state.value.system.active)
        assertEquals(com.rbn.qtsettings.R.string.shortcut_toast_usb_on, vm.events.first())
        gateway.snapshot = gateway.snapshot.copy(usb = false)
        vm.refresh()
        assertFalse(vm.state.value.system.active)
        prefs.edit().putBoolean(UsbSettingsStore.KEY_USB_REQUIRE_UNLOCK, true).commit()
        store.refresh()
        assertTrue(vm.state.value.settings.requireUnlock)
    }

    @Test fun allowWithoutDevOptions_isMutuallyExclusiveWithAlsoHideDevOptions() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("usb-vm-mutex-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = UsbSettingsStore(prefs)
        val gateway = UsbActionsTest.FakeGateway().apply {
            snapshot = com.rbn.qtsettings.feature.usb.domain.UsbSystemState(false, true, false)
        }
        val actions = UsbActions(gateway)
        val vm = UsbSettingsViewModel(store, actions, UsbAutoRevert(actions, CoroutineScope(Dispatchers.Unconfined)))

        vm.onAction(UsbSettingsAction.AlsoHideDevOptions(true))
        assertTrue(vm.state.value.settings.alsoHideDevOptions)
        assertFalse(vm.state.value.settings.allowWithoutDevOptions)

        vm.onAction(UsbSettingsAction.AllowWithoutDevOptions(true))
        assertTrue(vm.state.value.settings.allowWithoutDevOptions)
        assertFalse(vm.state.value.settings.alsoHideDevOptions)

        vm.onAction(UsbSettingsAction.AlsoHideDevOptions(true))
        assertTrue(vm.state.value.settings.alsoHideDevOptions)
        assertFalse(vm.state.value.settings.allowWithoutDevOptions)
    }

    @Test fun allowWithoutDevOptions_onUnsupportedRom_suggestsAndEnablesDeveloperOptions() = runBlocking {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("usb-vm-unsupported-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = UsbSettingsStore(prefs)
        val gateway = UsbActionsTest.FakeGateway().apply {
            snapshot = com.rbn.qtsettings.feature.usb.domain.UsbSystemState(false, false, false)
            rejectUsbWithoutDevOptions = true
        }
        val actions = UsbActions(gateway)
        val vm = UsbSettingsViewModel(store, actions, UsbAutoRevert(actions, CoroutineScope(Dispatchers.Unconfined)))

        vm.onAction(UsbSettingsAction.AllowWithoutDevOptions(true))
        assertTrue(vm.state.value.withoutDevOptionsUnsupported)
        assertTrue(vm.state.value.showEnableDevOptionsSuggestion)

        vm.onAction(UsbSettingsAction.EnableDeveloperOptions)
        assertTrue(gateway.snapshot.developerOptions)
        assertFalse(vm.state.value.settings.allowWithoutDevOptions)
        assertFalse(vm.state.value.withoutDevOptionsUnsupported)
        assertFalse(vm.state.value.showEnableDevOptionsSuggestion)
        assertEquals(com.rbn.qtsettings.R.string.toast_developer_options_enabled, vm.events.first())
    }

    @Test fun autoRevertRejectedWithoutDeveloperOptions_recordsIncompatibility() = runBlocking {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("usb-vm-revert-unsupported-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = UsbSettingsStore(prefs).apply {
            setAllowWithoutDevOptions(true)
            setEnableAutoRevert(true)
            setAutoRevertDelaySeconds(1)
        }
        val gateway = UsbActionsTest.FakeGateway().apply {
            snapshot = com.rbn.qtsettings.feature.usb.domain.UsbSystemState(true, true, false)
            rejectUsbWithoutDevOptions = true
        }
        val actions = UsbActions(gateway)
        val vm = UsbSettingsViewModel(store, actions, UsbAutoRevert(actions, CoroutineScope(Dispatchers.Unconfined)))

        vm.onAction(UsbSettingsAction.Cycle)
        assertFalse(gateway.snapshot.usb)
        // Developer Options are turned off before the revert tries to re-enable USB debugging.
        gateway.snapshot = gateway.snapshot.copy(developerOptions = false)

        withTimeout(5_000) { vm.state.first { it.withoutDevOptionsUnsupported } }
        assertTrue(vm.state.value.showEnableDevOptionsSuggestion)
    }
}
