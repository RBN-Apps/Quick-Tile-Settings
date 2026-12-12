package com.rbn.qtsettings.feature.permissions.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rbn.qtsettings.feature.permissions.domain.GrantMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState

@Composable
fun PermissionSettingsRoot(
    viewModel: AppPermissionViewModel,
    onOpenAdb: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenAutomation: () -> Unit,
    privilegedAccess: PrivilegedAccessState? = null,
    onOpenPrivilegedAccess: () -> Unit = {}
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val ready by viewModel.initialized.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    LaunchedEffect(Unit) { viewModel.refresh() }
    // Opening the page retires the one-time help, including system/predictive Back and rail exits.
    LaunchedEffect(ready) {
        if (ready && !snapshot.hasWriteSecureSettings) viewModel.setHelpShown(true)
    }
    PermissionSettingsScreen(snapshot, ready, progress,
        feedback = progress.feedback?.resolve(resources),
        onRefresh = viewModel::refresh, onOpenAdb = onOpenAdb,
        onOpenDeveloperOptions = onOpenDeveloperOptions,
        onRequestShizukuPermission = onRequestShizukuPermission,
        onGrantShizuku = { viewModel.grant(GrantMethod.Shizuku) },
        onGrantRoot = { viewModel.grant(GrantMethod.Root) },
        onOpenAutomation = onOpenAutomation,
        privilegedAccess = privilegedAccess, onOpenPrivilegedAccess = onOpenPrivilegedAccess)
}
