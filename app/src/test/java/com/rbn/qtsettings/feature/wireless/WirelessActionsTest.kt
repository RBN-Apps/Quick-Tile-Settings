package com.rbn.qtsettings.feature.wireless

import android.content.Context
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.dns.domain.DnsSettings
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessSettings
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.shortcuts.presentation.QuickActionKind
import com.rbn.qtsettings.feature.shortcuts.presentation.QuickActionResolver
import com.rbn.qtsettings.feature.shortcuts.presentation.TileType
import com.rbn.qtsettings.feature.usb.UsbActionsTest
import com.rbn.qtsettings.feature.usb.domain.UsbActions
import com.rbn.qtsettings.feature.usb.domain.UsbAutoRevert
import com.rbn.qtsettings.feature.usb.domain.UsbSettings
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation
import com.rbn.qtsettings.platform.wireless.wirelessEndpoint
import com.rbn.qtsettings.platform.wireless.runWirelessSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WirelessActionsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val preferences = context.getSharedPreferences("wireless_test", Context.MODE_PRIVATE)
    private val store = WirelessSettingsStore(preferences)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val gateway = UsbActionsTest.FakeGateway()
    private val usb = UsbActions(gateway)
    private val usbRevert = UsbAutoRevert(usb, scope)
    private val messages = mutableListOf<Pair<Int, String?>>()
    private var portReads = 0
    private var portResult: PrivilegedResult = PrivilegedResult.Success(38451)
    private var settingsFailure: PrivilegedFailure? = null
    private var settingsCalls = 0
    private var afterCall: () -> Unit = {}
    private val runner = object : PrivilegedRunner {
        override suspend fun run(method: PrivilegedMethod, operation: String, argument: Int): PrivilegedResult {
            if (operation == WirelessDebuggingOperation.PORT) {
                portReads++
                return portResult
            }
            settingsCalls++
            settingsFailure?.let { return PrivilegedResult.Failure(it) }
            val result = runWirelessSettings(argument, {
                val state = gateway.snapshot
                (if (state.wireless) WirelessDebuggingOperation.WIRELESS else 0) or
                    (if (state.usb) WirelessDebuggingOperation.USB else 0) or
                    (if (state.developerOptions) WirelessDebuggingOperation.DEVELOPER else 0)
            }) { desired, mask ->
                val state = gateway.snapshot
                fun value(bit: Int, before: Boolean) = if (bit and mask == 0) before else bit and desired != 0
                gateway.snapshot = state.copy(
                    wireless = value(WirelessDebuggingOperation.WIRELESS, state.wireless),
                    usb = value(WirelessDebuggingOperation.USB, state.usb),
                    developerOptions = value(WirelessDebuggingOperation.DEVELOPER, state.developerOptions)
                )
            }
            afterCall()
            return PrivilegedResult.Success(result)
        }
    }
    private val access = PrivilegedAccessManager(object : PrivilegedAccessSettings {
        override var method: PrivilegedMethod? = PrivilegedMethod.Shizuku
    }, runner)
    private val actions = WirelessActions(store, access, runner, usb, usbRevert, scope,
        { wirelessEndpoint(InetAddress.getByName("192.0.2.15"), it) },
        { resource, address -> messages.add(resource to address) })

    @After fun tearDown() = scope.cancel()

    @Test fun enablingNotifiesWithTheDynamicConnectPortOnce() = runBlocking {
        actions.set(true)
        actions.set(true)
        actions.set(false)

        assertFalse(gateway.snapshot.wireless)
        assertEquals(1, portReads)
        assertEquals(listOf(R.string.toast_wireless_debugging_endpoint to "192.0.2.15:38451"), messages)
    }

    @Test fun timingOutWhileReadingThePortDoesNotAnnounceAnything() = runBlocking {
        portResult = PrivilegedResult.Failure(PrivilegedFailure.TimedOut)
        actions.set(true)
        assertTrue(gateway.snapshot.wireless)
        assertEquals(1, portReads)
        assertTrue(messages.isEmpty())
    }

    @Test fun linkedSettingsAndRevertUseTheWirelessPreferences() = runBlocking {
        gateway.snapshot = gateway.snapshot.copy(developerOptions = false)
        store.update { it.copy(alsoToggleUsb = true, alsoHideDevOptions = true, enableAutoRevert = true) }
        actions.toggle()
        assertTrue(gateway.snapshot.wireless && gateway.snapshot.usb && gateway.snapshot.developerOptions)
        assertEquals(5, actions.remainingSeconds.value)
        assertFalse(actions.revertToEnabled)
        actions.set(false)
        assertFalse(gateway.snapshot.wireless || gateway.snapshot.usb || gateway.snapshot.developerOptions)
        assertEquals(null, actions.remainingSeconds.value)
    }

    @Test fun repeatEnableOnlyTapKeepsTheOriginalRestoration() = runBlocking {
        val initial = gateway.snapshot.copy(developerOptions = false)
        gateway.snapshot = initial
        store.update { it.copy(toggleDisable = false, alsoToggleUsb = true, alsoHideDevOptions = true,
            enableAutoRevert = true, autoRevertDelaySeconds = 1) }
        actions.toggle()
        actions.toggle()
        assertEquals(1, actions.remainingSeconds.value)
        withTimeout(3000) { actions.remainingSeconds.first { it == null } }
        withTimeout(3000) { actions.system.first { it == initial } }
        assertEquals(initial, gateway.snapshot)
    }

    @Test fun explicitSameValueProtectsWirelessFromAnOlderUsbTimer() = runBlocking {
        val initial = gateway.snapshot
        usb.set(true, false, true)
        usbRevert.schedule(initial, usb.generation())
        assertEquals(WirelessSetResult.Success, actions.set(true))
        usbRevert.finish(UsbSettings(alsoDisableWirelessDebugging = true))
        assertEquals(initial.copy(wireless = true), gateway.snapshot)
    }

    @Test fun laterLinkedUsbChoiceWinsEvenWhenWirelessWasAlreadyEnabled() = runBlocking {
        store.update { it.copy(enableAutoRevert = true, autoRevertDelaySeconds = 1) }
        actions.toggle()
        usb.set(true, false, true)
        withTimeout(3000) { actions.remainingSeconds.first { it == null } }
        assertTrue(gateway.snapshot.wireless)
    }

    @Test fun setupIsRequiredBeforeAShortcutCanWrite() = runBlocking {
        val unconfigured = PrivilegedAccessManager(object : PrivilegedAccessSettings {
            override var method: PrivilegedMethod? = null
        }, runner)
        val shortcut = WirelessActions(store, unconfigured, runner, usb, usbRevert, scope, { null }, { _, _ -> })
        assertEquals(WirelessSetResult.Failure(PrivilegedFailure.SetupRequired), shortcut.set(true))
        assertEquals(0, settingsCalls)
    }

    @Test fun changingTheAccessMethodInvalidatesTheLastConfirmedValue() = runBlocking {
        actions.refresh()
        assertTrue(actions.state.value.ready)
        access.select(PrivilegedMethod.Root)
        assertEquals(null, actions.state.value.enabled)
        assertFalse(actions.state.value.ready)
        settingsFailure = PrivilegedFailure.RootDenied
        assertEquals(WirelessSetResult.Failure(PrivilegedFailure.RootDenied), actions.set(true))
        assertEquals(PrivilegedFailure.RootDenied, access.state.value.failure)
        settingsFailure = null
        actions.refresh()
        assertTrue(access.state.value.verified)
        assertTrue(actions.state.value.ready)
    }

    @Test fun rootPeekIsLocalAndDoesNotVerifyRoot() = runBlocking {
        access.select(PrivilegedMethod.Root)
        actions.refresh()
        assertEquals(0, settingsCalls)
        assertEquals(false, actions.state.value.enabled)
        assertFalse(access.state.value.verified)
        actions.toggle()
        assertEquals(1, settingsCalls)
        assertTrue(access.state.value.verified)
    }

    @Test fun stoppedShizukuIsReportedAndRecoveryRefreshesTheValue() = runBlocking {
        settingsFailure = PrivilegedFailure.ShizukuStopped
        actions.refresh()
        assertEquals(PrivilegedFailure.ShizukuStopped, actions.state.value.failure)
        assertFalse(actions.state.value.ready)
        settingsFailure = null
        actions.refresh()
        assertTrue(actions.state.value.ready)
    }

    @Test fun failedWriteVerificationDoesNotRevokeAccess() = runBlocking {
        settingsFailure = PrivilegedFailure.VerificationFailed
        actions.toggle()
        assertEquals(PrivilegedFailure.VerificationFailed, actions.state.value.failure)
        assertTrue(access.state.value.verified)
    }

    @Test fun previousMethodCannotVerifyANewSession() = runBlocking {
        afterCall = { access.select(PrivilegedMethod.Root) }
        actions.refresh()
        assertEquals(PrivilegedMethod.Root, actions.state.value.method)
        assertFalse(access.state.value.verified)
        assertEquals(null, actions.state.value.enabled)
    }

    @Test fun wirelessLongPressHonorsItsOwnCycleChoices() {
        val actions = QuickActionResolver.buildQuickActions(context, DnsSettings(), UsbSettings(), TileType.WIRELESS,
            wireless = WirelessSettings(toggleEnable = false))
        assertEquals(listOf(QuickActionKind.WirelessDebugging(false)), actions.map { it.kind })
    }
}
