package com.rbn.qtsettings.platform.privileged

import android.content.Context
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Only this adapter knows how to acquire root or shell identity. No one-time permission grant.
 * Every privileged tile shares the process-wide Shizuku connection owner, whichever runner it uses,
 * and this runner's root helper.
 */
class AndroidPrivilegedRunner internal constructor(
    context: Context,
    private val shizukuConnection: ShizukuConnectionOwner,
) : PrivilegedRunner {
    constructor(context: Context) : this(context, ShizukuConnections.shared(context))

    private val context = context.applicationContext
    private val rootConnection = RootConnection(launch = {
        // The helper replaces the shell, so closing its input ends everything that su started.
        val command = "CLASSPATH=${shellQuote(this.context.applicationInfo.sourceDir)} exec /system/bin/app_process " +
            "/system/bin --nice-name=$ROOT_PROCESS_NAME ${PrivilegedServer::class.java.name}"
        startRootHelper("su", "-c", command)
    })

    override suspend fun run(method: PrivilegedMethod, operation: String, argument: Int): PrivilegedResult {
        // The root path sends both values as one line of text; keep them inert.
        require(OPERATION_ID.matches(operation)) { "Invalid operation id" }
        return try {
            if (method == PrivilegedMethod.Shizuku) {
                if (!awaitShizukuBinder()) return failure(PrivilegedFailure.ShizukuStopped)
            }
            val code = when (method) {
                // Never retried here: a sent write may already have reached the system service.
                PrivilegedMethod.Shizuku -> shizukuConnection.execute(operation, argument)
                // A helper that is still open keeps the root it was given. A check of access asks
                // su again, so it also notices root that was taken away since.
                PrivilegedMethod.Root ->
                    rootConnection.execute(operation, argument, fresh = operation == PrivilegedServer.ACCESS_PROBE)
            }
            when {
                code >= 0 -> PrivilegedResult.Success(code)
                code == PrivilegedServer.UNSUPPORTED -> failure(PrivilegedFailure.Unsupported)
                code == PrivilegedServer.DENIED -> failure(denied(method))
                code == PrivilegedServer.NOT_APPLIED -> failure(PrivilegedFailure.VerificationFailed)
                else -> failure(PrivilegedFailure.ConnectionFailed)
            }
        } catch (_: RootTimeoutException) {
            failure(PrivilegedFailure.TimedOut)
        } catch (_: ShizukuTimeoutException) {
            failure(PrivilegedFailure.TimedOut)
        } catch (_: ShizukuBusyException) {
            failure(PrivilegedFailure.TimedOut)
        } catch (_: ShizukuStoppedException) {
            failure(PrivilegedFailure.ShizukuStopped)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SecurityException) {
            failure(denied(method))
        } catch (_: Exception) {
            failure(if (method == PrivilegedMethod.Root) PrivilegedFailure.RootDenied
                else PrivilegedFailure.ConnectionFailed)
        }
    }

    /**
     * A process started by a shortcut or tile asks for Shizuku's binder only as it starts, and the
     * answer arrives a moment later. Give it that moment before calling Shizuku stopped.
     */
    private suspend fun awaitShizukuBinder(): Boolean = withContext(Dispatchers.Main.immediate) {
        if (Shizuku.getBinder()?.isBinderAlive == true) return@withContext true
        val received = CompletableDeferred<Unit>()
        val listener = Shizuku.OnBinderReceivedListener { received.complete(Unit) }
        Shizuku.addBinderReceivedListenerSticky(listener)
        try {
            withTimeoutOrNull(1_500) { received.await() }
        } finally {
            Shizuku.removeBinderReceivedListener(listener)
        }
        Shizuku.getBinder()?.isBinderAlive == true
    }

    private fun shellQuote(value: String) = "'" + value.replace("'", "'\\''") + "'"
    private fun denied(method: PrivilegedMethod) =
        if (method == PrivilegedMethod.Root) PrivilegedFailure.RootDenied else PrivilegedFailure.ShizukuPermission
    private fun failure(reason: PrivilegedFailure) = PrivilegedResult.Failure(reason)

    private companion object {
        val OPERATION_ID = Regex("[a-z_]+")
        const val ROOT_PROCESS_NAME = "qt_settings_root"
    }
}
