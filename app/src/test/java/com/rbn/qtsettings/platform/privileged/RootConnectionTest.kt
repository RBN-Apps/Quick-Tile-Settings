package com.rbn.qtsettings.platform.privileged

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.io.PrintStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The root helper connection, with `su` replaced by a shell script on real pipes, so process and
 * stream behaviour are the real ones. Deadlines fire only when a test fires them.
 */
class RootConnectionTest {
    private val timer = ManualTimer()
    private val helpers = CopyOnWriteArrayList<Process>()

    @Before fun requireShell() = assumeTrue(File(SHELL).canExecute())

    @After fun endHelpers() {
        helpers.forEach { it.destroyForcibly() }
    }

    private fun connection(script: String) = RootConnection(
        launch = { startRootHelper(SHELL, "-c", script).also { helpers += it } },
        callTimeoutMillis = CALL_TIMEOUT, idleTimeoutMillis = IDLE_TIMEOUT, timer = timer,
    )

    private fun assertEnded(helper: Process) =
        assertTrue("The helper must not outlive its session", helper.waitFor(5, TimeUnit.SECONDS))

    private suspend fun awaitDeadline(delay: Long) {
        while (timer.pending(delay) == 0) delay(1)
    }

    @Test(timeout = 10_000)
    fun oneHelperAnswersEveryRequest_inOrder() = runBlocking {
        val connection = connection(ANSWERING)
        assertEquals(listOf(1, 0, 7), listOf(1, 0, 7).map { connection.execute("some_tile", it) })
        assertEquals("Each start costs a su grant and a VM start", 1, helpers.size)
        assertTrue(helpers[0].isAlive)
        assertEquals("One idle deadline, moved by every request", 1, timer.pending(IDLE_TIMEOUT))
    }

    @Test(timeout = 10_000)
    fun diagnosticsAroundAnAnswerAreSkipped() = runBlocking {
        val connection = connection("""
            read operation argument
            echo "WARNING: linker: something about $PREFIX${'$'}{argument}9"
            head -c 100000 /dev/zero | tr '\0' x; echo "$PREFIX-3"
            echo "$PREFIX${'$'}argument"
            $ANSWERING
        """.trimIndent())
        assertEquals(4, connection.execute("some_tile", 4))
        assertEquals(5, connection.execute("some_tile", 5))
    }

    @Test(timeout = 10_000)
    fun errorOutputNeverReachesTheAnswers_evenWithoutALineEnd() = runBlocking {
        val connection = connection("""
            read operation argument
            printf 'WARNING: linker: no line end' >&2
            echo "$PREFIX${'$'}argument"
            $ANSWERING
        """.trimIndent())
        assertEquals(4, connection.execute("some_tile", 4))
        assertEquals(5, connection.execute("some_tile", 5))
    }

    @Test(timeout = 10_000)
    fun refusedSu_isDenied_andTheNextRequestAsksAgain() = runBlocking {
        val connection = connection("echo 'Permission denied'; exit 1")
        assertEquals(PrivilegedServer.DENIED, connection.execute("some_tile", 1))
        assertEquals(PrivilegedServer.DENIED, connection.execute("some_tile", 1))
        assertEquals(2, helpers.size)
        assertEquals("Nothing is left running to be ended later", 0, timer.pending(IDLE_TIMEOUT))
    }

    @Test(timeout = 10_000)
    fun helperEndingWithoutAnAnswer_isAFailure_notADenial() = runBlocking {
        assertEquals(PrivilegedServer.FAILED, connection("exit 0").execute("some_tile", 1))
    }

    @Test(timeout = 10_000)
    fun unparsableAnswer_isAFailure() = runBlocking {
        assertEquals(PrivilegedServer.FAILED, connection("read line; echo '${PREFIX}yes'; read line").execute("some_tile", 1))
    }

    @Test(timeout = 10_000)
    fun helperThatDiedWhileUnused_isReplacedBeforeTheRequestIsSent() = runBlocking {
        val connection = connection("""read operation argument; echo "$PREFIX${'$'}argument"""")
        assertEquals(1, connection.execute("some_tile", 1))
        assertEnded(helpers[0])
        assertEquals(2, connection.execute("some_tile", 2))
        assertEquals(2, helpers.size)
    }

    @Test(timeout = 10_000)
    fun helperDyingDuringARequest_failsIt_withoutRepeatingIt() = runBlocking {
        val connection = connection("""
            read operation argument; echo "$PREFIX${'$'}argument"
            read operation argument; exit 3
        """.trimIndent())
        assertEquals(1, connection.execute("some_tile", 1))
        // It had root a moment ago, so this is a lost helper and not a refusal.
        assertEquals(PrivilegedServer.FAILED, connection.execute("some_tile", 2))
        assertEquals("A sent request is never sent again", 1, helpers.size)
        assertEquals(1, connection.execute("some_tile", 1))
        assertEquals(2, helpers.size)
    }

    @Test(timeout = 10_000)
    fun missedDeadline_endsTheHelper_andTheNextRequestStartsAnother() = runBlocking {
        val connection = connection(STUCK_ON_SLOW_TILE)
        val slow = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { connection.execute("slow_tile", 1) }.exceptionOrNull()
        }
        awaitDeadline(CALL_TIMEOUT)
        timer.fire(CALL_TIMEOUT)

        assertTrue(slow.await() is RootTimeoutException)
        assertEnded(helpers[0])
        assertEquals(2, connection.execute("some_tile", 2))
        assertEquals(2, helpers.size)
        assertEquals("An answered request leaves no deadline behind", 0, timer.pending(CALL_TIMEOUT))
    }

