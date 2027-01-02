package com.rbn.qtsettings.feature.keepscreenon.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.DialogProperties
import com.rbn.qtsettings.R
import com.rbn.qtsettings.core.designsystem.AppButton
import com.rbn.qtsettings.core.designsystem.AppButtonStyle
import com.rbn.qtsettings.core.designsystem.AppDialog
import com.rbn.qtsettings.core.designsystem.AppTextField
import com.rbn.qtsettings.core.designsystem.ReorderableColumn
import com.rbn.qtsettings.core.designsystem.ReorderableItem
import com.rbn.qtsettings.core.designsystem.SettingsEntryDetail
import com.rbn.qtsettings.core.designsystem.SettingsEntryMenu
import com.rbn.qtsettings.core.designsystem.SettingsEntryRow
import com.rbn.qtsettings.core.designsystem.SettingsErrorText
import com.rbn.qtsettings.core.designsystem.SettingsHintText
import com.rbn.qtsettings.core.designsystem.SettingsListHeader
import com.rbn.qtsettings.core.designsystem.SettingsPage
import com.rbn.qtsettings.core.designsystem.SettingsSection
import com.rbn.qtsettings.core.designsystem.SettingsSortOption
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnSettings
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnTimeout
import com.rbn.qtsettings.feature.keepscreenon.domain.keepScreenOnDurationOf
import com.rbn.qtsettings.feature.keepscreenon.domain.key

internal const val KEEP_SCREEN_ON_ADD_TIMEOUT_TAG = "keep_screen_on_add_timeout"
internal const val KEEP_SCREEN_ON_SORT_MENU_TAG = "keep_screen_on_sort_menu_button"
internal const val KEEP_SCREEN_ON_SORT_LENGTH_TAG = "keep_screen_on_sort_length"
internal const val KEEP_SCREEN_ON_SORT_MANUAL_TAG = "keep_screen_on_sort_manual"
internal fun keepScreenOnTimeoutActionsTag(duration: KeepScreenOnDuration) = "keep_screen_on_timeout_actions_${duration.key}"
internal fun keepScreenOnTimeoutDeleteTag(duration: KeepScreenOnDuration) = "keep_screen_on_timeout_delete_${duration.key}"

/** The timeouts the tile walks through, built from the same list pieces as the DNS providers page. */
@Composable
fun KeepScreenOnTimeoutsScreen(
    settings: KeepScreenOnSettings,
    session: KeepScreenOnState,
    onAction: (KeepScreenOnAction) -> Unit,
    onReorder: (List<KeepScreenOnDuration>) -> Boolean
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    SettingsPage(bottomAction = {
        AppButton(
            stringResource(R.string.keep_screen_on_add_timeout), { adding = true },
            Modifier.fillMaxWidth().testTag(KEEP_SCREEN_ON_ADD_TIMEOUT_TAG),
            enabled = settings.canAddTimeout, style = AppButtonStyle.Secondary, icon = Icons.Filled.Add
        )
    }) {
        SettingsSection(
            title = stringResource(R.string.keep_screen_on_cycle_title),
            description = stringResource(R.string.keep_screen_on_cycle_explanation)
        ) {}
        SettingsSection {
            SettingsListHeader(
                title = stringResource(R.string.keep_screen_on_timeouts_list_title),
                sortDescription = stringResource(R.string.keep_screen_on_sort_content_description),
                options = listOf(
                    SettingsSortOption(true, stringResource(R.string.list_sort_manual),
                        Icons.Filled.DragHandle, KEEP_SCREEN_ON_SORT_MANUAL_TAG),
                    SettingsSortOption(false, stringResource(R.string.keep_screen_on_sort_by_length),
                        Icons.AutoMirrored.Filled.Sort, KEEP_SCREEN_ON_SORT_LENGTH_TAG)
                ),
                selected = settings.manualOrder,
                onSelected = { onAction(KeepScreenOnAction.ManualOrder(it)) },
                menuTestTag = KEEP_SCREEN_ON_SORT_MENU_TAG
            )
            if (settings.manualOrder) SettingsHintText(stringResource(R.string.keep_screen_on_manual_reorder_hint))
            // The rows bring their own gaps, so they sit in one column of their own.
            Column {
                ReorderableColumn(
                    items = settings.timeouts,
                    key = { it.duration.key.toString() },
                    reorderEnabled = settings.manualOrder,
                    defaultRowHeight = AppSpacing.rowMinHeight,
                    onOrderCommitted = { keys -> onReorder(keys.mapNotNull { keepScreenOnDurationOf(it.toInt()) }) }
                ) { timeout, _, reorder ->
                    KeepScreenOnTimeoutRow(timeout, session.active == timeout.duration, reorder, onAction)
                }
            }
            if (settings.cycle.isEmpty()) SettingsErrorText(stringResource(R.string.keep_screen_on_no_timeouts))
        }
    }
    if (adding) KeepScreenOnTimeoutDialog(
        existing = settings.timeouts.map { it.duration },
        onDismiss = { adding = false },
        onSave = { minutes ->
            onAction(KeepScreenOnAction.AddTimeout(minutes))
            adding = false
        }
    )
}

