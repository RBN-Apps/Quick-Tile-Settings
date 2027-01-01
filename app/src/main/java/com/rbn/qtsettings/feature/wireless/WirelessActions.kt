package com.rbn.qtsettings.feature.wireless

import android.os.Build
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.revert.RevertCountdown
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.privileged.domain.isAccessFailure
import com.rbn.qtsettings.feature.usb.domain.UsbActions
import com.rbn.qtsettings.feature.usb.domain.UsbAutoRevert
import com.rbn.qtsettings.feature.usb.domain.UsbSystemState
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.DEVELOPER
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.DEVELOPER_DISABLED
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.NEEDS_WRITE
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.NO_CYCLE_STATES
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.PORT
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.READ
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.SETTINGS
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.USB
import com.rbn.qtsettings.platform.wireless.WirelessDebuggingOperation.WIRELESS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

sealed interface WirelessSetResult {
    data object Success : WirelessSetResult
    data object DeveloperOptionsDisabled : WirelessSetResult
    data class Failure(val reason: PrivilegedFailure) : WirelessSetResult
}

data class WirelessState(
    val access: PrivilegedAccessState,
    val enabled: Boolean? = null,
    val capabilityFailure: PrivilegedFailure? = null,
    val busy: Boolean = false
) {
    val method: PrivilegedMethod? get() = access.method
    val failure: PrivilegedFailure? get() =
        if (capabilityFailure == PrivilegedFailure.Unsupported) capabilityFailure
        else access.failure ?: capabilityFailure
    val ready: Boolean get() = method != null && enabled != null && failure == null && !busy
}

