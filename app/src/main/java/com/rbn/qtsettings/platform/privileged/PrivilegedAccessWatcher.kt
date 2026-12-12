package com.rbn.qtsettings.platform.privileged

import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import rikka.shizuku.Shizuku

/**
 * Process-wide: keeps [PrivilegedAccessManager] truthful while no screen or tile listens. A dead
 * binder fails access at once; a returning binder or a changed grant only clears the old verdict,
 * so nothing binds a Shizuku helper in the background. Visible owners check again themselves.
 */
object PrivilegedAccessWatcher {
    @Volatile private var attached = false

    fun attach(manager: PrivilegedAccessManager) {
        if (attached) return
        attached = true
        Shizuku.addBinderDeadListener {
            manager.onAccessLost(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuStopped)
        }
        // Not sticky: the binder of a fresh process arriving is no change of access.
        Shizuku.addBinderReceivedListener { manager.onAccessMayHaveChanged(PrivilegedMethod.Shizuku) }
        Shizuku.addRequestPermissionResultListener { _, _ ->
            manager.onAccessMayHaveChanged(PrivilegedMethod.Shizuku)
        }
    }
}
