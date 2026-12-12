package com.rbn.qtsettings.platform.privileged

import rikka.shizuku.Shizuku
import java.io.Closeable

/** A binder death invalidates readiness even while the screen or quick settings remain open. */
class ShizukuAccessObserver(private val onChanged: () -> Unit) : Closeable {
    private val received = Shizuku.OnBinderReceivedListener { onChanged() }
    private val dead = Shizuku.OnBinderDeadListener { onChanged() }
    private val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> onChanged() }
    init {
        Shizuku.addBinderReceivedListener(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
    }
    override fun close() {
        Shizuku.removeBinderReceivedListener(received)
        Shizuku.removeBinderDeadListener(dead)
        Shizuku.removeRequestPermissionResultListener(permission)
    }
}
