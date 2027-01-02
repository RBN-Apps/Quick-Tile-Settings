package com.rbn.qtsettings.core.designsystem

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R

/**
 * What the system reports for a tile right now. [icon] is the glyph the tile itself shows for that
 * state, [detail] the line under it (a hostname, the time left). [actionLabel] says where a tap
 * leads; null leaves the row a plain readout for screen readers.
 */
class TileStatus(
    val title: String,
    val icon: Painter,
    val detail: String? = null,
    val actionLabel: String? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/** A sub-page of a tile's settings. [status] is the one value worth reading without opening it. */
class TileCategory(
    val title: String,
    val icon: ImageVector,
    val summary: String,
    val status: String? = null,
    val onClick: () -> Unit
)

/** Android 13's request to place the tile; [added] is null until the user has answered it. */
class TileAddAction(val added: Boolean?, val onAdd: () -> Unit)

/**
 * Remembers the answer to the add-tile request across rotation. [request] is null where the system
 * has no such request, and then there is nothing to offer.
 */
@Composable
fun rememberTileAddAction(request: (((Boolean) -> Unit) -> Unit)?): TileAddAction? {
    var added by rememberSaveable { mutableStateOf<Boolean?>(null) }
    return request?.let { add -> TileAddAction(added) { add { added = it } } }
}

/**
 * The first page of every tile: the live state, then one row per settings category, then the rows
 * all tiles share (shortcut actions, require unlock, add the tile). A tile only supplies its state
 * and its categories, so the pages cannot drift apart.
 *
 * [explanation] is for a setting whose name does not explain itself; [header] is for a warning that
 * belongs to this tile alone.
 */
@Composable
fun TileOverviewPage(
    status: TileStatus,
    categories: List<TileCategory>,
    requireUnlock: Boolean,
    onRequireUnlock: (Boolean) -> Unit,
    onShortcuts: () -> Unit,
    modifier: Modifier = Modifier,
    explanation: String? = null,
    addTile: TileAddAction? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null
) {
    SettingsPage(modifier) {
        header?.invoke(this)
        SettingsGroup(items = listOfNotNull(StatusItem, explanation), itemKey = { it }) { item ->
            if (item === StatusItem) SettingsStatusRow(
                status.title, status.icon,
                status = status.detail,
                stateLabel = stringResource(R.string.status_current_state),
                // Only offer the tap while it can happen; TalkBack must not announce a dead action.
                actionLabel = status.actionLabel.takeIf { status.enabled },
                // The detail line comes and goes with the state, so every tile reserves it.
                reserveStatusLine = true,
                enabled = status.enabled,
                onClick = status.onClick
            ) else SettingsInfoRow(item as String)
        }
        val rows = categories + listOfNotNull(StandardRow.Shortcuts, StandardRow.RequireUnlock,
            StandardRow.AddTile.takeIf { addTile != null })
        SettingsGroup(items = rows, itemKey = { (it as? TileCategory)?.title ?: it }) { row ->
            when (row) {
                is TileCategory -> SettingsNavigationRow(
                    row.title, row.icon, row.onClick, summary = row.summary, status = row.status
                )
                StandardRow.Shortcuts -> SettingsNavigationRow(
                    stringResource(R.string.shortcut_settings_title), Icons.AutoMirrored.Outlined.Shortcut,
                    onShortcuts, summary = stringResource(R.string.shortcut_menu_summary)
                )
                StandardRow.RequireUnlock -> SettingsSwitchRow(
                    stringResource(R.string.setting_require_unlock), requireUnlock, onRequireUnlock,
                    summary = stringResource(R.string.setting_require_unlock_desc), icon = Icons.Outlined.Lock
                )
                StandardRow.AddTile -> SettingsNavigationRow(
                    stringResource(R.string.tile_add_title), Icons.Outlined.AddCircleOutline,
                    { addTile?.onAdd?.invoke() },
                    summary = stringResource(R.string.tile_add_summary),
                    status = if (addTile?.added == true) stringResource(R.string.onboarding_tile_added) else null,
                    enabled = addTile?.added != true
                )
            }
        }
    }
}

private val StatusItem = Any()
private enum class StandardRow { Shortcuts, RequireUnlock, AddTile }
