package com.rbn.qtsettings.feature.wifiscan.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleActions
import kotlinx.coroutines.launch

/** The method is chosen on the shared access page, never here. */
sealed interface ScanThrottleAction {
    data object Refresh : ScanThrottleAction
    data object Toggle : ScanThrottleAction
    data class RequireUnlock(val value: Boolean) : ScanThrottleAction
}

class ScanThrottleViewModel(private val actions: ScanThrottleActions) : ViewModel() {
    val state = actions.state
    fun onAction(action: ScanThrottleAction) {
        when (action) {
            ScanThrottleAction.Refresh -> viewModelScope.launch { actions.refresh() }
            ScanThrottleAction.Toggle -> viewModelScope.launch { actions.toggle() }
            is ScanThrottleAction.RequireUnlock -> actions.requireUnlock(action.value)
        }
    }
}
