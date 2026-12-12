package com.rbn.qtsettings.services

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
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
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleActions
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleState
import com.rbn.qtsettings.platform.privileged.ShizukuAccessObserver
import com.rbn.qtsettings.platform.privileged.ShizukuApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Android lifecycle, lock screen and rendering only; access policy is shared with the app. */
class WifiScanThrottleTileService : TileService() {
    private lateinit var actions: ScanThrottleActions
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null
    private var observer: ShizukuAccessObserver? = null

    override fun onCreate() {
        super.onCreate()
        actions = (application as QuickTileSettingsApplication).container.scanThrottleActions
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        // The state mirrors the app-wide access manager, so a method chosen in the app or a dead
        // Shizuku binder re-renders the tile at once.
        listening = scope.launch { actions.state.collect(::render) }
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
        // Each failure gets the step that helps: start Shizuku, set up access, or look again.
        val click: () -> Unit = when {
            failure == PrivilegedFailure.Unsupported -> ::explainUnsupported
            failure == PrivilegedFailure.ShizukuStopped -> ::openShizuku
            failure != null && failure.isAccessFailure -> ::openSetup
            failure == PrivilegedFailure.VerificationFailed -> ::recheck
            else -> ::toggle
        }
        // Setup always opens behind the keyguard. The actual toggle follows the user's preference.
        if (isLocked && (state.requireUnlock || !state.ready)) unlockAndRun(click)
        else click()
    }

    private fun toggle() {
        scope.launch {
            actions.toggle()
            render(actions.state.value)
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

    private fun render(state: ScanThrottleState) {
        val tile = qsTile ?: return
        val failure = state.failure
        tile.label = getString(R.string.wifi_scan_title)
        tile.icon = Icon.createWithResource(this,
            if (state.ready && state.enabled == false) R.drawable.ic_wifi_scan_off else R.drawable.ic_wifi_scan)
        tile.state = when {
            state.busy || failure == PrivilegedFailure.Unsupported -> Tile.STATE_UNAVAILABLE
            state.ready && state.enabled == true -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE // Missing access remains tappable to open setup.
        }
        // The subtitle names what a tap does next when the tile cannot switch.
        tile.subtitle = getString(when {
            state.busy -> R.string.privileged_status_checking
            failure == PrivilegedFailure.Unsupported -> R.string.access_unsupported_title
            failure == PrivilegedFailure.SetupRequired -> R.string.privileged_setup_action
            failure == PrivilegedFailure.ShizukuStopped -> R.string.privileged_open_shizuku
            failure != null && failure.isAccessFailure -> R.string.privileged_status_unavailable
            !state.ready -> R.string.wifi_scan_unknown
            state.enabled == true -> R.string.on_state
            else -> R.string.off_state
        })
        tile.contentDescription = getString(R.string.wifi_scan_title) + ": " +
            (failure?.let { getString(it.message()) } ?: tile.subtitle)
        tile.updateTile()
    }

    /** Straight to the Shizuku app when it is installed; otherwise the setup page explains it. */
    private fun openShizuku() {
        val launch = ShizukuApp.launchIntent(this)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch == null) openSetup() else collapseTo(launch)
    }

    /** The shared access page, on top of this tile's page so Back and its completion lead here. */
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
