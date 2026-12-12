package com.rbn.qtsettings.feature.privileged.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface PrivilegedAccessAction {
    data object Check : PrivilegedAccessAction
    data class Select(val method: PrivilegedMethod) : PrivilegedAccessAction
    /** Result of Android 13's add-tile dialog; true when the tile is in the panel afterwards. */
    data class TileAddResult(val added: Boolean) : PrivilegedAccessAction
}

/** The shared setup page. Access itself lives in the app-wide [PrivilegedAccessManager]. */
class PrivilegedAccessViewModel(private val access: PrivilegedAccessManager) : ViewModel() {
    val state = access.state
    private val mutableTileAdded = MutableStateFlow<Boolean?>(null)
    val tileAdded = mutableTileAdded.asStateFlow()
    private var check: Job? = null

    fun onAction(action: PrivilegedAccessAction) {
        when (action) {
            PrivilegedAccessAction.Check -> verify()
            // Choosing a method is the request to use it: check right away, which also brings up
            // the root manager's prompt.
            is PrivilegedAccessAction.Select -> {
                if (state.value.method == action.method) return verify()
                // The old method's answer no longer matters; the manager discards it anyway.
                check?.cancel()
                access.select(action.method)
                verify()
            }
            is PrivilegedAccessAction.TileAddResult -> mutableTileAdded.value = action.added
        }
    }

    private fun verify() {
        if (check?.isActive == true) return
        check = viewModelScope.launch { access.verify() }
    }
}
