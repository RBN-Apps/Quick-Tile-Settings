package com.rbn.qtsettings.services

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.rbn.qtsettings.QuickTileSettingsApplication
import com.rbn.qtsettings.R
import com.rbn.qtsettings.ShortcutActionActivity
import com.rbn.qtsettings.utils.Constants
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnController
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnResult
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettingsSource
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import com.rbn.qtsettings.feature.keepscreenon.presentation.formatKeepScreenOnRemaining
import com.rbn.qtsettings.feature.keepscreenon.presentation.label
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Each tap moves to the next timeout of the cycle and, after the last one, lets the screen turn off again.
 * Keeping the screen on changes nothing on the device, so the tile works on the lock screen unless
 * the user asks for the unlock first.
 */
class KeepScreenOnTileService : TileService() {
    private lateinit var controller: KeepScreenOnController
    private lateinit var settings: KeepScreenOnSettingsSource
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as QuickTileSettingsApplication).container
        controller = container.keepScreenOn
        settings = container.stores.keepScreenOn
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            controller.state.collectLatest { state ->
                // The countdown ticks only while the panel is open; Android stops us otherwise.
                while (true) {
                    render(state)
                    val remaining = state.remainingMillis(SystemClock.elapsedRealtime()) ?: break
                    delay(if (remaining == 0L) 250 else remaining % 1000 + 1)
                }
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // After unlockAndRun the app is in the background, where Android refuses the keeper service.
        // The shortcut target asks for the unlock itself and is in the foreground when it starts it.
        if (settings.read().requireUnlock && isLocked) collapseTo(
            Intent(this, ShortcutActionActivity::class.java)
                .setAction(Constants.ACTION_KEEP_SCREEN_ON_NEXT)
                .putExtra(Constants.EXTRA_FROM_TILE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) else cycle()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // Intent overload is required below API 34.
    private fun collapseTo(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } else {
            // Unlike the PendingIntent overload, this one does not unlock the device first.
            @Suppress("DEPRECATION")
            unlockAndRun { startActivityAndCollapse(intent) }
        }
    }

    private fun cycle() {
        when (controller.cycle()) {
            KeepScreenOnResult.NoTimeouts -> toast(R.string.keep_screen_on_no_timeouts)
            KeepScreenOnResult.StartRefused -> toast(R.string.keep_screen_on_start_refused)
            KeepScreenOnResult.Started, KeepScreenOnResult.Stopped -> Unit
        }
        render(controller.state.value)
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun render(state: KeepScreenOnState) {
        val tile = qsTile ?: return
        val active = state.active
        tile.label = getString(R.string.keep_screen_on_title)
        tile.icon = Icon.createWithResource(this,
            if (active != null) R.drawable.ic_keep_screen_on_active else R.drawable.ic_keep_screen_on_inactive)
        tile.state = if (active != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val remaining = state.remainingMillis(SystemClock.elapsedRealtime())
        tile.subtitle = when {
            active == null -> getString(R.string.off_state)
            remaining == null -> active.label(resources)
            else -> formatKeepScreenOnRemaining(remaining)
        }
        // TalkBack hears the chosen timeout, not a countdown that changes every second.
        tile.contentDescription = getString(R.string.keep_screen_on_title) + ": " +
            (active?.let { getString(R.string.keep_screen_on_tile_description_on, it.label(resources)) }
                ?: getString(R.string.off_state))
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
