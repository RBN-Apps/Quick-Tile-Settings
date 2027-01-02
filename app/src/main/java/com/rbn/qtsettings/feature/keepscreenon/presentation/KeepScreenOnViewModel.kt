package com.rbn.qtsettings.feature.keepscreenon.presentation

import androidx.lifecycle.ViewModel
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnController
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettingsSource

sealed interface KeepScreenOnAction {
    /** The same step as a tile tap. */
    data object Cycle : KeepScreenOnAction
    data class Start(val duration: KeepScreenOnDuration) : KeepScreenOnAction
    data object Stop : KeepScreenOnAction
    data class SetInCycle(val duration: KeepScreenOnDuration, val inCycle: Boolean) : KeepScreenOnAction
    data class AddTimeout(val minutes: Int) : KeepScreenOnAction
    data class RemoveTimeout(val duration: KeepScreenOnDuration) : KeepScreenOnAction
    data class TurnOffOnLock(val value: Boolean) : KeepScreenOnAction
    data class RequireUnlock(val value: Boolean) : KeepScreenOnAction
    /** False sorts the list by length again; true keeps the order the user drags into place. */
    data class ManualOrder(val value: Boolean) : KeepScreenOnAction
}

class KeepScreenOnViewModel(
    private val settingsSource: KeepScreenOnSettingsSource,
    private val controller: KeepScreenOnController
) : ViewModel() {
    val settings = settingsSource.state
    val session = controller.state

    fun onAction(action: KeepScreenOnAction) {
        when (action) {
            KeepScreenOnAction.Cycle -> controller.cycle()
            is KeepScreenOnAction.Start -> controller.start(action.duration)
            KeepScreenOnAction.Stop -> controller.stop()
            is KeepScreenOnAction.SetInCycle -> update { it.withInCycle(action.duration, action.inCycle) }
            is KeepScreenOnAction.AddTimeout -> update { it.withTimeout(action.minutes) }
            // A running session keeps its timeout; the next tap moves on from it as usual.
            is KeepScreenOnAction.RemoveTimeout -> update { it.withoutTimeout(action.duration) }
            is KeepScreenOnAction.TurnOffOnLock -> update { it.copy(turnOffOnLock = action.value) }
            is KeepScreenOnAction.RequireUnlock -> update { it.copy(requireUnlock = action.value) }
            is KeepScreenOnAction.ManualOrder -> update { it.withManualOrder(action.value) }
        }
    }

    /** False when the order no longer matches the stored list, so the list snaps back. */
    fun reorder(order: List<KeepScreenOnDuration>): Boolean {
        val reordered = settingsSource.read().withOrder(order) ?: return false
        settingsSource.write(reordered)
        return true
    }

    private fun update(change: (KeepScreenOnSettings) -> KeepScreenOnSettings) {
        settingsSource.write(change(settingsSource.read()))
    }
}
