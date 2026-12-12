package com.rbn.qtsettings.feature.privileged.domain

/**
 * Live execution identities for tiles whose system call the app's own uid may never make, not even
 * with WRITE_SECURE_SETTINGS. They are needed at every use, not once to grant a permission.
 * One choice per device: every such tile runs through the same method.
 */
enum class PrivilegedMethod { Shizuku, Root }

enum class PrivilegedFailure {
    SetupRequired, Unsupported, ShizukuStopped, ShizukuPermission, RootDenied,
    ConnectionFailed, TimedOut, VerificationFailed
}

/**
 * Whether a failure is about reaching the privileged identity (shared by every privileged tile)
 * rather than about one feature's system control. An unsupported control or an unconfirmed write
 * says nothing about the access itself: the privileged side ran and answered.
 */
val PrivilegedFailure.isAccessFailure: Boolean get() = when (this) {
    PrivilegedFailure.SetupRequired, PrivilegedFailure.ShizukuStopped, PrivilegedFailure.ShizukuPermission,
    PrivilegedFailure.RootDenied, PrivilegedFailure.ConnectionFailed, PrivilegedFailure.TimedOut -> true
    PrivilegedFailure.Unsupported, PrivilegedFailure.VerificationFailed -> false
}

sealed interface PrivilegedResult {
    /** The operation's own non-negative answer, for example 0/1 for a switch. */
    data class Success(val value: Int) : PrivilegedResult
    data class Failure(val reason: PrivilegedFailure) : PrivilegedResult
}

/**
 * Runs one allow-listed operation in a privileged process. Operations are fixed identifiers known to
 * the privileged side; nothing else (no shell text) crosses the boundary. A failure never silently
 * switches to the other method.
 */
interface PrivilegedRunner {
    suspend fun run(method: PrivilegedMethod, operation: String, argument: Int): PrivilegedResult
}

/** Device-local. Never stores whether access works; that is always checked live. */
interface PrivilegedAccessSettings {
    var method: PrivilegedMethod?
}

/**
 * The feature-independent probe. Must match `PrivilegedServer.ACCESS_PROBE`: it changes nothing and
 * answers [ACCESS_PROBE_GRANTED] only when it really runs as root or shell.
 */
const val ACCESS_PROBE = "access_probe"
const val ACCESS_PROBE_GRANTED = 1
