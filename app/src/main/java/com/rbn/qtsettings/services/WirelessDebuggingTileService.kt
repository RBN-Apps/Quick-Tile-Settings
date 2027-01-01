package com.rbn.qtsettings.services

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.rbn.qtsettings.QuickTileSettingsApplication
import com.rbn.qtsettings.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class WirelessDebuggingTileService : TileService() {
    private val actions get() = (application as QuickTileSettingsApplication).container.wirelessActions
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        actions.refresh()
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            combine(actions.system, actions.settings.state, actions.accessState, actions.remainingSeconds) { _, _, _, _ -> Unit }
                .collect { render() }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listening?.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (actions.settings.read().requireUnlock && isLocked) unlockAndRun { actions.request() }
        else actions.request()
    }

    private fun render() {
        val tile = qsTile ?: return
        val state = actions.system.value
        val config = actions.settings.state.value
        val configured = actions.accessState.value.method != null
        val available = configured && (state.developerOptions || config.alsoHideDevOptions || config.allowWithoutDevOptions)
        val remaining = actions.remainingSeconds.value
        tile.label = getString(R.string.tile_label_wireless_debugging)
        tile.state = when {
            state.wireless && configured -> Tile.STATE_ACTIVE
            available -> Tile.STATE_INACTIVE
            else -> Tile.STATE_UNAVAILABLE
        }
        tile.subtitle = when {
            remaining != null -> getString(R.string.tile_subtitle_reverting_in_seconds,
                getString(if (actions.revertToEnabled) R.string.on_state else R.string.off_state), remaining)
            !configured -> getString(R.string.wireless_privileged_access)
            state.wireless -> getString(R.string.on_state)
            !available -> getString(R.string.developer_options_disabled_status)
            else -> getString(R.string.off_state)
        }
        tile.updateTile()
    }
}
