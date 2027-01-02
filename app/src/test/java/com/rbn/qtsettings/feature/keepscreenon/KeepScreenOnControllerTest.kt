package com.rbn.qtsettings.feature.keepscreenon

import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnController
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration.Minutes
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration.Unlimited
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnResult
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettingsSource
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepScreenOnControllerTest {
    private class FakeSettings(initial: KeepScreenOnSettings = KeepScreenOnSettings()) : KeepScreenOnSettingsSource {
        override val state = MutableStateFlow(initial)
        override fun read() = state.value
        override fun write(settings: KeepScreenOnSettings) { state.value = settings }
    }

    private var now = 1_000_000L
    private var allowStart = true
    private val holds = mutableListOf<KeepScreenOnState>()
    // Real delays never elapse within a test; expiry is driven through the fake clock instead.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val settings = FakeSettings()
    private val controller = KeepScreenOnController(settings, { state -> holds += state; allowStart }, scope) { now }

    @After fun tearDown() = scope.cancel()

    @Test fun tapsWalkThroughTheCycleFromShortToUnlimitedAndThenOff() {
        val seen = (1..6).map { controller.cycle(); controller.state.value.active }
        assertEquals(listOf(Minutes(5), Minutes(10), Minutes(30), Minutes(60), Unlimited, null), seen)
    }

    @Test fun timedSessionEndsAtItsTimeout_unlimitedHasNoEnd() {
        controller.start(Minutes(5))
        assertEquals(now + 5 * 60_000L, controller.state.value.endsAt)
        controller.start(Unlimited)
        assertNull(controller.state.value.endsAt)
        assertTrue(controller.state.value.isActive)
    }

    @Test fun expiredSessionStopsWhenTheScreenComesBack() {
        controller.start(Minutes(5))
        now += 4 * 60_000L
        controller.checkExpiry()
        assertTrue(controller.state.value.isActive)
        assertEquals(60_000L, controller.state.value.remainingMillis(now))
        now += 60_000L
        controller.checkExpiry()
        assertFalse(controller.state.value.isActive)
    }

    @Test fun eachTapRestartsTheTimeoutFromNow() {
        controller.cycle()
        now += 3 * 60_000L
        controller.cycle()
        assertEquals(now + 10 * 60_000L, controller.state.value.endsAt)
    }

    @Test fun screenOff_stopsOnlyWhenTurnOffOnLockIsOn() {
        settings.write(KeepScreenOnSettings(turnOffOnLock = false))
        controller.start(Unlimited)
        controller.onScreenOff()
        assertTrue(controller.state.value.isActive)
        settings.write(KeepScreenOnSettings(turnOffOnLock = true))
        controller.onScreenOff()
        assertFalse(controller.state.value.isActive)
    }

    @Test fun emptyCycle_reportsInsteadOfStarting() {
        settings.write(KeepScreenOnSettings().let { s -> s.timeouts.fold(s) { acc, t -> acc.withInCycle(t.duration, false) } })
        assertEquals(KeepScreenOnResult.NoTimeouts, controller.cycle())
        assertFalse(controller.state.value.isActive)
        assertTrue(holds.isEmpty())
    }

    @Test fun refusedStart_keepsThePreviousState() {
        allowStart = false
        assertEquals(KeepScreenOnResult.StartRefused, controller.cycle())
        assertFalse(controller.state.value.isActive)
        allowStart = true
        controller.start(Minutes(5))
        allowStart = false
        assertEquals(KeepScreenOnResult.StartRefused, controller.start(Minutes(10)))
        assertEquals(Minutes(5), controller.state.value.active)
    }

    @Test fun removedRunningTimeout_nextTapMovesToTheNextLongerOne() {
        controller.start(Minutes(10))
        settings.write(settings.read().withoutTimeout(Minutes(10)))
        controller.cycle()
        assertEquals(Minutes(30), controller.state.value.active)
    }

    @Test fun startOutsideTheCycle_isAllowed() {
        settings.write(settings.read().withInCycle(Minutes(60), false))
        assertEquals(KeepScreenOnResult.Started, controller.start(Minutes(60)))
        controller.cycle()
        assertEquals(Unlimited as KeepScreenOnDuration, controller.state.value.active)
    }
}
