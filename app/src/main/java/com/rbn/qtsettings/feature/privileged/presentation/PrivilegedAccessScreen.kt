package com.rbn.qtsettings.feature.privileged.presentation

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.AppButton
import com.rbn.qtsettings.core.designsystem.AppButtonStyle
import com.rbn.qtsettings.core.designsystem.SettingsChoiceRow
import com.rbn.qtsettings.core.designsystem.SettingsGroup
import com.rbn.qtsettings.core.designsystem.SettingsInfoRow
import com.rbn.qtsettings.core.designsystem.SettingsNavigationRow
import com.rbn.qtsettings.core.designsystem.SettingsStatusRow
import com.rbn.qtsettings.core.designsystem.SettingsWarningCard
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessState
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod

/** A tile that needs Root/Shizuku, listed on the shared page so users see what the choice affects. */
class PrivilegedTileUse(@param:StringRes val title: Int, val icon: ImageVector, val onOpen: () -> Unit)

/** Shown once access works, when the page was opened for one tile. */
class PrivilegedSetupCompletion(
    @param:StringRes val tileTitle: Int,
    val onBackToTile: () -> Unit,
    /** Null below Android 13, where only the Quick Settings editor can add tiles. */
    val onAddTile: (() -> Unit)?,
    /** null: not asked yet; false: the system dialog was dismissed. */
    val tileAdded: Boolean?
)

class PrivilegedAccessActions(
    val onSelect: (PrivilegedMethod) -> Unit,
    val onCheck: () -> Unit,
    val onOpenShizuku: () -> Unit,
    val onShizukuGuide: () -> Unit,
    val onRequestShizukuPermission: () -> Unit
)

/**
 * The one access page for every tile that needs Root or Shizuku at every use. Laid out like the
 * permission page: the live verdict first, the way out of a failure next to it, then the methods.
 * It checks access itself, independent of any tile's own system control.
 */
@Composable
fun PrivilegedAccessScreen(
    state: PrivilegedAccessState,
    actions: PrivilegedAccessActions,
    completion: PrivilegedSetupCompletion? = null,
    usedBy: List<PrivilegedTileUse> = emptyList()
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)) {
        PrivilegedAccessStatus(state, actions.onCheck)
        if (completion != null && state.usable && !state.checking) SetupCompletion(completion)
        SettingsGroup(PrivilegedMethod.entries, itemKey = { it }, modifier = Modifier.selectableGroup(),
            title = stringResource(R.string.privileged_methods_title)) { method ->
            Column {
                val selected = state.method == method
                SettingsChoiceRow(
                    title = stringResource(method.title),
                    selected = selected,
                    onClick = { actions.onSelect(method) },
                    summary = stringResource(if (method == PrivilegedMethod.Shizuku)
                        R.string.privileged_method_shizuku_summary else R.string.privileged_method_root_summary),
                    enabled = !state.checking,
                    iconPainter = painterResource(if (method == PrivilegedMethod.Shizuku)
                        R.drawable.ic_shizuku else R.drawable.ic_magisk)
                )
                if (selected) NextStep(state, actions)
            }
        }
        SettingsGroup(usedBy, itemKey = { it.title }, title = stringResource(R.string.access_used_by_title)) { use ->
            SettingsNavigationRow(stringResource(use.title), use.icon, use.onOpen)
        }
    }
}

