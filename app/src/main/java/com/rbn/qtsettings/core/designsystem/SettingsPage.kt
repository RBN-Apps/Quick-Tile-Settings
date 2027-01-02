package com.rbn.qtsettings.core.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.rbn.qtsettings.core.designsystem.theme.AppSpacing

/** The scroll position and window bounds of the page a list sits in, so a dragged row can scroll it. */
@Stable
class SettingsPageScroll internal constructor(val state: ScrollState) {
    var viewport: Rect? by mutableStateOf(null)
        internal set
}

/** Set by [SettingsPage]; null outside one, where a list simply does not auto-scroll. */
val LocalSettingsPageScroll = compositionLocalOf<SettingsPageScroll?> { null }

/** The margins every settings page keeps to the screen edge; a feature root wraps its pages in it. */
@Composable
fun SettingsPageFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().padding(horizontal = AppSpacing.pageHorizontal, vertical = AppSpacing.pageVertical),
        content = content
    )
}

/**
 * One settings page: sections scroll with the same gap on every page, and [bottomAction] stays
 * pinned below them, for the one action a list page keeps in reach ("Add …").
 */
@Composable
fun SettingsPage(
    modifier: Modifier = Modifier,
    bottomAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    val scroll = remember(scrollState) { SettingsPageScroll(scrollState) }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(AppSpacing.contentGap)) {
        CompositionLocalProvider(LocalSettingsPageScroll provides scroll) {
            Column(
                Modifier.weight(1f)
                    .onGloballyPositioned { scroll.viewport = it.boundsInWindow() }
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap),
                content = content
            )
        }
        bottomAction?.invoke()
    }
}