    @Test(timeout = 10_000)
    fun cancelledCaller_endsTheHelper_soItsAnswerCannotReachTheNextRequest() = runBlocking {
        val connection = connection(STUCK_ON_SLOW_TILE)
        val slow = async(start = CoroutineStart.UNDISPATCHED) { connection.execute("slow_tile", 1) }
        awaitDeadline(CALL_TIMEOUT)
        slow.cancelAndJoin()

        assertEnded(helpers[0])
        assertEquals(2, connection.execute("some_tile", 2))
        assertEquals(2, helpers.size)
    }

    @Test(timeout = 10_000)
    fun unusedHelperIsEnded_andTheNextRequestStartsAnother() = runBlocking {
        val connection = connection(ANSWERING)
        assertEquals(1, connection.execute("some_tile", 1))
        timer.fire(IDLE_TIMEOUT)

        assertEnded(helpers[0])
        assertEquals(2, connection.execute("some_tile", 2))
        assertEquals(2, helpers.size)
        assertTrue(helpers[1].isAlive)
    }

    @Test(timeout = 10_000)
    fun callerCancelledWhileTheHelperStarts_leavesNoHelperBehind() = runBlocking {
        val starting = CountDownLatch(1)
        val mayStart = CountDownLatch(1)
        val connection = RootConnection(
            launch = {
                starting.countDown()
                mayStart.await()
                startRootHelper(SHELL, "-c", ANSWERING).also { helpers += it }
            },
            callTimeoutMillis = CALL_TIMEOUT, idleTimeoutMillis = IDLE_TIMEOUT, timer = timer,
        )
        val leaving = async(start = CoroutineStart.UNDISPATCHED) { connection.execute("some_tile", 1) }
        starting.await()
        leaving.cancel()
        mayStart.countDown()
        leaving.join()

        assertEquals(1, helpers.size)
        assertEnded(helpers[0])
        assertEquals(2, connection.execute("some_tile", 2))
    }

    @Test(timeout = 10_000)
    fun idleDeadlineThatAlreadyBeganToRun_doesNotEndAHelperUsedSince() = runBlocking {
        val connection = connection(ANSWERING)
        assertEquals(1, connection.execute("some_tile", 1))
        val begun = timer.begun(IDLE_TIMEOUT)
        assertEquals(2, connection.execute("some_tile", 2))
        begun.forEach { it() }

        assertEquals(3, connection.execute("some_tile", 3))
        assertEquals("The helper was used a moment ago", 1, helpers.size)
    }

    @Test(timeout = 10_000)
    fun freshRequest_endsTheOpenHelper_andAsksSuAgain() = runBlocking {
        val connection = connection(ANSWERING)
        assertEquals(1, connection.execute("some_tile", 1))
        assertEquals(2, connection.execute("some_tile", 2, fresh = true))

        assertEnded(helpers[0])
        assertEquals(3, connection.execute("some_tile", 3))
        assertEquals("The helper started for the check serves what follows", 2, helpers.size)
    }

    @Test(timeout = 10_000)
    fun missingSu_reachesTheCaller_andIsTriedAgainNextTime() = runBlocking {
        var starts = 0
        val connection = RootConnection(launch = { starts++; throw IOException("su: not found") }, timer = timer)
        repeat(2) {
            try {
                connection.execute("some_tile", 1)
                fail("A missing su is no answer")
            } catch (_: IOException) {
            }
        }
        assertEquals(2, starts)
    }

    /** Both real ends of the protocol, without Android: the helper loop runs on a thread. */
    @Test(timeout = 10_000)
    fun connectionAndHelperSpeakTheSameProtocol_andClosingTheInputEndsTheHelper() = runBlocking {
        val helper = InProcessHelper()
        val connection = RootConnection(launch = { helper }, CALL_TIMEOUT, IDLE_TIMEOUT, timer)
        // The allow list answers for an operation it does not know, twice through one helper.
        repeat(2) { assertEquals(PrivilegedServer.UNSUPPORTED, connection.execute("unknown_tile", 1)) }
        assertFalse(helper.ended)

        timer.fire(IDLE_TIMEOUT)
        helper.waitFor()
        assertTrue(helper.ended)
    }

    /** Stands in for `su`: ending it does not end the helper, only closing its input does. */
    private class InProcessHelper : Process() {
        private val requests = PipedOutputStream()
        private val answers = PipedInputStream()
        private val exited = CountDownLatch(1)
        val ended get() = exited.count == 0L

        init {
            val input = PipedInputStream(requests)
            val output = PipedOutputStream(answers)
            thread(isDaemon = true) {
                output.use { PrivilegedServer.serve(input, PrintStream(it, true)) }
                exited.countDown()
            }
        }

        override fun getOutputStream() = requests
        override fun getInputStream() = answers
        override fun getErrorStream() = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int {
            exited.await()
            return 0
        }
        override fun exitValue() = if (ended) 0 else throw IllegalThreadStateException()
        override fun destroy() {}
    }

    private companion object {
        const val SHELL = "/bin/sh"
        const val CALL_TIMEOUT = 2_000L
        const val IDLE_TIMEOUT = 9_000L
        const val PREFIX = PrivilegedServer.OUTPUT_PREFIX
        const val ANSWERING = """while read operation argument; do echo "$PREFIX${'$'}argument"; done"""
        /** Reads every request, but never answers the slow tile's. */
        const val STUCK_ON_SLOW_TILE =
            """while read operation argument; do [ "${'$'}operation" = slow_tile ] || echo "$PREFIX${'$'}argument"; done"""
    }
}
