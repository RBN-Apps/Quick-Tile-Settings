package com.rbn.qtsettings.feature.wifiscan.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.TileAddAction
import com.rbn.qtsettings.core.designsystem.TileCategory
import com.rbn.qtsettings.core.designsystem.TileOverviewPage
import com.rbn.qtsettings.core.designsystem.TileStatus
import com.rbn.qtsettings.feature.privileged.presentation.statusTitle
import com.rbn.qtsettings.feature.privileged.presentation.title
import com.rbn.qtsettings.feature.wifiscan.domain.ScanThrottleState

/** The same overview as the other tiles: live state first, then what configures the tile. */
@Composable
fun ScanThrottleScreen(
    state: ScanThrottleState,
    onAction: (ScanThrottleAction) -> Unit,
    onAccess: () -> Unit,
    onShortcuts: () -> Unit = {},
    addTile: TileAddAction? = null
) {
    TileOverviewPage(
        status = TileStatus(
            title = stringResource(when (state.enabled) {
                true -> R.string.wifi_scan_enabled
                false -> R.string.wifi_scan_disabled
                null -> R.string.wifi_scan_unknown
            }),
            // The tile's own icons, so a state looks the same here and in Quick Settings.
            icon = when (state.enabled) {
                true -> painterResource(R.drawable.ic_wifi_scan)
                false -> painterResource(R.drawable.ic_wifi_scan_off)
                null -> rememberVectorPainter(Icons.AutoMirrored.Outlined.HelpOutline)
            },
            detail = if (state.busy) stringResource(R.string.privileged_status_checking) else null,
            actionLabel = stringResource(R.string.wifi_scan_toggle),
            enabled = state.ready,
            onClick = { onAction(ScanThrottleAction.Toggle) }
        ),
        // Unlike Private DNS, this setting is not self-explanatory, so its one-line meaning hangs
        // off the state it describes.
        explanation = stringResource(R.string.wifi_scan_description),
        categories = listOf(
            TileCategory(
                stringResource(R.string.privileged_access_title), Icons.Outlined.AdminPanelSettings,
                summary = stringResource(R.string.privileged_access_summary),
                status = state.method?.let { method ->
                    stringResource(R.string.access_status_summary, stringResource(method.title),
                        stringResource(state.access.statusTitle()))
                } ?: stringResource(R.string.privileged_status_missing),
                onClick = onAccess
            )
        ),
        requireUnlock = state.requireUnlock,
        onRequireUnlock = { onAction(ScanThrottleAction.RequireUnlock(it)) },
        onShortcuts = onShortcuts,
        addTile = addTile
    )
}
