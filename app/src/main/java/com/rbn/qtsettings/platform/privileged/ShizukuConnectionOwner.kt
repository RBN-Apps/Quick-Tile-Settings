package com.rbn.qtsettings.platform.privileged

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The Shizuku side as the connection owner sees it. Android-free, so the owner is testable on the
 * JVM. Every method except [server] may block on a Binder transaction; the owner only calls them on
 * its own bounded threads. Listener callbacks may arrive on any thread, repeatedly, and late.
 */
internal interface ShizukuTransport {
    /** Identity of the running Shizuku server, or null when none. A restarted server is a new identity. */
    fun server(): Any?

    /** Asks the server for the user service. The answer arrives through [listener]. */
    fun bind(listener: Listener): Binding

    interface Listener {
        fun connected(endpoint: Endpoint)
        fun disconnected(cause: Exception)
    }

    interface Binding {
        /** Lets the server authorize this client again; [SecurityException] when access was revoked. */
        fun reauthorize()
        /** Unbinds and stops the service process, which also ends calls stuck inside it. Idempotent. */
        fun destroy()
    }

    interface Endpoint {
        /** Local knowledge only; never a transaction, so it cannot hang on a stuck service. */
        val isAlive: Boolean
        fun execute(operation: String, argument: Int): Int
        /** Returns the unlink action, or null when the endpoint is already dead. */
        fun linkToDeath(onDeath: () -> Unit): (() -> Unit)?
    }
}

internal fun interface Cancellable { fun cancel() }

internal fun interface DeadlineTimer {
    fun schedule(delayMillis: Long, action: () -> Unit): Cancellable

    companion object {
        fun daemon(): DeadlineTimer {
            val executor = ScheduledThreadPoolExecutor(1, daemonThreads("privileged-deadline")).apply {
                removeOnCancelPolicy = true
                setKeepAliveTime(KEEP_ALIVE_SECONDS, TimeUnit.SECONDS)
                allowCoreThreadTimeOut(true)
            }
            return DeadlineTimer { delay, action ->
                val future = executor.schedule(action, delay, TimeUnit.MILLISECONDS)
                Cancellable { future.cancel(false) }
            }
        }
    }
}

/** Everything that is not a definite answer from the privileged side. */
internal open class ShizukuConnectionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** No Shizuku server is running. */
internal class ShizukuStoppedException : ShizukuConnectionException("Shizuku is not running")

/**
 * A deadline passed. [sent] tells whether the operation may have reached the privileged side: then
 * its effect is unknown, and it is never repeated automatically.
 */
internal class ShizukuTimeoutException(val sent: Boolean) :
    ShizukuConnectionException(if (sent) "Privileged call timed out" else "Privileged service did not answer in time")

/** Too many calls are still queued or stuck; refused without being sent. */
internal class ShizukuBusyException : ShizukuConnectionException("Too many privileged calls pending")

/**
 * Process-wide owner of the one Shizuku user-service connection that every privileged tile shares.
 *
 * - Cold starts are shared: concurrent callers wait for the same bind, and a caller's cancellation
 *   only ends its own wait, never the bind or another caller's call.
 * - A Binder call cannot be interrupted, so each one runs on a bounded worker pool and is guarded
 *   by a deadline that does not depend on the caller. When a sent call passes it, the service
 *   process is destroyed, which ends the stuck transaction and lets the next call bind afresh.
 * - Death of the service, its binding or the Shizuku server ends the session; callbacks from an
 *   ended session are ignored, so they can never touch its replacement.
 * - A sent call is never repeated: a write may have reached the system service already.
 * - Threads, queued calls and binds are bounded; idle threads exit.
 */
