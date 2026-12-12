package com.rbn.qtsettings.platform.privileged

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The shared Shizuku connection, with Shizuku replaced by a fake. Deadlines fire only when a test
 * fires them, and a "stuck Binder call" is a worker thread that ignores interrupts until its
 * service process is destroyed, so no assertion depends on timing.
 */
class ShizukuConnectionOwnerTest {
    private val transport = FakeTransport()
    private val timer = ManualTimer()
    private val threads: ExecutorService = Executors.newCachedThreadPool()

    @After fun stopThreads() {
        threads.shutdownNow()
    }

    private fun owner(workers: Executor = DIRECT, maxPendingCalls: Int = 16) = ShizukuConnectionOwner(
        transport, CONNECT_TIMEOUT, CALL_TIMEOUT, maxPendingCalls, workers, control = DIRECT, timer = timer,
    )

    /** Connects the first call's session so later calls find it warm. */
    private suspend fun ShizukuConnectionOwner.warm(endpoint: FakeEndpoint) = coroutineScope {
        val warmUp = async(start = CoroutineStart.UNDISPATCHED) { execute("warm_up", 0) }
        transport.bindings.last().connect(endpoint)
        assertEquals(0, warmUp.await())
    }

    @Test(timeout = 10_000)
    fun distinctTilesStartingCold_shareOneBind_andBothRun() = test {
        val owner = owner()
        val wifi = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("wifi_tile", 1) }
        val radio = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("radio_tile", 2) }
        assertEquals(1, transport.bindings.size)

        val endpoint = FakeEndpoint()
        transport.bindings[0].connect(endpoint)

        assertEquals(1, wifi.await())
        assertEquals(2, radio.await())
        assertEquals(setOf("wifi_tile", "radio_tile"), endpoint.calls.toSet())
        assertEquals(2, endpoint.calls.size)
        assertEquals(3, owner.execute("third_tile", 3))
        assertEquals(1, transport.bindings.size)
    }

    @Test(timeout = 10_000)
    fun manyTilesRacingOnRealThreads_neverBindTwice() = test {
        val owner = owner(workers = threads)
        val connector = threads.submit(Runnable {
            while (transport.bindings.isEmpty()) Thread.yield()
            transport.bindings[0].connect(FakeEndpoint())
        })
        val results = (1..8).map { tile ->
            async(Dispatchers.Default) { owner.execute("tile_$tile", tile) }
        }.awaitAll()
        connector.get()

        assertEquals((1..8).toList(), results)
        assertEquals(1, transport.bindings.size)
        assertFalse(transport.bindings[0].destroyed)
    }

    @Test(timeout = 10_000)
    fun cancellingOneTileWhileConnecting_keepsTheSharedBindForTheOther() = test {
        val owner = owner()
        val cancelled = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("cancelled_tile", 1) }
        val other = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("other_tile", 2) }

        cancelled.cancel()
        cancelled.join()
        val endpoint = FakeEndpoint()
        transport.bindings[0].connect(endpoint)

        assertEquals(2, other.await())
        assertEquals(listOf("other_tile"), endpoint.calls)
        assertFalse(transport.bindings[0].destroyed)
    }

    @Test(timeout = 10_000)
    fun cancellingATileDuringItsCall_leavesTheSessionToOtherTiles() = test {
        val owner = owner(workers = threads)
        val endpoint = FakeEndpoint()
        owner.warm(endpoint)
        val (started, release) = endpoint.block("slow_tile")

        val slow = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("slow_tile", 1) }
        started.await()
        slow.cancel()
        slow.join()

        assertEquals(2, owner.execute("other_tile", 2))
        assertFalse(transport.bindings[0].destroyed)
        assertEquals(1, transport.bindings.size)
        release.countDown()
    }

    @Test(timeout = 10_000)
    fun stuckBinderCall_endsAtItsDeadline_destroysTheService_andIsNotReplayed() = test {
        val owner = owner(workers = threads)
        val stuck = FakeEndpoint()
        owner.warm(stuck)
        val (started, _) = stuck.block("write_tile")

        val write = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("write_tile", 1) }
        started.await()
        timer.fire(CALL_TIMEOUT)

        val timeout = failure<ShizukuTimeoutException> { write.await() }
        assertTrue(timeout.sent)
        assertTrue(transport.bindings[0].destroyed)
        assertTrue("Destroying the service frees the stuck worker", stuck.returned.await(5, TimeUnit.SECONDS))

        val next = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("read_tile", 5) }
        assertEquals(2, transport.bindings.size)
        val fresh = FakeEndpoint()
        transport.bindings[1].connect(fresh)
        assertEquals(5, next.await())
        assertEquals(listOf("warm_up", "write_tile"), stuck.calls)
        assertEquals(listOf("read_tile"), fresh.calls)
    }

    @Test(timeout = 10_000)
    fun stuckCallWhoseCallerLeft_isStillEndedByItsDeadline() = test {
        val owner = owner(workers = threads)
        val stuck = FakeEndpoint()
        owner.warm(stuck)
        val (started, _) = stuck.block("abandoned_tile")

        val abandoned = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("abandoned_tile", 1) }
        started.await()
        abandoned.cancel()
        abandoned.join()
        assertFalse(transport.bindings[0].destroyed)

        timer.fire(CALL_TIMEOUT)
        assertTrue(transport.bindings[0].destroyed)
        assertTrue(stuck.returned.await(5, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun callStillQueuedAtItsDeadline_failsUnsent_andKeepsTheSession() = test {
        val workers = ManualExecutor()
        val owner = owner(workers = workers)
        val endpoint = FakeEndpoint()
        val warmUp = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("warm_up", 0) }
        transport.bindings[0].connect(endpoint)
        yieldUntil { workers.size == 1 }
        workers.runAll()
        warmUp.await()

        val queued = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("queued_tile", 1) }
        timer.fire(CALL_TIMEOUT)
        assertFalse(failure<ShizukuTimeoutException> { queued.await() }.sent)
        workers.runAll()

        assertEquals(listOf("warm_up"), endpoint.calls)
        assertFalse(transport.bindings[0].destroyed)
    }

    @Test(timeout = 10_000)
    fun deadlineDuringAuthorization_neverSendsALateWrite() = test {
        val owner = owner(workers = threads)
        val endpoint = FakeEndpoint()
        owner.warm(endpoint)
        val checking = CountDownLatch(1)
        val resume = CountDownLatch(1)
        transport.bindings.single().onCheck = {
            checking.countDown()
            resume.await()
        }
        val write = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("write", 1) }
        try {
            checking.await()
            timer.fire(CALL_TIMEOUT)
            assertFalse(failure<ShizukuTimeoutException> { write.await() }.sent)
        } finally {
            resume.countDown()
        }
        threads.shutdown()
        assertTrue(threads.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(listOf("warm_up"), endpoint.calls)
    }

    @Test(timeout = 10_000)
    fun cancelledQueuedCall_isWithdrawnAndNeverSent() = test {
        val workers = ManualExecutor()
        val owner = owner(workers = workers)
        val endpoint = FakeEndpoint()
        val queued = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("queued_tile", 1) }
        transport.bindings[0].connect(endpoint)
        yieldUntil { workers.size == 1 }

        queued.cancel()
        queued.join()
        workers.runAll()

        assertTrue(endpoint.calls.isEmpty())
        assertEquals(0, timer.pending(CALL_TIMEOUT))
    }

    @Test(timeout = 10_000)
    fun connectDeadline_failsEveryWaitingTile_andALateConnectIsIgnored() = test {
        val owner = owner()
        val first = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("first_tile", 1) }
        val second = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("second_tile", 2) }

        timer.fire(CONNECT_TIMEOUT)
        assertFalse(failure<ShizukuTimeoutException> { first.await() }.sent)
        assertFalse(failure<ShizukuTimeoutException> { second.await() }.sent)
        assertTrue(transport.bindings[0].destroyed)

        val late = FakeEndpoint()
        transport.bindings[0].connect(late)
        val retry = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("retry_tile", 3) }
        assertEquals(2, transport.bindings.size)
        transport.bindings[1].connect(FakeEndpoint())
        assertEquals(3, retry.await())
        assertTrue(late.calls.isEmpty())
    }

    @Test(timeout = 10_000)
    fun staleCallbacksOfAnEndedSession_neverTouchItsReplacement() = test {
        val owner = owner()
        val dead = FakeEndpoint()
        owner.warm(dead)
        dead.kill()
        assertTrue(transport.bindings[0].destroyed)

        val replacement = FakeEndpoint()
        owner.warm(replacement)
        transport.bindings[0].listener.disconnected(IllegalStateException("late"))
        transport.bindings[0].listener.connected(FakeEndpoint())
        dead.kill()
        timer.fire(CONNECT_TIMEOUT)

        assertEquals(7, owner.execute("after_stale", 7))
        assertEquals(2, transport.bindings.size)
        assertFalse(transport.bindings[1].destroyed)
        assertEquals(listOf("warm_up", "after_stale"), replacement.calls)
    }

    @Test(timeout = 10_000)
    fun restartedShizukuServer_replacesTheSession() = test {
        val owner = owner()
        owner.warm(FakeEndpoint())
        transport.server = Any()

        val call = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("tile", 4) }
        assertTrue(transport.bindings[0].destroyed)
        transport.bindings[1].connect(FakeEndpoint())
        assertEquals(4, call.await())
    }

    @Test(timeout = 10_000)
    fun stoppedShizuku_failsWithoutBinding() = test {
        transport.server = null
        failure<ShizukuStoppedException> { owner().execute("tile", 1) }
        assertTrue(transport.bindings.isEmpty())
    }

    @Test(timeout = 10_000)
    fun failedCall_isReportedOnce_endsTheSession_andIsNotReplayed() = test {
        val owner = owner()
        val broken = FakeEndpoint()
        owner.warm(broken)
        broken.failure = IllegalStateException("transaction failed")

        failure<IllegalStateException> { owner.execute("write_tile", 1) }
        assertEquals(listOf("warm_up", "write_tile"), broken.calls)
        assertTrue(transport.bindings[0].destroyed)

        val next = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("next_tile", 2) }
        transport.bindings[1].connect(FakeEndpoint())
        assertEquals(2, next.await())
        assertEquals(listOf("warm_up", "write_tile"), broken.calls)
    }

    @Test(timeout = 10_000)
    fun revokedShizukuPermission_failsUnsent_withoutEndingTheSession() = test {
        val owner = owner()
        val endpoint = FakeEndpoint()
        owner.warm(endpoint)
        transport.bindings[0].reauthorizeFailure = SecurityException("revoked")

        failure<SecurityException> { owner.execute("tile", 1) }
        assertEquals(listOf("warm_up"), endpoint.calls)
        assertFalse(transport.bindings[0].destroyed)
    }

    @Test(timeout = 10_000)
    fun repeatedConnectWithTheSameService_isIgnored_butAnotherServiceEndsTheSession() = test {
        val owner = owner()
        val endpoint = FakeEndpoint()
        owner.warm(endpoint)

        transport.bindings[0].connect(endpoint)
        assertFalse(transport.bindings[0].destroyed)
        transport.bindings[0].connect(FakeEndpoint())
        assertTrue(transport.bindings[0].destroyed)
    }

    @Test(timeout = 10_000)
    fun pendingCallsAreBounded() = test {
        val workers = ManualExecutor()
        val owner = owner(workers = workers, maxPendingCalls = 2)
        val first = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("first", 1) }
        transport.bindings[0].connect(FakeEndpoint())
        val second = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("second", 2) }
        yieldUntil { workers.size == 2 }

        failure<ShizukuBusyException> { owner.execute("third", 3) }
        workers.runAll()
        assertEquals(1, first.await())
        assertEquals(2, second.await())
        val third = async(start = CoroutineStart.UNDISPATCHED) { owner.execute("third", 3) }
        workers.runAll()
        assertEquals(3, third.await())
    }

    private suspend inline fun <reified T : Throwable> failure(block: () -> Unit): T {
        try {
            block()
        } catch (expected: Throwable) {
            if (expected is T) return expected
            throw AssertionError("Expected ${T::class.simpleName}, got $expected", expected)
        }
        fail("Expected ${T::class.simpleName}")
        throw AssertionError()
    }

    private suspend fun yieldUntil(condition: () -> Boolean) {
        while (!condition()) yield()
    }

    /** A failing call must fail only its own assertion, not the whole test scope. */
    private fun test(body: suspend CoroutineScope.() -> Unit) = runBlocking { supervisorScope(body) }

    private class FakeTransport : ShizukuTransport {
        @Volatile var server: Any? = Any()
        val bindings = CopyOnWriteArrayList<FakeBinding>()
        override fun server() = server
        override fun bind(listener: ShizukuTransport.Listener) = FakeBinding(listener).also { bindings += it }
    }

    private class FakeBinding(val listener: ShizukuTransport.Listener) : ShizukuTransport.Binding {
        @Volatile var destroyed = false
        @Volatile var reauthorizeFailure: Exception? = null
        private val endpoints = CopyOnWriteArrayList<FakeEndpoint>()

        fun connect(endpoint: FakeEndpoint) {
            endpoints += endpoint
            listener.connected(endpoint)
        }
        @Volatile var onCheck: () -> Unit = {}
        override fun reauthorize() { onCheck(); reauthorizeFailure?.let { throw it } }
        /** Like Shizuku's unbind with remove: the service process ends. */
        override fun destroy() {
            destroyed = true
            endpoints.forEach { it.kill() }
        }
    }

    private class FakeEndpoint : ShizukuTransport.Endpoint {
        @Volatile override var isAlive = true
        @Volatile var failure: Exception? = null
        val calls = CopyOnWriteArrayList<String>()
        val returned = CountDownLatch(1)
        private val started = ConcurrentHashMap<String, CountDownLatch>()
        private val gates = ConcurrentHashMap<String, CountDownLatch>()
        @Volatile private var onDeath: (() -> Unit)? = null

        /** Makes calls of [operation] hang, ignoring interrupts, like a synchronous Binder transaction. */
        fun block(operation: String) =
            CountDownLatch(1).also { started[operation] = it } to CountDownLatch(1).also { gates[operation] = it }

        fun kill() {
            isAlive = false
            gates.values.forEach { it.countDown() }
            onDeath?.invoke()
        }

        override fun execute(operation: String, argument: Int): Int {
            calls += operation
            started[operation]?.countDown()
            gates[operation]?.let { gate ->
                while (true) {
                    try { gate.await(); break } catch (_: InterruptedException) {}
                }
                returned.countDown()
            }
            check(isAlive) { "DeadObject" }
            failure?.let { throw it }
            return argument
        }

        override fun linkToDeath(onDeath: () -> Unit): (() -> Unit)? {
            if (!isAlive) return null
            this.onDeath = onDeath
            return { this.onDeath = null }
        }
    }

    private class ManualExecutor : Executor {
        private val queue = CopyOnWriteArrayList<Runnable>()
        val size get() = queue.size
        override fun execute(command: Runnable) { queue += command }
        fun runAll() {
            while (queue.isNotEmpty()) queue.removeAt(0).run()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT = 1_000L
        const val CALL_TIMEOUT = 2_000L
        val DIRECT = Executor { it.run() }
    }
}
