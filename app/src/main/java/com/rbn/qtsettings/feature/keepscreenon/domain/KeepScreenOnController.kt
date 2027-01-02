package com.rbn.qtsettings.feature.keepscreenon.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The running session. Kept in memory only: when the process dies, the screen lock goes with it. */
data class KeepScreenOnState(
    val active: KeepScreenOnDuration? = null,
    /** Clock time ([KeepScreenOnController]'s clock) at which a timed session ends; null otherwise. */
    val endsAt: Long? = null
) {
    val isActive: Boolean get() = active != null
    fun remainingMillis(now: Long): Long? = endsAt?.let { (it - now).coerceAtLeast(0) }
}

enum class KeepScreenOnResult { Started, Stopped, NoTimeouts, StartRefused }

interface KeepScreenOnSettingsSource {
    val state: StateFlow<KeepScreenOnSettings>
    fun read(): KeepScreenOnSettings
    fun write(settings: KeepScreenOnSettings)
}

/**
 * Holds the screen on outside this owner: a foreground service with a screen wake lock on Android.
 * The holder follows [KeepScreenOnController.state] and lets go by itself once the session ends.
 */
fun interface ScreenOnKeeper {
    /** Makes sure something holds the screen for [state]; false when Android refuses to start it. */
    fun hold(state: KeepScreenOnState): Boolean
}

/**
 * One process-wide session shared by the tile, the app page and the notification. The timer lives
 * here rather than in a tile or the service, so a closed panel or a recreated service keeps it.
 */
class KeepScreenOnController(
    private val settings: KeepScreenOnSettingsSource,
    private val keeper: ScreenOnKeeper,
    private val scope: CoroutineScope,
    /** A clock that keeps counting in deep sleep, so an expiry while the screen is off is not lost. */
    private val clock: () -> Long
) {
    private val mutableState = MutableStateFlow(KeepScreenOnState())
    val state: StateFlow<KeepScreenOnState> = mutableState.asStateFlow()
    private var timer: Job? = null

    /** A tile tap: the next timeout of the cycle, or off after the last one. */
    fun cycle(): KeepScreenOnResult {
        val cycle = settings.read().cycle
        if (cycle.isEmpty()) {
            stop()
            return KeepScreenOnResult.NoTimeouts
        }
        val next = nextKeepScreenOnDuration(state.value.active, cycle) ?: run {
            stop()
            return KeepScreenOnResult.Stopped
        }
        return start(next)
    }

    /** Starts [duration] from now, whether or not it is part of the cycle. */
    fun start(duration: KeepScreenOnDuration): KeepScreenOnResult {
        val next = KeepScreenOnState(duration, duration.millis?.let { clock() + it })
        val previous = mutableState.value
        mutableState.value = next
        if (!keeper.hold(next)) {
            mutableState.value = previous
            return KeepScreenOnResult.StartRefused
        }
        schedule(next)
        return KeepScreenOnResult.Started
    }

    fun stop() {
        timer?.cancel()
        timer = null
        mutableState.value = KeepScreenOnState()
    }

    /** The screen went off, which with a screen wake lock held means the user locked the device. */
    fun onScreenOff() {
        if (settings.read().turnOffOnLock) stop()
    }

    /**
     * Coroutine delays pause in deep sleep while the screen is off, so a session that ran out in
     * the meantime ends as soon as the screen comes back.
     */
    fun checkExpiry() {
        val endsAt = mutableState.value.endsAt ?: return
        if (clock() >= endsAt) stop() else schedule(mutableState.value)
    }

    private fun schedule(session: KeepScreenOnState) {
        timer?.cancel()
        val endsAt = session.endsAt ?: run { timer = null; return }
        timer = scope.launch {
            while (true) {
                val remaining = endsAt - clock()
                if (remaining <= 0) break
                // Wake at least once a minute so the clock, not the delay, decides the end.
                delay(remaining.coerceAtMost(MAX_TICK_MILLIS))
            }
            if (mutableState.value == session) {
                timer = null
                stop()
            }
        }
    }

    private companion object {
        const val MAX_TICK_MILLIS = 60_000L
    }
}