@Composable
private fun KeepScreenOnTimeoutRow(
    timeout: KeepScreenOnTimeout,
    running: Boolean,
    reorder: ReorderableItem,
    onAction: (KeepScreenOnAction) -> Unit
) {
    val duration = timeout.duration
    val label = duration.label()
    val unlimited = duration == KeepScreenOnDuration.Unlimited
    SettingsEntryRow(
        title = label,
        icon = if (unlimited) Icons.Outlined.AllInclusive else Icons.Outlined.Timer,
        checked = timeout.inCycle,
        onCheckedChange = { onAction(KeepScreenOnAction.SetInCycle(duration, it)) },
        isActive = running,
        activeLabel = stringResource(R.string.keep_screen_on_running),
        reorder = reorder,
        reorderDescription = stringResource(R.string.keep_screen_on_reorder_timeout, label),
        menu = {
            SettingsEntryMenu(
                stringResource(R.string.keep_screen_on_timeout_actions, label), key = duration,
                modifier = Modifier.testTag(keepScreenOnTimeoutActionsTag(duration))
            ) {
                Item(
                    stringResource(if (running) R.string.keep_screen_on_running else R.string.keep_screen_on_start),
                    Icons.Outlined.PlayCircle, { onAction(KeepScreenOnAction.Start(duration)) }, enabled = !running
                )
                // Unlimited is always kept so the tile can stay on; it can only leave the cycle.
                if (duration is KeepScreenOnDuration.Minutes) {
                    Divider()
                    Item(
                        stringResource(R.string.button_delete), Icons.Filled.Delete,
                        { onAction(KeepScreenOnAction.RemoveTimeout(duration)) },
                        Modifier.testTag(keepScreenOnTimeoutDeleteTag(duration)), destructive = true
                    )
                }
            }
        },
        details = if (unlimited) {
            { SettingsEntryDetail(stringResource(R.string.keep_screen_on_unlimited_summary)) }
        } else null
    )
}

/** Minutes only: hours read naturally from the list once saved ("1 h 30 min"). */
@Composable
private fun KeepScreenOnTimeoutDialog(existing: List<KeepScreenOnDuration>, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val minutes = draft.trim().toIntOrNull()
    val error = when {
        draft.isBlank() -> null
        minutes == null || minutes !in 1..KeepScreenOnDuration.MAX_MINUTES ->
            stringResource(R.string.keep_screen_on_timeout_range_error, KeepScreenOnDuration.MAX_MINUTES)
        KeepScreenOnDuration.Minutes(minutes) in existing -> stringResource(R.string.keep_screen_on_timeout_duplicate_error)
        else -> null
    }
    AppDialog(
        title = stringResource(R.string.keep_screen_on_add_timeout),
        onDismissRequest = onDismiss,
        confirmLabel = stringResource(R.string.keep_screen_on_add),
        onConfirm = { minutes?.let(onSave) },
        dismissLabel = stringResource(android.R.string.cancel),
        confirmEnabled = minutes != null && error == null,
        // Same compact input window as the revert delay dialog.
        properties = DialogProperties(decorFitsSystemWindows = true)
    ) {
        AppTextField(
            value = draft, onValueChange = { draft = it },
            label = stringResource(R.string.keep_screen_on_minutes_label),
            supportingText = stringResource(R.string.keep_screen_on_timeout_range, KeepScreenOnDuration.MAX_MINUTES),
            errorText = error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true
        )
    }
}
