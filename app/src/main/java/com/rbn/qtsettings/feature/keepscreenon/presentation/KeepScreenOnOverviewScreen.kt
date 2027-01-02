package com.rbn.qtsettings.feature.keepscreenon.presentation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.TileAddAction
import com.rbn.qtsettings.core.designsystem.TileCategory
import com.rbn.qtsettings.core.designsystem.TileOverviewPage
import com.rbn.qtsettings.core.designsystem.TileStatus
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import com.rbn.qtsettings.feature.keepscreenon.domain.nextKeepScreenOnDuration

/** The same overview as the other tiles: live state, then one row per settings category. */
@Composable
fun KeepScreenOnOverviewScreen(
    settings: KeepScreenOnSettings,
    session: KeepScreenOnState,
    remainingMillis: Long?,
    onAction: (KeepScreenOnAction) -> Unit,
    onTimeouts: () -> Unit = {},
    onEnding: () -> Unit = {},
    onShortcuts: () -> Unit = {},
    addTile: TileAddAction? = null
) {
    val active = session.active
    val next = nextKeepScreenOnDuration(active, settings.cycle)
    val canCycle = settings.cycle.isNotEmpty() || active != null
    TileOverviewPage(
        status = TileStatus(
            title = stringResource(if (active != null) R.string.keep_screen_on_status_on else R.string.keep_screen_on_status_off),
            icon = painterResource(if (active != null) R.drawable.ic_keep_screen_on_active else R.drawable.ic_keep_screen_on_inactive),
            detail = when {
                active == null -> null
                remainingMillis == null -> stringResource(R.string.keep_screen_on_status_unlimited)
                else -> stringResource(R.string.keep_screen_on_status_remaining, formatKeepScreenOnRemaining(remainingMillis))
            },
            // Names where the tap leads, exactly like the tile does.
            actionLabel = next?.let { stringResource(R.string.keep_screen_on_action_next, it.label()) }
                ?: stringResource(R.string.keep_screen_on_turn_off),
            enabled = canCycle,
            onClick = { onAction(KeepScreenOnAction.Cycle) }
        ),
        categories = listOf(
            TileCategory(
                stringResource(R.string.keep_screen_on_menu_timeouts), Icons.Outlined.Timer,
                summary = stringResource(R.string.keep_screen_on_menu_timeouts_summary), onClick = onTimeouts
            ),
            TileCategory(
                stringResource(R.string.keep_screen_on_menu_ending), Icons.Outlined.PowerSettingsNew,
                summary = stringResource(R.string.keep_screen_on_menu_ending_summary),
                status = stringResource(if (settings.turnOffOnLock) R.string.keep_screen_on_ending_on_lock_status
                    else R.string.keep_screen_on_ending_manual_status),
                onClick = onEnding
            )
        ),
        requireUnlock = settings.requireUnlock,
        onRequireUnlock = { onAction(KeepScreenOnAction.RequireUnlock(it)) },
        onShortcuts = onShortcuts,
        addTile = addTile
    )
}
