package com.rbn.qtsettings.feature.keepscreenon

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.rbn.qtsettings.feature.keepscreenon.data.KeepScreenOnSettingsStore
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration.Minutes
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration.Unlimited
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnTimeout
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnTimeoutCodec
import com.rbn.qtsettings.feature.keepscreenon.domain.nextKeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.presentation.formatKeepScreenOnRemaining
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeepScreenOnSettingsTest {
    @Test fun addedTimeoutsAreSortedBeforeUnlimited_duplicatesIgnored() {
        val settings = KeepScreenOnSettings().withTimeout(90).withTimeout(1).withTimeout(90)
        assertEquals(listOf(Minutes(1), Minutes(5), Minutes(10), Minutes(30), Minutes(60), Minutes(90), Unlimited),
            settings.timeouts.map { it.duration })
    }

    @Test fun unlimitedCanLeaveTheCycleButNotTheList() {
        val settings = KeepScreenOnSettings().withoutTimeout(Unlimited).withInCycle(Unlimited, false)
        assertEquals(Unlimited, settings.timeouts.last().duration)
        assertFalse(settings.timeouts.last().inCycle)
        assertEquals(listOf(Minutes(5), Minutes(10), Minutes(30), Minutes(60)), settings.cycle)
    }

    @Test fun listIsCapped() {
        val full = (1..20).fold(KeepScreenOnSettings()) { acc, minutes -> acc.withTimeout(minutes) }
        assertEquals(KeepScreenOnSettings.MAX_TIMEOUTS, full.timeouts.size)
        assertFalse(full.canAddTimeout)
    }

    @Test fun nextDuration_followsTheListOrder_endsAfterLast() {
        val cycle = listOf(Minutes(30), Unlimited, Minutes(5))
        assertEquals(Minutes(30), nextKeepScreenOnDuration(null, cycle))
        assertEquals(Unlimited, nextKeepScreenOnDuration(Minutes(30), cycle))
        assertEquals(Minutes(5), nextKeepScreenOnDuration(Unlimited, cycle))
        assertNull(nextKeepScreenOnDuration(Minutes(5), cycle))
        assertNull(nextKeepScreenOnDuration(null, emptyList()))
        // A running timeout that left the cycle moves on to the next longer one.
        assertEquals(Minutes(30), nextKeepScreenOnDuration(Minutes(10), listOf(Minutes(5), Minutes(30))))
    }

    @Test fun manualOrder_keepsDraggedOrder_andSortingByLengthRestoresIt() {
        val sorted = KeepScreenOnSettings()
        assertNull("Reordering needs manual order", sorted.withOrder(sorted.timeouts.map { it.duration }.reversed()))
        val manual = sorted.withManualOrder(true)
        val reversed = manual.timeouts.map { it.duration }.reversed()
        val reordered = manual.withOrder(reversed)!!
        assertEquals(reversed, reordered.cycle)
        // A new timeout goes to the end instead of into place.
        assertEquals(Minutes(7), reordered.withTimeout(7).timeouts.last().duration)
        assertNull("The order must name exactly the kept timeouts", reordered.withOrder(reversed.drop(1)))
        assertNull(reordered.withOrder(reversed.dropLast(1) + Minutes(99)))
        assertEquals(sorted.timeouts, reordered.withManualOrder(false).timeouts)
    }

    @Test fun codec_keepsTheStoredOrderOnlyInManualMode() {
        val text = "60:1,0:1,5:0"
        assertEquals(listOf(Minutes(60), Unlimited, Minutes(5)),
            KeepScreenOnTimeoutCodec.decode(text, manualOrder = true).map { it.duration })
        assertEquals(listOf(Minutes(5), Minutes(60), Unlimited), KeepScreenOnTimeoutCodec.decode(text).map { it.duration })
    }

    @Test fun codec_roundTripsAndRepairsBrokenInput() {
        val timeouts = listOf(KeepScreenOnTimeout(Minutes(15), false), KeepScreenOnTimeout(Unlimited))
        assertEquals("15:0,0:1", KeepScreenOnTimeoutCodec.encode(timeouts))
        assertEquals(timeouts, KeepScreenOnTimeoutCodec.decode("0:1,15:0"))
        // A list without unlimited gets it back, in the cycle.
        assertEquals(listOf(KeepScreenOnTimeout(Minutes(2)), KeepScreenOnTimeout(Unlimited)), KeepScreenOnTimeoutCodec.decode("2:1"))
        for (broken in listOf(null, "", "x", "5", "5:1,abc:1", "99999:1", "-3:1")) {
            assertEquals(broken, KeepScreenOnSettings.DEFAULT_TIMEOUTS, KeepScreenOnTimeoutCodec.decode(broken))
        }
    }

    @Test fun store_persistsAndPublishesChanges() {
        val preferences = RuntimeEnvironment.getApplication()
            .getSharedPreferences("keep_screen_on_test", Context.MODE_PRIVATE)
        val store = KeepScreenOnSettingsStore(preferences)
        assertEquals(KeepScreenOnSettings(), store.read())
        val changed = KeepScreenOnSettings().withTimeout(45).withInCycle(Minutes(5), false).copy(turnOffOnLock = false)
        store.write(changed)
        assertEquals(changed, store.state.value)
        assertEquals(changed, KeepScreenOnSettingsStore(preferences).read())
    }

    @Test fun remainingIsRoundedUp() {
        assertEquals("5:00", formatKeepScreenOnRemaining(299_001))
        assertEquals("0:01", formatKeepScreenOnRemaining(1))
        assertEquals("0:00", formatKeepScreenOnRemaining(0))
        assertEquals("1:00:00", formatKeepScreenOnRemaining(3_600_000))
    }
}
