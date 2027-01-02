package com.rbn.qtsettings.feature.wifiscan.presentation

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.rbn.qtsettings.core.designsystem.SettingsPageFrame
import com.rbn.qtsettings.core.designsystem.rememberTileAddAction
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedAccessWarningCard
import com.rbn.qtsettings.feature.privileged.presentation.PrivilegedWarningActions
import com.rbn.qtsettings.platform.privileged.ShizukuAccessObserver
import com.rbn.qtsettings.platform.privileged.ShizukuApp
import kotlinx.coroutines.awaitCancellation

@Composable
fun ScanThrottleRoot(
    viewModel: ScanThrottleViewModel,
    onOpenAccess: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    /** Android 13's add-tile request; null where the system has none. */
    onAddTile: (((Boolean) -> Unit) -> Unit)? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // The setting can change and Shizuku can stop while the app is in the background, so every
    // return looks again. Root is not asked for here; a switch finds out whether it still works.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.onAction(ScanThrottleAction.Refresh)
            awaitCancellation()
        }
    }
    DisposableEffect(viewModel) {
        val observer = ShizukuAccessObserver {
            if (viewModel.state.value.method == PrivilegedMethod.Shizuku)
                viewModel.onAction(ScanThrottleAction.Refresh)
        }
        onDispose { observer.close() }
    }
    val warningActions = remember(viewModel, activity, onOpenAccess, onRequestShizukuPermission) {
        PrivilegedWarningActions(
            onSetUp = onOpenAccess,
            onOpenShizuku = { activity?.let(ShizukuApp::open) },
            onRequestShizukuPermission = onRequestShizukuPermission,
            onCheck = { viewModel.onAction(ScanThrottleAction.Refresh) }
        )
    }
    SettingsPageFrame {
        // A failure stays until a check answers otherwise, so the card does not blink on each return.
        state.failure?.let { PrivilegedAccessWarningCard(it, warningActions) }
        ScanThrottleScreen(state, viewModel::onAction, onAccess = onOpenAccess, onShortcuts = onOpenShortcuts,
            addTile = rememberTileAddAction(onAddTile))
    }
}