/** The same grouped row the permission page uses: the icon carries the verdict, a tap checks again. */
@Composable
private fun PrivilegedAccessStatus(state: PrivilegedAccessState, onCheck: () -> Unit) {
    val failed = state.method != null && state.failure != null
    val tint by animateColorAsState(
        when {
            state.usable && !state.checking -> MaterialTheme.colorScheme.primary
            failed -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        tween(400), label = "privileged_status_tint"
    )
    SettingsGroup(listOf("status", "explanation"), itemKey = { it }) { item ->
        when (item) {
            "status" -> SettingsStatusRow(
                title = stringResource(state.statusTitle()),
                icon = when {
                    state.usable && !state.checking -> Icons.Outlined.CheckCircle
                    failed -> Icons.Outlined.ErrorOutline
                    else -> Icons.Outlined.Lock
                },
                status = state.failure?.takeIf { !state.checking && state.method != null }?.let { stringResource(it.message()) },
                stateLabel = stringResource(R.string.status_current_state),
                // Nothing to check again before a method is chosen, and nothing to tap while checking.
                actionLabel = stringResource(R.string.permission_status_action).takeIf { state.method != null && !state.checking },
                iconTint = tint,
                enabled = !state.checking,
                onClick = if (state.method != null) onCheck else null,
                modifier = Modifier.testTag("privileged_access_status")
            )
            else -> SettingsInfoRow(stringResource(R.string.access_explanation))
        }
    }
}

@StringRes
fun PrivilegedAccessState.statusTitle(): Int = when {
    checking -> R.string.privileged_status_checking
    method == null -> R.string.privileged_status_missing
    failure != null -> R.string.privileged_status_unavailable
    verified -> R.string.privileged_status_verified
    else -> R.string.access_status_unchecked
}

/** A clear end of setup: return to the tile that sent the user here, and offer to add it. */
@Composable
private fun SetupCompletion(completion: PrivilegedSetupCompletion) {
    val tile = stringResource(completion.tileTitle)
    SettingsGroup(listOf(Unit), itemKey = { "completion" }) {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.rowHorizontal).testTag("privileged_setup_completion"),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.contentGap)) {
            Text(stringResource(R.string.access_success_title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.access_success_message, tile), style = MaterialTheme.typography.bodyMedium)
            if (completion.tileAdded == false) Text(stringResource(R.string.access_tile_not_added),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val buttons = Modifier.fillMaxWidth()
            AppButton(stringResource(R.string.access_back_to_tile, tile), completion.onBackToTile, buttons)
            completion.onAddTile?.let { add ->
                AppButton(stringResource(if (completion.tileAdded == true) R.string.access_tile_added else R.string.access_add_tile),
                    add, buttons, style = AppButtonStyle.Secondary, enabled = completion.tileAdded != true)
            }
        }
    }
}

/** Only the step the current failure asks for, inside the chosen method. */
@Composable
private fun NextStep(state: PrivilegedAccessState, actions: PrivilegedAccessActions) {
    val failure = state.failure
    if (state.checking || failure == null || state.method == null) return
    val buttons = Modifier.fillMaxWidth()
    Column(Modifier.padding(horizontal = AppSpacing.rowHorizontal).padding(bottom = AppSpacing.rowVertical),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.contentGap)) {
        when (failure) {
            PrivilegedFailure.ShizukuStopped -> {
                AppButton(stringResource(R.string.privileged_open_shizuku), actions.onOpenShizuku, buttons)
                AppButton(stringResource(R.string.privileged_shizuku_guide), actions.onShizukuGuide, buttons,
                    style = AppButtonStyle.Text)
            }
            PrivilegedFailure.ShizukuPermission ->
                AppButton(stringResource(R.string.access_allow_shizuku), actions.onRequestShizukuPermission, buttons)
            else -> AppButton(stringResource(R.string.access_check_again), actions.onCheck, buttons,
                style = AppButtonStyle.Secondary)
        }
    }
}

/** What a tile page shows while its access or its own control fails, with the action that helps. */
class PrivilegedWarningActions(
    val onSetUp: () -> Unit,
    val onOpenShizuku: () -> Unit,
    val onRequestShizukuPermission: () -> Unit,
    val onCheck: () -> Unit
)

/** Counterpart of the missing-permission card on the DNS and USB pages, with a failure-specific action. */
@Composable
fun PrivilegedAccessWarningCard(failure: PrivilegedFailure, actions: PrivilegedWarningActions, modifier: Modifier = Modifier) {
    val title = when (failure) {
        PrivilegedFailure.Unsupported -> R.string.access_unsupported_title
        PrivilegedFailure.VerificationFailed -> R.string.access_not_confirmed_title
        else -> R.string.privileged_warning_title
    }
    val (label, action) = when (failure) {
        PrivilegedFailure.SetupRequired -> R.string.privileged_setup_action to actions.onSetUp
        PrivilegedFailure.ShizukuStopped -> R.string.privileged_open_shizuku to actions.onOpenShizuku
        PrivilegedFailure.ShizukuPermission -> R.string.access_allow_shizuku to actions.onRequestShizukuPermission
        PrivilegedFailure.VerificationFailed -> R.string.access_check_state to actions.onCheck
        PrivilegedFailure.RootDenied, PrivilegedFailure.ConnectionFailed, PrivilegedFailure.TimedOut ->
            R.string.access_check_again to actions.onCheck
        // Nothing the user can set up: the page explains the device instead.
        PrivilegedFailure.Unsupported -> null to null
    }
    if (label != null && action != null) {
        SettingsWarningCard(stringResource(title), stringResource(failure.message()), stringResource(label), action,
            modifier.testTag("privileged_warning"))
    } else {
        SettingsGroup(listOf(Unit), itemKey = { "unsupported" }, modifier = modifier.testTag("privileged_warning")) {
            Column(Modifier.fillMaxWidth().padding(AppSpacing.rowHorizontal),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.contentGap)) {
                Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(failure.message()), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
