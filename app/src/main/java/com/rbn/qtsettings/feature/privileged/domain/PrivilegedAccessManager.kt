package com.rbn.qtsettings.feature.privileged.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What the app knows about Root/Shizuku access right now, independent of any tile's own system
 * control. A tile can still be unsupported on a device whose access is verified.
 */
data class PrivilegedAccessState(
    val method: PrivilegedMethod? = null,
    /** A feature-independent probe for [method] is running. Earlier verdicts stay visible meanwhile. */
    val checking: Boolean = false,
    /** [method] answered as root or shell since it was chosen, and nothing has failed since. */
    val verified: Boolean = false,
    /** Only access failures (see [isAccessFailure]); a tile's capability never appears here. */
    val failure: PrivilegedFailure? = if (method == null) PrivilegedFailure.SetupRequired else null,
    /** Changes when the method or the underlying authorization is replaced. */
    val generation: Long = 0
) {
    val usable: Boolean get() = method != null && verified && failure == null
}

/**
 * App-wide owner of the Root/Shizuku method and its live verdict. Every privileged tile, the shared
 * setup page and the permission page observe the same state, so choosing another method or losing
 * Shizuku invalidates all of them at once. Never stores readiness: it is checked live after every
 * process start.
 *
 * Domain-only and scope-free: callers run [verify] in their own scope; listeners run synchronously
 * on the thread that changed the state.
 */
class PrivilegedAccessManager(
    private val settings: PrivilegedAccessSettings,
    private val runner: PrivilegedRunner
) {
    private val lock = Any()
    private val mutableState = MutableStateFlow(PrivilegedAccessState(settings.method))
    val state: StateFlow<PrivilegedAccessState> = mutableState.asStateFlow()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var probes = 0

    /** Called synchronously after every change; read [state] for the current value. */
    fun observe(listener: () -> Unit): AutoCloseable {
        listeners += listener
        return AutoCloseable { listeners -= listener }
    }

    /**
     * Chooses the one method every privileged tile uses. Switching invalidates what was verified for
     * the previous method, including the tiles' last confirmed values.
     */
    fun select(method: PrivilegedMethod) {
        change {
            if (mutableState.value.method == method) return@change
            settings.method = method
            probes = 0
            mutableState.value = PrivilegedAccessState(method, generation = mutableState.value.generation + 1)
        }
    }

    /**
     * Checks [PrivilegedAccessState.method] with a harmless probe that does not touch any tile's
     * setting. Returns the state afterwards. Cancelling leaves the previous verdict in place.
     */
    suspend fun verify(): PrivilegedAccessState {
        var method: PrivilegedMethod? = null
        var started = 0L
        change {
            method = mutableState.value.method
            started = mutableState.value.generation
            if (method == null) mutableState.update { it.copy(verified = false, failure = PrivilegedFailure.SetupRequired) }
            else {
                probes++
                mutableState.update { it.copy(checking = true) }
            }
        }
        val chosen = method ?: return state.value
        var failure: PrivilegedFailure? = PrivilegedFailure.ConnectionFailed
        var answered = false
        try {
            failure = when (val result = runner.run(chosen, ACCESS_PROBE, 0)) {
                is PrivilegedResult.Success ->
                    if (result.value == ACCESS_PROBE_GRANTED) null else denied(chosen)
                // An unknown probe means an outdated helper, not an unsupported device.
                is PrivilegedResult.Failure ->
                    if (result.reason.isAccessFailure) result.reason else PrivilegedFailure.ConnectionFailed
            }
            answered = true
        } finally {
            change {
                if (started != mutableState.value.generation) return@change // Another method was chosen meanwhile.
                probes = (probes - 1).coerceAtLeast(0)
                mutableState.update {
                    val checked = if (answered) it.copy(verified = failure == null, failure = failure) else it
                    checked.copy(checking = probes > 0)
                }
            }
        }
        return state.value
    }

    /**
     * A tile's own operation through [method] is evidence about access too: success (or any answer
     * from the privileged side) verifies it, an access failure invalidates it. Pass null for success.
     * Capability failures ([isAccessFailure] false) leave access untouched.
     */
    fun report(method: PrivilegedMethod, failure: PrivilegedFailure?, generation: Long = state.value.generation) {
        if (failure != null && !failure.isAccessFailure) return
        change {
            if (mutableState.value.method != method || mutableState.value.generation != generation) return@change
            mutableState.update { it.copy(verified = failure == null, failure = failure) }
        }
    }

    /** The platform saw [method] go away, for example Shizuku's binder died. No probe needed. */
    fun onAccessLost(method: PrivilegedMethod, failure: PrivilegedFailure) {
        require(failure.isAccessFailure)
        change {
            val current = mutableState.value
            if (current.method != method) return@change
            probes = 0
            mutableState.value = PrivilegedAccessState(method, failure = failure, generation = current.generation + 1)
        }
    }

    /**
     * The platform saw [method] come back (Shizuku started or a grant changed). The old failure no
     * longer holds, but nothing is verified until someone checks again.
     */
    fun onAccessMayHaveChanged(method: PrivilegedMethod) {
        change {
            val current = mutableState.value
            if (current.method != method || (current.failure == null && !current.verified)) return@change
            probes = 0
            mutableState.value = PrivilegedAccessState(method, generation = current.generation + 1)
        }
    }

    private inline fun change(block: () -> Unit) {
        val before: PrivilegedAccessState
        val after: PrivilegedAccessState
        synchronized(lock) {
            before = mutableState.value
            block()
            after = mutableState.value
        }
        if (before != after) listeners.forEach { it() }
    }

    private fun denied(method: PrivilegedMethod) =
        if (method == PrivilegedMethod.Root) PrivilegedFailure.RootDenied else PrivilegedFailure.ShizukuPermission
}
