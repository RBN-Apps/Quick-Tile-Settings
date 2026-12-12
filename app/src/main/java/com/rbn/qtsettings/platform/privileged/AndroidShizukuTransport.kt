package com.rbn.qtsettings.platform.privileged

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import rikka.shizuku.Shizuku

/**
 * One connection owner per process: Shizuku keys user services by tag, so a second owner binding
 * the same tag would share, and could destroy, the first one's service.
 */
internal object ShizukuConnections {
    @Volatile private var owner: ShizukuConnectionOwner? = null

    fun shared(context: Context): ShizukuConnectionOwner = owner ?: synchronized(this) {
        owner ?: ShizukuConnectionOwner(AndroidShizukuTransport(context.applicationContext)).also { owner = it }
    }
}

/**
 * Serialize changes to the SDK's connection registry on the owner's workers. Synchronous IPC
 * must never block the UI thread, which also delivers the SDK's service callbacks.
 */
internal class AndroidShizukuTransport(context: Context) : ShizukuTransport {
    private val registry = Any()
    private val args = Shizuku.UserServiceArgs(ComponentName(context, PrivilegedUserService::class.java))
        .tag("privileged").processNameSuffix("privileged").daemon(false).version(1)

    override fun server(): Any? = Shizuku.getBinder()?.takeIf { it.isBinderAlive }

    override fun bind(listener: ShizukuTransport.Listener): ShizukuTransport.Binding {
        if (Shizuku.isPreV11() || Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED)
            throw SecurityException("Shizuku permission required")
        val connection = Connection(listener)
        synchronized(registry) { Shizuku.bindUserService(args, connection) }
        return object : ShizukuTransport.Binding {
            // Rebinding a live connection makes the server authorize this client again without
            // restarting the service; it may repeat onServiceConnected with the same binder.
            override fun reauthorize() = synchronized(registry) { Shizuku.bindUserService(args, connection) }
            override fun destroy() = synchronized(registry) { Shizuku.unbindUserService(args, connection, true) }
        }
    }

    // Main-thread confined.
    private class Connection(private val listener: ShizukuTransport.Listener) : ServiceConnection {
        private var endpoint: BinderEndpoint? = null

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null) return listener.disconnected(IllegalStateException("Empty user service binding"))
            // The same binder keeps the same endpoint, so repeated callbacks are recognizable.
            val known = endpoint?.takeIf { it.binder === binder } ?: BinderEndpoint(binder).also { endpoint = it }
            listener.connected(known)
        }
        override fun onServiceDisconnected(name: ComponentName?) =
            listener.disconnected(IllegalStateException("User service disconnected"))
        override fun onBindingDied(name: ComponentName?) =
            listener.disconnected(IllegalStateException("User service binding died"))
        override fun onNullBinding(name: ComponentName?) =
            listener.disconnected(IllegalStateException("Empty user service binding"))
    }

    private class BinderEndpoint(val binder: IBinder) : ShizukuTransport.Endpoint {
        private val service = IPrivilegedService.Stub.asInterface(binder)
        override val isAlive get() = binder.isBinderAlive
        override fun execute(operation: String, argument: Int) = service.execute(operation, argument)
        override fun linkToDeath(onDeath: () -> Unit): (() -> Unit)? {
            val recipient = IBinder.DeathRecipient { onDeath() }
            try {
                binder.linkToDeath(recipient, 0)
            } catch (_: RemoteException) {
                return null
            }
            return { binder.unlinkToDeath(recipient, 0) }
        }
    }
}
