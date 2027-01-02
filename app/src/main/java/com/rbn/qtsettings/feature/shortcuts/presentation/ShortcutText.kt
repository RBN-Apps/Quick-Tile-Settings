package com.rbn.qtsettings.feature.shortcuts.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import com.rbn.qtsettings.feature.keepscreenon.presentation.label

internal sealed interface ShortcutText {
    data class Resource(val id: Int) : ShortcutText
    data class Value(val text: String) : ShortcutText
    /** A Keep screen on timeout's name, such as "10 min". */
    data class KeepScreenOnLabel(val duration: KeepScreenOnDuration) : ShortcutText
    /** What a Keep screen on timeout does, in the words of the tile's long-press dialog. */
    data class KeepScreenOnTimed(val duration: KeepScreenOnDuration) : ShortcutText
}

@Composable
internal fun ShortcutText.resolve(): String = when (this) {
    is ShortcutText.Resource -> stringResource(id)
    is ShortcutText.Value -> text
    is ShortcutText.KeepScreenOnLabel -> duration.label()
    is ShortcutText.KeepScreenOnTimed -> stringResource(R.string.keep_screen_on_quick_action_timed, duration.label())
}