/** Process-wide owner for the tile, settings, shortcuts, and pending revert. */
class WirelessActions(
    val settings: WirelessSettingsStore,
    private val access: PrivilegedAccessManager,
    private val runner: PrivilegedRunner,
    private val usb: UsbActions,
    private val usbAutoRevert: UsbAutoRevert,
    private val scope: CoroutineScope,
    private val endpoint: suspend (Int) -> String?,
    private val announce: (Int, String?) -> Unit
) {
    private val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    private val operation = Mutex()
    private var refreshPending = false
    private val mutableState = MutableStateFlow(WirelessState(access.state.value, capabilityFailure = unsupported()))
    val state = mutableState.asStateFlow()

    private val mutableSystem = MutableStateFlow(usb.read())
    val system = mutableSystem.asStateFlow()
    private val countdown = RevertCountdown(scope)
    val remainingSeconds = countdown.remainingSeconds
    private var addressJob: Job? = null
    private var pending: Revert? = null
    val revertToEnabled: Boolean get() = (pending?.before ?: 0) and WIRELESS != 0

    private sealed interface Request {
        data object Refresh : Request
        data object Toggle : Request
        data class Set(val enabled: Boolean) : Request
        data class Restore(val ticket: Revert) : Request
    }

    private data class Revert(
        val before: Int,
        val after: Int,
        val mask: Int,
        val usbGeneration: Long,
        val wirelessGeneration: Long
    )

    init {
        access.observe {
            val current = access.state.value
            mutableState.update {
                when {
                    current.generation != it.access.generation ->
                        it.copy(access = current, enabled = null, capabilityFailure = unsupported())
                    current.failure != null -> it.copy(access = current, enabled = null)
                    else -> it.copy(access = current)
                }
            }
        }
    }

    fun onSystemChanged() {
        val current = usb.read()
        publishSystem(current)
        mutableState.update {
            if (it.ready) it.copy(enabled = current.wireless) else it
        }
    }

    private fun publishSystem(current: UsbSystemState) {
        mutableSystem.value = current
        if (!current.wireless) addressJob?.cancel()
    }

    suspend fun refresh() { perform(Request.Refresh) }
    suspend fun toggle() { perform(Request.Toggle) }
    suspend fun set(enabled: Boolean): WirelessSetResult = checkNotNull(perform(Request.Set(enabled)))

    private suspend fun perform(request: Request): WirelessSetResult? {
        if (!supported) return WirelessSetResult.Failure(PrivilegedFailure.Unsupported)
        if (request is Request.Set || request is Request.Restore) operation.lock()
        else if (!operation.tryLock()) {
            if (request == Request.Refresh) refreshPending = true
            return null
        }
        try {
            refreshPending = false
            val result = execute(request)
            while (refreshPending) {
                refreshPending = false
                execute(Request.Refresh)
            }
            return result
        } finally {
            mutableState.update { it.copy(busy = false) }
            operation.unlock()
        }
    }

    private suspend fun execute(request: Request): WirelessSetResult {
        val config = settings.read()
        val mask = WIRELESS or (if (config.alsoToggleUsb) USB else 0) or
            (if (config.alsoHideDevOptions) DEVELOPER else 0)
        val usbGeneration = usb.generation()
        val wirelessGeneration = usb.wirelessGeneration()
        val argument = when (request) {
            Request.Refresh -> READ
            Request.Toggle -> WirelessDebuggingOperation.selection(
                mask, config.toggleEnable, config.toggleDisable, config.allowWithoutDevOptions
            )
            is Request.Set -> WirelessDebuggingOperation.selection(
                mask, request.enabled, !request.enabled, config.allowWithoutDevOptions
            )
            is Request.Restore -> {
                val ticket = request.ticket
                if (pending !== ticket) return WirelessSetResult.Success
                pending = null
                var restoreMask = ticket.mask
                // A later USB action owns its settings even if it reapplied the same value.
                if (ticket.usbGeneration != usbGeneration) restoreMask = restoreMask and WIRELESS
                if (ticket.wirelessGeneration != wirelessGeneration) restoreMask = restoreMask and WIRELESS.inv()
                if (restoreMask == 0) return WirelessSetResult.Success
                WirelessDebuggingOperation.restoration(restoreMask, ticket.before, ticket.after, config.allowWithoutDevOptions)
            }
        }

        val session = access.state.value
        val method = session.method ?: return WirelessSetResult.Failure(PrivilegedFailure.SetupRequired)
        val peeked = if (method == PrivilegedMethod.Root && session.failure == null) {
            val current = usb.read().bits()
            if (argument == READ) current else WirelessDebuggingOperation.preview(argument, current)
        } else NEEDS_WRITE
        val privileged = peeked == NEEDS_WRITE
        val result = if (privileged) {
            mutableState.update { it.copy(busy = true) }
            try {
                runner.run(method, SETTINGS, argument)
            } catch (cancelled: CancellationException) {
                if (argument != READ) mutableState.update { it.copy(enabled = null) }
                throw cancelled
            }
        } else PrivilegedResult.Success(peeked)

        val currentAccess = access.state.value
        if (currentAccess.generation != session.generation) {
            onSystemChanged()
            return WirelessSetResult.Failure(currentAccess.failure ?: PrivilegedFailure.ConnectionFailed)
        }
        if (result is PrivilegedResult.Failure) {
            onSystemChanged()
            mutableState.update { it.copy(enabled = null, capabilityFailure = result.reason.takeUnless { it.isAccessFailure }) }
            if (privileged) access.report(method, result.reason.takeIf { it.isAccessFailure }, session.generation)
            return WirelessSetResult.Failure(result.reason)
        }

        val value = (result as PrivilegedResult.Success).value
        val after = if (argument == READ) value else WirelessDebuggingOperation.after(value)
        publishSystem(UsbSystemState(usb = after and USB != 0, developerOptions = after and DEVELOPER != 0,
            wireless = after and WIRELESS != 0))
        mutableState.update { it.copy(enabled = after and WIRELESS != 0, capabilityFailure = null) }
        if (privileged) access.report(method, null, session.generation)
        if (argument == READ) return WirelessSetResult.Success

        if (value and NO_CYCLE_STATES != 0) {
            announce(R.string.toast_no_states_enabled_wireless, null)
            return WirelessSetResult.Success
        }
        if (value and DEVELOPER_DISABLED != 0) {
            if (request == Request.Toggle) announce(R.string.toast_developer_options_disabled, null)
            return WirelessSetResult.DeveloperOptionsDisabled
        }

        val before = WirelessDebuggingOperation.before(value)
        val changed = before xor after
        if (request is Request.Set || (request == Request.Toggle && changed != 0)) {
            pending = null
            countdown.cancel()
        }
        if (changed and (USB or DEVELOPER) != 0) usbAutoRevert.cancel()
        else if (request is Request.Set || changed and WIRELESS != 0) usbAutoRevert.preserveWirelessChoice()

        if (changed and WIRELESS != 0 && after and WIRELESS != 0) {
            addressJob?.cancel()
            addressJob = scope.launch { announceEndpoint(method, session.generation) }
        }

        val changedSelection = changed and mask
        if (request == Request.Toggle && changedSelection != 0 && config.enableAutoRevert && config.autoRevertDelaySeconds > 0) {
            val ticket = Revert(before, after, changedSelection, usbGeneration, wirelessGeneration)
            pending = ticket
            countdown.start(config.autoRevertDelaySeconds, { pending === ticket }) {
                scope.launch { perform(Request.Restore(ticket)) }
            }
        }
        return WirelessSetResult.Success
    }

    private suspend fun announceEndpoint(method: PrivilegedMethod, generation: Long) {
        repeat(40) {
            if (!usb.read().wireless || access.state.value.generation != generation) return
            val result = runner.run(method, PORT, 0) as? PrivilegedResult.Success ?: return
            if (result.value in 1..65535) {
                val address = endpoint(result.value)
                if (address != null && usb.read().wireless && access.state.value.generation == generation) {
                    announce(R.string.toast_wireless_debugging_endpoint, address)
                    return
                }
            }
            delay(250)
        }
    }

    private fun unsupported() = if (supported) null else PrivilegedFailure.Unsupported
}

private fun UsbSystemState.bits() = (if (wireless) WIRELESS else 0) or
    (if (usb) USB else 0) or (if (developerOptions) DEVELOPER else 0)