internal class ShizukuConnectionOwner(
    private val transport: ShizukuTransport,
    private val connectTimeoutMillis: Long = 10_000,
    private val callTimeoutMillis: Long = 15_000,
    private val maxPendingCalls: Int = 16,
    private val workers: Executor = daemonPool("privileged-call", threads = 4),
    // One thread, FIFO: a session's destroy always reaches the server before its successor's bind.
    private val control: Executor = daemonPool("privileged-control", threads = 1),
    private val timer: DeadlineTimer = DeadlineTimer.daemon(),
) {
    private val lock = Any()
    private var current: Session? = null
    private var pendingCalls = 0

    /** Runs one operation; throws [ShizukuConnectionException]s or the service's [SecurityException]. */
    suspend fun execute(operation: String, argument: Int): Int {
        val session = session()
        val endpoint = session.ready.await()
        return call(session, endpoint, operation, argument)
    }

    private fun session(): Session {
        val server = transport.server() ?: throw ShizukuStoppedException()
        val fresh = synchronized(lock) {
            val existing = current
            if (existing != null && existing.reusableFor(server)) return existing
            // Retire the old tag before making a replacement visible to a third caller.
            if (existing != null) invalidate(existing, ShizukuConnectionException("Shizuku server or service replaced"))
            Session(server).also { current = it }
        }
        fresh.start()
        return fresh
    }

    private suspend fun call(session: Session, endpoint: ShizukuTransport.Endpoint, operation: String, argument: Int): Int {
        synchronized(lock) {
            if (pendingCalls >= maxPendingCalls) throw ShizukuBusyException()
            pendingCalls++
        }
        val state = AtomicInteger(QUEUED)
        val result = CompletableDeferred<Int>()
        // Not tied to the caller: a call stuck after its caller left is still bounded and recovered.
        val deadline = timer.schedule(callTimeoutMillis) {
            if (state.compareAndSet(QUEUED, FINISHED)) {
                result.completeExceptionally(ShizukuTimeoutException(sent = false))
            } else if (state.compareAndSet(RUNNING, FINISHED)) {
                val timeout = ShizukuTimeoutException(sent = true)
                invalidate(session, timeout)
                result.completeExceptionally(timeout)
            }
        }
        try {
            workers.execute { runCall(session, endpoint, operation, argument, state, result, deadline) }
        } catch (_: RejectedExecutionException) {
            deadline.cancel()
            synchronized(lock) { pendingCalls-- }
            throw ShizukuBusyException()
        }
        try {
            return result.await()
        } catch (cancelled: CancellationException) {
            // Unsent calls are withdrawn. A running call finishes or meets its deadline on its own,
            // without disturbing the session other tiles use.
            if (state.compareAndSet(QUEUED, FINISHED)) deadline.cancel()
            throw cancelled
        }
    }

    private fun runCall(
        session: Session, endpoint: ShizukuTransport.Endpoint, operation: String, argument: Int,
        state: AtomicInteger, result: CompletableDeferred<Int>, deadline: Cancellable,
    ) {
        try {
            if (state.get() != QUEUED) return
            val closed: Boolean
            val binding: ShizukuTransport.Binding?
            synchronized(lock) { closed = session.closed; binding = session.binding }
            if (closed) {
                if (state.compareAndSet(QUEUED, FINISHED))
                    result.completeExceptionally(ShizukuConnectionException("Connection ended before the call was sent"))
                return
            }
            val value = try {
                // Shizuku caches grants on our side; this asks the server again.
                checkNotNull(binding).reauthorize()
                // Authorization can itself block. A cancelled or expired request must never
                // become a write when the server finally replies.
                if (!state.compareAndSet(QUEUED, RUNNING)) return
                if (synchronized(lock) { session.closed } || transport.server() !== session.server)
                    throw ShizukuConnectionException("Connection changed during authorization")
                endpoint.execute(operation, argument)
            } catch (failure: Exception) {
                if (state.getAndSet(FINISHED) != FINISHED) {
                    if (failure !is SecurityException)
                        invalidate(session, ShizukuConnectionException("Privileged call failed", failure))
                    result.completeExceptionally(failure)
                }
                return
            }
            if (state.compareAndSet(RUNNING, FINISHED)) {
                if (synchronized(lock) { session.closed } || transport.server() !== session.server)
                    result.completeExceptionally(ShizukuConnectionException("Connection ended during the call"))
                else result.complete(value)
            }
        } finally {
            deadline.cancel()
            synchronized(lock) { pendingCalls-- }
        }
    }

    /** Ends [session] once; later calls for it, and its late callbacks, do nothing. */
    private fun invalidate(session: Session, cause: Exception) {
        val binding: ShizukuTransport.Binding?
        val unlink: (() -> Unit)?
        val connectDeadline: Cancellable?
        synchronized(lock) {
            if (session.closed) return
            session.closed = true
            if (current === session) current = null
            binding = session.binding.also { session.binding = null }
            unlink = session.unlink.also { session.unlink = null }
            connectDeadline = session.connectDeadline
            // Queue teardown before another thread can enqueue a new bind for the same tag.
            binding?.let { destroy(it) }
        }
        connectDeadline?.cancel()
        unlink?.let { runCatching(it) }
        session.ready.completeExceptionally(cause)
    }

    private fun destroy(binding: ShizukuTransport.Binding) {
        try {
            control.execute { runCatching { binding.destroy() } }
        } catch (_: RejectedExecutionException) {
            // Never run blocking cleanup on the deadline or UI thread.
        }
    }

    // Mutable fields are guarded by the owner's lock.
    private inner class Session(val server: Any) {
        val ready = CompletableDeferred<ShizukuTransport.Endpoint>()
        var closed = false
        var binding: ShizukuTransport.Binding? = null
        var endpoint: ShizukuTransport.Endpoint? = null
        var unlink: (() -> Unit)? = null
        var connectDeadline: Cancellable? = null

        fun reusableFor(server: Any) = !closed && this.server === server && endpoint?.isAlive != false

        fun start() {
            val deadline = timer.schedule(connectTimeoutMillis) {
                invalidate(this, ShizukuTimeoutException(sent = false))
            }
            synchronized(lock) { connectDeadline = deadline }
            try {
                control.execute { bind() }
            } catch (_: RejectedExecutionException) {
                invalidate(this, ShizukuBusyException())
            }
        }

        private fun bind() {
            if (synchronized(lock) { closed }) return
            val bound = try {
                transport.bind(Listener())
            } catch (failure: Exception) {
                invalidate(this, if (failure is SecurityException) failure
                    else ShizukuConnectionException("Binding the privileged service failed", failure))
                return
            }
            val late = synchronized(lock) { closed.also { if (!it) binding = bound } }
            // Already on the control thread. Finish teardown before a queued replacement bind.
            if (late) runCatching { bound.destroy() } else publishIfReady()
        }

        // A callback can beat bind() returning. Only wake callers when they can reauthorize.
        private fun publishIfReady() {
            val connected = synchronized(lock) {
                if (closed || binding == null || unlink == null) return
                checkNotNull(endpoint)
            }
            connectDeadline?.cancel()
            ready.complete(connected)
        }

        private inner class Listener : ShizukuTransport.Listener {
            override fun connected(endpoint: ShizukuTransport.Endpoint) {
                val session = this@Session
                val accept = synchronized(lock) {
                    when {
                        closed || session.endpoint === endpoint -> return // stale or repeated
                        session.endpoint != null -> false // the service restarted under us
                        !endpoint.isAlive -> false
                        else -> { session.endpoint = endpoint; true }
                    }
                }
                if (!accept) {
                    invalidate(session, ShizukuConnectionException("Privileged service replaced or dead"))
                    return
                }
                val unlinkAction = endpoint.linkToDeath {
                    invalidate(session, ShizukuConnectionException("Privileged service died"))
                }
                if (unlinkAction == null) {
                    invalidate(session, ShizukuConnectionException("Privileged service died"))
                    return
                }
                val ended = synchronized(lock) { closed.also { if (!it) unlink = unlinkAction } }
                if (ended) {
                    runCatching(unlinkAction)
                    return
                }
                publishIfReady()
            }

            override fun disconnected(cause: Exception) =
                invalidate(this@Session, ShizukuConnectionException("Privileged service disconnected", cause))
        }
    }

    private companion object {
        const val QUEUED = 0
        const val RUNNING = 1
        const val FINISHED = 2
    }
}

private const val KEEP_ALIVE_SECONDS = 15L

private fun daemonThreads(name: String): ThreadFactory {
    val count = AtomicInteger()
    return ThreadFactory { task -> Thread(task, "$name-${count.incrementAndGet()}").apply { isDaemon = true } }
}

private fun daemonPool(name: String, threads: Int): Executor =
    ThreadPoolExecutor(threads, threads, KEEP_ALIVE_SECONDS, TimeUnit.SECONDS, LinkedBlockingQueue(16), daemonThreads(name))
        .apply { allowCoreThreadTimeOut(true) }
