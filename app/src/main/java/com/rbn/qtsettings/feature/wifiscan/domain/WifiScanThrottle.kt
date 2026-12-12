package com.rbn.qtsettings.feature.wifiscan.domain

import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod

sealed interface ScanThrottleResult {
    data class Success(val enabled: Boolean) : ScanThrottleResult
    data class Failure(val reason: PrivilegedFailure) : ScanThrottleResult
}

interface ScanThrottleGateway {
    /** Whether this Android release has the control at all; false never acquires privileges. */
    val supported: Boolean get() = true
    /**
     * The live value as any app may read it, or null when only [read] can tell. Acquires no
     * privileges, so it proves nothing about access.
     */
    suspend fun peek(): Boolean? = null
    suspend fun read(method: PrivilegedMethod): ScanThrottleResult
    suspend fun write(method: PrivilegedMethod, enabled: Boolean): ScanThrottleResult
}

interface ScanThrottlePreferences {
    var requireUnlock: Boolean
}

data class ScanThrottleState(
    /** Shared by every privileged tile; mirrored from the app-wide access manager. */
    val access: PrivilegedAccessState = PrivilegedAccessState(),
    val requireUnlock: Boolean = true,
    /** The last verified system value; kept while a new check runs, so the page does not flicker. */
    val enabled: Boolean? = null,
    /**
     * This tile's own capability: [PrivilegedFailure.Unsupported] or an unconfirmed write. Kept apart
     * from access, which can work while this particular control does not.
     */
    val capabilityFailure: PrivilegedFailure? = null,
    val busy: Boolean = false
) {
    val method: PrivilegedMethod? get() = access.method

    /** What stops the tile now. An unsupported device needs no setup, so it wins over access. */
    val failure: PrivilegedFailure? get() =
        if (capabilityFailure == PrivilegedFailure.Unsupported) capabilityFailure
        else access.failure ?: capabilityFailure

    val ready: Boolean get() = method != null && enabled != null && failure == null && !busy
}
