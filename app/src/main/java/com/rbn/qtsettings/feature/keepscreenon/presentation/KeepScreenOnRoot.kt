package com.rbn.qtsettings.feature.keepscreenon.presentation

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rbn.qtsettings.app.navigation.AppDestination
import com.rbn.qtsettings.app.navigation.AppRoute
import com.rbn.qtsettings.core.designsystem.SettingsPageFrame
import com.rbn.qtsettings.core.designsystem.rememberTileAddAction
import com.rbn.qtsettings.platform.keepscreenon.KeepScreenOnNotificationChannel
import kotlinx.coroutines.delay

@Composable
fun KeepScreenOnRoot(
    viewModel: KeepScreenOnViewModel,
    route: AppRoute,
    onOpen: (AppDestination) -> Unit,
    /** Android 13's add-tile request; null where the system has none. */
    onAddTile: (((Boolean) -> Unit) -> Unit)?
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsPageFrame {
        when (route) {
            AppRoute.KeepScreenOn -> {
                // Ticks once a second while a timed session runs, and only while the overview is shown.
                val remaining by produceState<Long?>(session.remainingMillis(SystemClock.elapsedRealtime()), session) {
                    while (true) {
                        val left = session.remainingMillis(SystemClock.elapsedRealtime())
                        value = left
                        if (left == null) break
                        delay(if (left == 0L) 250 else left % 1000 + 1)
                    }
                }
                KeepScreenOnOverviewScreen(
                    settings, session, remaining, viewModel::onAction,
                    onTimeouts = { onOpen(AppDestination.KeepScreenOnTimeouts) },
                    onEnding = { onOpen(AppDestination.KeepScreenOnEnding) },
                    onShortcuts = { onOpen(AppDestination.ShortcutSettings) },
                    addTile = rememberTileAddAction(onAddTile)
                )
            }

            AppRoute.KeepScreenOnTimeouts ->
                KeepScreenOnTimeoutsScreen(settings, session, viewModel::onAction, onReorder = viewModel::reorder)

            AppRoute.KeepScreenOnEnding -> KeepScreenOnEndingScreen(settings, viewModel::onAction,
                onNotificationSettings = { KeepScreenOnNotificationChannel.openSettings(context) })

            else -> error("Not a Keep screen on destination")
        }
    }
}
