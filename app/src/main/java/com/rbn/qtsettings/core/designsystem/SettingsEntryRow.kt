package com.rbn.qtsettings.core.designsystem

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing

/**
 * One entry of a user-managed list inside a [ReorderableColumn], such as a DNS provider or a
 * Keep screen on timeout. The check box selects it for the tile cycle, the badge marks the entry in use,
 * the handle appears while the list is sorted by hand, and [menu] holds what else the entry offers.
 * [details] are the lines under the title; build them with [SettingsEntryDetail].
 */
@Composable
fun SettingsEntryRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isActive: Boolean,
    activeLabel: String,
    reorder: ReorderableItem,
    reorderDescription: String,
    menu: @Composable () -> Unit,
    minHeight: Dp = AppSpacing.rowMinHeight,
    emphasizedTitle: Boolean = false,
    details: (@Composable ColumnScope.() -> Unit)? = null
) {
    // Keep the actions menu separate while drawing the toggle feedback across the whole card.
    val toggleInteractionSource = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = reorder.containerModifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(reorder.measureModifier)
            .indication(toggleInteractionSource, LocalIndication.current)
    ) {
        Row(
            Modifier
                .weight(1f)
                .toggleable(
                    value = checked,
                    role = Role.Checkbox,
                    interactionSource = toggleInteractionSource,
                    indication = null,
                    onValueChange = onCheckedChange
                )
                .padding(start = AppSpacing.rowHorizontal, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AppSpacing.iconSize)
            )
            Spacer(Modifier.width(AppSpacing.rowGap))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (emphasizedTitle) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isActive) {
                        Spacer(Modifier.width(AppSpacing.textGap))
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = activeLabel,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(AppSpacing.badgeSize)
                        )
                    }
                }
                if (details != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.textGap), content = details)
                }
            }
            // One interaction owner for touch, keyboard and accessibility.
            Checkbox(checked = checked, onCheckedChange = null)
        }
        if (reorder.reorderEnabled) ReorderDragHandle(reorder, reorderDescription)
        menu()
    }
}

/** A line under an entry's title, such as a hostname. */
@Composable
fun SettingsEntryDetail(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Builds the entries of a [SettingsEntryMenu]; each one closes the menu before it runs. */
class SettingsEntryMenuScope internal constructor(private val dismiss: () -> Unit) {
    @Composable
    fun Item(
        text: String,
        icon: ImageVector,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        /** Removes the entry; shown in the error color. */
        destructive: Boolean = false
    ) {
        DropdownMenuItem(
            text = {
                if (destructive) Text(text, color = MaterialTheme.colorScheme.error) else Text(text)
            },
            leadingIcon = {
                if (destructive) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                else Icon(icon, contentDescription = null)
            },
            enabled = enabled,
            onClick = {
                dismiss()
                onClick()
            },
            modifier = modifier
        )
    }

    /** Sets the entry's own actions (info, edit, delete) apart from "use now". */
    @Composable
    fun Divider() = HorizontalDivider()
}

/** The overflow menu at the end of a [SettingsEntryRow]. [key] resets it when the row shows another entry. */
@Composable
fun SettingsEntryMenu(
    description: String,
    key: Any?,
    modifier: Modifier = Modifier,
    content: @Composable SettingsEntryMenuScope.() -> Unit
) {
    var expanded by remember(key) { mutableStateOf(false) }
    val scope = remember(key) { SettingsEntryMenuScope { expanded = false } }
    Box {
        IconButton(onClick = { expanded = true }, modifier = modifier) {
            Icon(Icons.Filled.MoreVert, contentDescription = description)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { scope.content() }
    }
}

/** A small label under an entry's title that sets a kind of entry apart, such as "Custom". */
@Composable
fun SettingsEntryBadge(text: String) {
    Badge(
        containerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
