package com.rbn.qtsettings.platform.privileged

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A deadline passed. The request may have reached the helper, so its effect is unknown. */
internal class RootTimeoutException : Exception("Root helper did not answer in time")

/**
 * Starts the command whose output is the helper's answers. Its error output is discarded: nobody
 * reads it, and mixed into the answers, a message without a line end would swallow the next answer.
 */
internal fun startRootHelper(vararg command: String): Process =
    ProcessBuilder(*command).redirectError(ProcessBuilder.Redirect.to(File("/dev/null"))).start()

/**
 * Owner of the one root helper process that every privileged tile shares.
 *
 * Starting the helper costs a `su` grant, which root managers announce to the user, and about a
 * second to start its VM. A request to a running helper takes milliseconds. So the helper stays
 * after a request and serves the following ones, and is ended after [idleTimeoutMillis] without a
 * request, so no root process outlives its use by long.
 *
 * - Requests run one at a time and are answered in order.
 * - Anything but an answer ends the helper: a missed deadline, a cancelled caller, a dead process.
 *   A late answer can therefore never be taken for the next request's.
 * - A sent request is never repeated: a write may have reached the system service already.
 * - The helper exits when its input closes. That also covers the death of this process, whose
 *   signals cannot reach a root process.
 */
internal class RootConnection(
    private val launch: () -> Process,
    private val callTimeoutMillis: Long = 20_000,
    private val idleTimeoutMillis: Long = 60_000,
    private val timer: DeadlineTimer = DeadlineTimer.daemon(),
) {
    private val gate = Mutex()
    // All guarded by the gate.
    private var session: Session? = null
    private var idle: Cancellable? = null
    private var requests = 0L

    /**
     * Runs one operation; throws [RootTimeoutException], or [IOException] when `su` cannot start.
     * [fresh] asks `su` again instead of using a helper that was granted root earlier.
     */
    suspend fun execute(operation: String, argument: Int, fresh: Boolean = false): Int = gate.withLock {
        idle?.cancel()
        val request = ++requests
        val active = session?.takeIf { it.alive && !fresh } ?: start()
        val deadline = timer.schedule(callTimeoutMillis) { active.expire() }
        try {
            val answer = active.call(operation, argument)
            if (active.alive) idle = timer.schedule(idleTimeoutMillis) { retire(active, request) } else drop(active)
            answer
        } catch (failure: Throwable) {
            // A cancelled caller too: its answer would otherwise arrive during the next request.
            drop(active)
            throw failure
        } finally {
            deadline.cancel()
        }
    }

    private suspend fun start(): Session {
        session?.close()
        session = null
        // A helper started for a caller that just left would never be closed. Switching threads
        // drops the result for a cancelled caller, so the block around the switch has to be the
        // one that cannot be cancelled. The next step of the request then notices and ends it.
        return withContext(NonCancellable) { withContext(Dispatchers.IO) { Session(launch()) } }.also { session = it }
    }

    private fun drop(ended: Session) {
        ended.close()
        if (session === ended) session = null
    }

    private fun retire(unused: Session, lastRequest: Long) {
        // A held gate means a request is running; it sets the next idle deadline itself.
        if (!gate.tryLock()) return
        try {
            // Cancelling cannot stop a deadline that already began to run, so it checks for itself
            // that no request came after the one it was set by.
            if (session === unused && requests == lastRequest) drop(unused)
        } finally {
            gate.unlock()
        }
    }

    private class Session(private val process: Process) {
        private val requests = process.outputStream
        private val answers = Channel<Int>(Channel.UNLIMITED)
        @Volatile private var ended = false
        @Volatile private var expired = false
        @Volatile private var answered = false

        init {
            // Reading a pipe cannot be interrupted or given a deadline, so no caller ever does it.
            Thread(::read, "privileged-root").apply { isDaemon = true }.start()
        }

        val alive get() = !ended && process.isAlive

        suspend fun call(operation: String, argument: Int): Int {
            try {
                withContext(Dispatchers.IO) {
                    requests.write("$operation $argument\n".toByteArray())
                    requests.flush()
                }
            } catch (_: IOException) {
                // The helper is already gone; the missing answer below tells why.
            }
            answers.receiveCatching().getOrNull()?.let {
                answered = true
                return it
            }
            if (expired) throw RootTimeoutException()
            // Ending without any answer is how `su` refuses. A helper that answered before had root.
            val refused = !answered && withContext(Dispatchers.IO) {
                process.waitFor(EXIT_WAIT_SECONDS, TimeUnit.SECONDS) && process.exitValue() != 0
            }
            return if (refused) PrivilegedServer.DENIED else PrivilegedServer.FAILED
        }

        fun expire() {
            expired = true
            close()
        }

        fun close() {
            ended = true
            // Closing its input is what ends the helper; destroying `su` only ends our side of it.
            runCatching { requests.close() }
            process.destroyForcibly()
            answers.close()
        }

        private fun read() {
            try {
                val reader = process.inputStream.bufferedReader()
                val line = StringBuilder()
                var tooLong = false
                while (true) {
                    val char = reader.read()
                    if (char < 0) break
                    when {
                        char == '\n'.code -> {
                            if (!tooLong) answer(line.toString())?.let(answers::trySend)
                            line.setLength(0)
                            tooLong = false
                        }
                        // Answers are tiny. VM and su diagnostics are skipped, never kept or shown.
                        line.length < MAX_LINE_LENGTH -> line.append(char.toChar())
                        else -> tooLong = true
                    }
                }
            } catch (_: IOException) {
                // Closed by us or broken: both end the session.
            } finally {
                ended = true
                answers.close()
            }
        }

        private fun answer(line: String): Int? {
            if (!line.startsWith(PrivilegedServer.OUTPUT_PREFIX)) return null
            return line.removePrefix(PrivilegedServer.OUTPUT_PREFIX).trim().toIntOrNull() ?: PrivilegedServer.FAILED
        }
    }

    private companion object {
        const val MAX_LINE_LENGTH = 64
        const val EXIT_WAIT_SECONDS = 1L
    }
}
