package com.rbn.qtsettings.feature.wireless

import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.revert.RevertCountdown
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.privileged.domain.isAccessFailure
import com.rbn.qtsettings.feature.usb.domain.UsbActions
import com.rbn.qtsettings.feature.usb.domain.UsbAutoRevert
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.DEVELOPER
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.MASK_SHIFT
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.PORT
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.READ
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.SETTINGS
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.USB
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.WIRELESS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One process-wide owner for the tile, settings and shortcuts. */
class WirelessActions(
    val settings: WirelessSettingsStore,
    private val access: PrivilegedAccessManager,
    private val runner: PrivilegedRunner,
    private val usb: UsbActions,
    private val usbAutoRevert: UsbAutoRevert,
    private val scope: CoroutineScope,
    private val endpoint: (Int) -> String?,
    private val announce: (Int, String?) -> Unit
) {
    val accessState = access.state
    private val operation = Mutex()
    private val countdown = RevertCountdown(scope)
    val remainingSeconds = countdown.remainingSeconds
    private val mutableSystem = MutableStateFlow(usb.read())
    val system = mutableSystem.asStateFlow()
    private var addressJob: Job? = null
    private var pending: Revert? = null
    val revertToEnabled: Boolean get() = (pending?.before ?: 0) and WIRELESS != 0

    private data class Revert(val before: Int, val after: Int, val mask: Int, val usbGeneration: Long)

    fun refresh() {
        mutableSystem.value = usb.read()
        if (!mutableSystem.value.wireless) addressJob?.cancel()
    }

    /** Null cycles the enabled entries. An explicit selection applies only the selected state. */
    fun request(enabled: Boolean? = null) = scope.launch { apply(enabled) }

    suspend fun apply(enabled: Boolean?): Unit = operation.withLock {
        val method = access.state.value.method ?: return@withLock
        val config = settings.read()
        val before = runSettings(method, READ) ?: return@withLock
        val wasEnabled = before and WIRELESS != 0
        val target = enabled ?: nextWirelessState(wasEnabled, config) ?: run {
            announce(R.string.toast_no_states_enabled_wireless, null)
            return@withLock
        }
        if (target && before and DEVELOPER == 0 && !config.alsoHideDevOptions && !config.allowWithoutDevOptions) {
            announce(R.string.toast_developer_options_disabled, null)
            return@withLock
        }
        val mask = WIRELESS or (if (config.alsoToggleUsb) USB else 0) or
            (if (config.alsoHideDevOptions) DEVELOPER else 0)
        val after = runSettings(method, encodeWrite(mask, if (target) mask else 0)) ?: return@withLock
        pending = null
        countdown.cancel()
        onChanged(before, after, method)
        val changed = (before xor after) and mask
        if (enabled == null && changed != 0 && config.enableAutoRevert && config.autoRevertDelaySeconds > 0) {
            val ticket = Revert(before, after, changed, usb.generation())
            pending = ticket
            countdown.start(config.autoRevertDelaySeconds, { pending === ticket }) {
                scope.launch { restore(ticket) }
            }
        }
    }

    private suspend fun restore(ticket: Revert): Unit = operation.withLock {
        if (pending !== ticket) return@withLock
        pending = null
        val method = access.state.value.method ?: return@withLock
        val current = runSettings(method, READ) ?: return@withLock
        // A later system write wins for that setting. An app USB action also wins for its
        // companion settings even if it happens to reapply a value already selected.
        val eligible = ticket.mask and (current xor ticket.after).inv()
        val mask = if (ticket.usbGeneration == usb.generation()) eligible else eligible and WIRELESS
        if (mask == 0) return@withLock
        if (mask and WIRELESS != 0 && ticket.before and WIRELESS != 0 &&
            current and DEVELOPER == 0 && !(mask and DEVELOPER != 0 && ticket.before and DEVELOPER != 0) &&
            !settings.read().allowWithoutDevOptions) return@withLock
        val restored = runSettings(method, encodeWrite(mask, ticket.before)) ?: return@withLock
        onChanged(current, restored, method)
    }

    private fun onChanged(before: Int, after: Int, method: PrivilegedMethod) {
        val changed = before xor after
        if (changed and (USB or DEVELOPER) != 0) usbAutoRevert.cancel()
        else if (changed and WIRELESS != 0) usbAutoRevert.preserveWirelessChoice()
        refresh()
        if (changed and WIRELESS != 0) {
            addressJob?.cancel()
            if (after and WIRELESS != 0) addressJob = scope.launch { announceEndpoint(method) }
        }
    }

    private suspend fun runSettings(method: PrivilegedMethod, request: Int): Int? {
        val generation = access.state.value.generation
        return when (val result = runner.run(method, SETTINGS, request)) {
            is PrivilegedResult.Success -> {
                access.report(method, null, generation)
                result.value
            }
            is PrivilegedResult.Failure -> {
                access.report(method, result.reason, generation)
                if (!result.reason.isAccessFailure) {
                    announce(R.string.toast_error_saving_settings, null)
                }
                refresh()
                null
            }
        }
    }

    private suspend fun announceEndpoint(method: PrivilegedMethod) {
        repeat(40) {
            if (!usb.read().wireless || access.state.value.method != method) return
            val result = runner.run(method, PORT, 0) as? PrivilegedResult.Success ?: return
            if (result.value in 1..65535 && usb.read().wireless) {
                endpoint(result.value)?.let {
                    announce(R.string.toast_wireless_debugging_endpoint, it)
                    return
                }
            }
            delay(250)
        }
    }
}

internal fun nextWirelessState(enabled: Boolean, settings: WirelessSettings): Boolean? = when {
    settings.toggleEnable && settings.toggleDisable -> !enabled
    settings.toggleEnable -> true
    settings.toggleDisable -> false
    else -> null
}

private fun encodeWrite(mask: Int, desired: Int) = (mask shl MASK_SHIFT) or (desired and mask)
