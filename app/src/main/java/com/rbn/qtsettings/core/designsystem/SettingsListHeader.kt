package com.rbn.qtsettings.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

/** One way to order a list; [testTag] names its menu entry. */
class SettingsSortOption<T>(val value: T, val label: String, val icon: ImageVector, val testTag: String)

/**
 * The heading of a user-managed list with its sort menu. The button shows the icon of the order in
 * use, so the page says how the list is sorted without opening the menu.
 */
@Composable
fun <T> SettingsListHeader(
    title: String,
    sortDescription: String,
    options: List<SettingsSortOption<T>>,
    selected: T,
    onSelected: (T) -> Unit,
    menuTestTag: String,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        Box {
            IconButton(onClick = { expanded = true }, modifier = Modifier.testTag(menuTestTag)) {
                Icon(
                    options.firstOrNull { it.value == selected }?.icon ?: options.first().icon,
                    contentDescription = sortDescription
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        leadingIcon = { Icon(option.icon, contentDescription = null) },
                        trailingIcon = {
                            if (option.value == selected) Icon(Icons.Filled.Check, contentDescription = null)
                        },
                        onClick = {
                            expanded = false
                            onSelected(option.value)
                        },
                        modifier = Modifier.testTag(option.testTag)
                    )
                }
            }
        }
    }
}
