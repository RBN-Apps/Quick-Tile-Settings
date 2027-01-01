package com.rbn.qtsettings.services

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.rbn.qtsettings.MainActivity
import com.rbn.qtsettings.QuickTileSettingsApplication
import com.rbn.qtsettings.R
import com.rbn.qtsettings.app.navigation.EXTRA_OPEN_ACCESS_SETUP
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.isAccessFailure
import com.rbn.qtsettings.feature.privileged.presentation.message
import com.rbn.qtsettings.feature.wireless.WirelessActions
import com.rbn.qtsettings.platform.privileged.ShizukuAccessObserver
import com.rbn.qtsettings.platform.privileged.ShizukuApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class WirelessDebuggingTileService : TileService() {
    private lateinit var actions: WirelessActions
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null
    private var observer: ShizukuAccessObserver? = null

    override fun onCreate() {
        super.onCreate()
        actions = (application as QuickTileSettingsApplication).container.wirelessActions
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            combine(actions.state, actions.settings.state, actions.system, actions.remainingSeconds) { _, _, _, _ -> Unit }
                .collect { render() }
        }
        observer?.close()
        observer = ShizukuAccessObserver {
            if (actions.state.value.method == PrivilegedMethod.Shizuku) scope.launch { actions.refresh() }
        }
        scope.launch { actions.refresh() }
    }

    override fun onStopListening() {
        listening?.cancel()
        observer?.close()
        observer = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val state = actions.state.value
        if (state.busy) return
        val failure = state.failure
        val click: () -> Unit = when {
            failure == PrivilegedFailure.Unsupported -> ::explainUnsupported
            failure == PrivilegedFailure.ShizukuStopped -> ::openShizuku
            failure != null && failure.isAccessFailure -> ::openSetup
            failure == PrivilegedFailure.VerificationFailed -> ::recheck
            else -> ::toggle
        }
        if (isLocked && (actions.settings.read().requireUnlock || !state.ready)) unlockAndRun(click)
        else click()
    }

    private fun toggle() {
        scope.launch {
            actions.toggle()
            actions.state.value.failure?.let(::toast)
        }
    }

    private fun recheck() {
        scope.launch {
            actions.refresh()
            actions.state.value.failure?.let(::toast)
        }
    }

    private fun explainUnsupported() = toast(PrivilegedFailure.Unsupported)

    private fun toast(failure: PrivilegedFailure) {
        Toast.makeText(this, failure.message(), Toast.LENGTH_LONG).show()
    }

    private fun render() {
        val tile = qsTile ?: return
        val state = actions.state.value
        val config = actions.settings.state.value
        val canEnable = actions.system.value.developerOptions || config.alsoHideDevOptions || config.allowWithoutDevOptions
        val remaining = actions.remainingSeconds.value
        val failure = state.failure
        tile.label = getString(R.string.tile_label_wireless_debugging)
        tile.state = when {
            state.busy || failure == PrivilegedFailure.Unsupported -> Tile.STATE_UNAVAILABLE
            state.ready && state.enabled == true -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.subtitle = when {
            state.busy -> getString(R.string.privileged_status_checking)
            failure == PrivilegedFailure.Unsupported -> getString(R.string.access_unsupported_title)
            failure == PrivilegedFailure.SetupRequired -> getString(R.string.privileged_setup_action)
            failure == PrivilegedFailure.ShizukuStopped -> getString(R.string.privileged_open_shizuku)
            failure != null && failure.isAccessFailure -> getString(R.string.privileged_status_unavailable)
            !state.ready -> getString(R.string.wireless_status_unknown)
            remaining != null -> getString(R.string.tile_subtitle_reverting_in_seconds,
                getString(if (actions.revertToEnabled) R.string.on_state else R.string.off_state), remaining)
            state.enabled == true -> getString(R.string.on_state)
            !canEnable -> getString(R.string.developer_options_disabled_status)
            else -> getString(R.string.off_state)
        }
        tile.contentDescription = getString(R.string.tile_label_wireless_debugging) + ": " +
            (failure?.let { getString(it.message()) } ?: tile.subtitle)
        tile.updateTile()
    }

    private fun openShizuku() {
        val launch = ShizukuApp.launchIntent(this)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch == null) openSetup() else collapseTo(launch)
    }

    private fun openSetup() {
        collapseTo(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(this, javaClass))
            .putExtra(EXTRA_OPEN_ACCESS_SETUP, true))
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // Intent overload is required below API 34.
    private fun collapseTo(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        observer?.close()
        scope.cancel()
        super.onDestroy()
    }
}
