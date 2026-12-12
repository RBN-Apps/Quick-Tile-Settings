package com.rbn.qtsettings.feature.wifiscan.domain

import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.isAccessFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/**
 * Shared by the screen, QS tile and shortcuts. Rapid taps never queue stale toggles. Access (method,
 * verdict) belongs to [access]; this owner keeps only the tile's value and its own capability.
 */
class ScanThrottleActions(
    private val preferences: ScanThrottlePreferences,
    private val access: PrivilegedAccessManager,
    private val gateway: ScanThrottleGateway
) {
    private val operation = Mutex()
    private var refreshPending = false
    private val mutableState = MutableStateFlow(ScanThrottleState(
        access = access.state.value,
        requireUnlock = preferences.requireUnlock,
        capabilityFailure = if (gateway.supported) null else PrivilegedFailure.Unsupported
    ))
    val state = mutableState.asStateFlow()

    init {
        // Reactive: another screen choosing a method, or Shizuku dying, invalidates this tile now,
        // not at its next check. Never unregistered; both owners live as long as the process.
        access.observe {
            val current = access.state.value
            mutableState.update {
                when {
                    // A value read through another identity says nothing about the new one.
                    current.generation != it.access.generation ->
                        it.copy(access = current, enabled = null, capabilityFailure = unsupported())
                    current.failure != null -> it.copy(access = current, enabled = null)
                    else -> it.copy(access = current)
                }
            }
        }
    }

    fun requireUnlock(value: Boolean) {
        preferences.requireUnlock = value
        mutableState.update { it.copy(requireUnlock = value) }
    }

    suspend fun refresh() { perform(Request.Refresh) }
    suspend fun toggle() { perform(Request.Toggle) }

    /**
     * For shortcuts and quick actions, which name the state they want. Unlike a tile tap this waits
     * for a running check instead of being dropped, and does not write when the state already holds.
     */
    suspend fun set(enabled: Boolean): ScanThrottleResult = checkNotNull(perform(Request.Set(enabled)))

    private sealed interface Request {
        data object Refresh : Request
        data object Toggle : Request
        data class Set(val enabled: Boolean) : Request
    }

    /** The final result, or null when an overlapping tap or check was dropped. */
    private suspend fun perform(request: Request): ScanThrottleResult? {
        if (!gateway.supported) {
            mutableState.update { it.copy(enabled = null, capabilityFailure = PrivilegedFailure.Unsupported) }
            return ScanThrottleResult.Failure(PrivilegedFailure.Unsupported)
        }
        if (request is Request.Set) operation.lock()
        else if (!operation.tryLock()) {
            if (request == Request.Refresh) refreshPending = true
            return null
        }
        // Set while a write may have reached the system service without its answer reaching us.
        var writeInFlight = false
        try {
            var pending: Request = request
            var result: ScanThrottleResult? = null
            do {
                val session = access.state.value
                val method = session.method ?: return ScanThrottleResult.Failure(PrivilegedFailure.SetupRequired)
                refreshPending = false
                // Root is acquired to write, and to look again after it failed. Reading through it
                // would start the root helper, and the root manager's notice with it, each time the
                // tile is merely shown. Shizuku reads stay privileged: its helper is cheap to reach,
                // and the read is what notices a stopped Shizuku before the tap.
                val peeked = if (method == PrivilegedMethod.Root && session.failure == null) gateway.peek() else null
                var privileged = peeked == null
                // Busy only while the privileged side works, so a plain look never blinks the tile.
                if (privileged) mutableState.update { it.copy(busy = true) }
                // Always the live value, never the one this process saw last.
                val before = peeked?.let { ScanThrottleResult.Success(it) } ?: gateway.read(method)
                val target = when (val current = pending) {
                    Request.Refresh -> null
                    Request.Toggle -> (before as? ScanThrottleResult.Success)?.enabled?.not()
                    is Request.Set -> current.enabled
                }
                val outcome = if (access.state.value.generation != session.generation) {
                    // A change during the read must not start a write under the old identity.
                    ScanThrottleResult.Failure(access.state.value.failure ?: PrivilegedFailure.ConnectionFailed)
                } else if (target != null && before is ScanThrottleResult.Success && before.enabled != target) {
                    privileged = true
                    mutableState.update { it.copy(busy = true) }
                    writeInFlight = true
                    val written = gateway.write(method, target)
                    writeInFlight = false
                    if (written is ScanThrottleResult.Success && written.enabled != target)
                        ScanThrottleResult.Failure(PrivilegedFailure.VerificationFailed)
                    else written
                } else before
                // The method changed while this ran: the answer belongs to the old identity.
                if (access.state.value.generation == session.generation) {
                    mutableState.update {
                        when (outcome) {
                            is ScanThrottleResult.Success -> it.copy(enabled = outcome.enabled, capabilityFailure = null)
                            is ScanThrottleResult.Failure -> it.copy(enabled = null,
                                capabilityFailure = outcome.reason.takeUnless { reason -> reason.isAccessFailure })
                        }
                    }
                    // Any answer from the privileged side proves access; only access failures revoke
                    // it. A value read without privileges says nothing either way.
                    if (privileged) access.report(method, (outcome as? ScanThrottleResult.Failure)?.reason
                        ?.takeIf { it.isAccessFailure }, session.generation)
                }
                // A queued refresh only updates the state; the caller gets its own request's outcome.
                if (result == null) result = outcome
                pending = Request.Refresh
            } while (refreshPending) // Do not lose a binder-death notification during a write.
            return result
        } finally {
            // A cancelled write may already have changed the system: the old value is no longer known.
            mutableState.update { if (writeInFlight) it.copy(busy = false, enabled = null) else it.copy(busy = false) }
            operation.unlock()
        }
    }

    private fun unsupported() = if (gateway.supported) null else PrivilegedFailure.Unsupported
}
