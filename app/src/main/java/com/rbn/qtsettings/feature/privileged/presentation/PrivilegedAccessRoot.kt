package com.rbn.qtsettings.feature.privileged.presentation

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.platform.privileged.ShizukuAccessObserver
import com.rbn.qtsettings.platform.privileged.ShizukuApp
import kotlinx.coroutines.awaitCancellation

/**
 * The shared Root/Shizuku page, reached from the permission page and from every privileged tile.
 * [completion] is non-null when a tile sent the user here, so success leads straight back to it.
 */
@Composable
fun PrivilegedAccessRoot(
    viewModel: PrivilegedAccessViewModel,
    onRequestShizukuPermission: () -> Unit,
    completion: ((tileAdded: Boolean?, onAddResult: (Boolean) -> Unit) -> PrivilegedSetupCompletion)?,
    usedBy: List<PrivilegedTileUse>
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tileAdded by viewModel.tileAdded.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // Root and Shizuku can disappear while the app is in the background, so every return checks.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (viewModel.state.value.method != null) viewModel.onAction(PrivilegedAccessAction.Check)
            awaitCancellation()
        }
    }
    DisposableEffect(viewModel) {
        val observer = ShizukuAccessObserver {
            if (viewModel.state.value.method == PrivilegedMethod.Shizuku)
                viewModel.onAction(PrivilegedAccessAction.Check)
        }
        onDispose { observer.close() }
    }
    val actions = remember(viewModel, activity, onRequestShizukuPermission) {
        PrivilegedAccessActions(
            onSelect = { viewModel.onAction(PrivilegedAccessAction.Select(it)) },
            onCheck = { viewModel.onAction(PrivilegedAccessAction.Check) },
            onOpenShizuku = { activity?.let(ShizukuApp::open) },
            onShizukuGuide = { activity?.let(ShizukuApp::openGuide) },
            onRequestShizukuPermission = onRequestShizukuPermission
        )
    }
    val setup = completion?.invoke(tileAdded) { viewModel.onAction(PrivilegedAccessAction.TileAddResult(it)) }
    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        PrivilegedAccessScreen(state, actions, setup, usedBy)
    }
}
