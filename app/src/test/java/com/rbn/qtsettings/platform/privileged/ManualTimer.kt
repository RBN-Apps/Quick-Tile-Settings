package com.rbn.qtsettings.platform.privileged

import java.util.concurrent.CopyOnWriteArrayList

/** Deadlines fire only when a test fires them, so no assertion depends on timing. */
internal class ManualTimer : DeadlineTimer {
    private inner class Entry(val delay: Long, val action: () -> Unit) : Cancellable {
        @Volatile var done = false
        override fun cancel() { done = true }
    }
    private val entries = CopyOnWriteArrayList<Entry>()

    override fun schedule(delayMillis: Long, action: () -> Unit): Cancellable =
        Entry(delayMillis, action).also { entries += it }

    fun fire(delay: Long) = entries.filter { it.delay == delay && !it.done }.forEach {
        it.done = true
        it.action()
    }
    /** Deadlines that a timer thread has already begun to run: cancelling no longer stops them. */
    fun begun(delay: Long): List<() -> Unit> = entries.filter { it.delay == delay && !it.done }.map { it.action }
    fun pending(delay: Long) = entries.count { it.delay == delay && !it.done }
}
