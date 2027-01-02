package com.rbn.qtsettings.feature.keepscreenon.presentation

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnDuration
import java.util.Locale

/** "5 min", "1 h 30 min" or "Unlimited"; shared by the page, the tile and the notification. */
fun KeepScreenOnDuration.label(resources: Resources): String = when (this) {
    KeepScreenOnDuration.Unlimited -> resources.getString(R.string.keep_screen_on_unlimited)
    is KeepScreenOnDuration.Minutes -> {
        val hours = value / 60
        val minutes = value % 60
        when {
            hours == 0 -> resources.getString(R.string.keep_screen_on_duration_minutes, minutes)
            minutes == 0 -> resources.getString(R.string.keep_screen_on_duration_hours, hours)
            else -> resources.getString(R.string.keep_screen_on_duration_hours_minutes, hours, minutes)
        }
    }
}

@Composable
fun KeepScreenOnDuration.label(): String = label(LocalResources.current)

/**
 * A countdown such as "4:59" or "1:04:59". Rounded up, so "0:00" never shows while the screen is
 * still held and the first second after a tap reads as the full timeout.
 */
fun formatKeepScreenOnRemaining(millis: Long): String {
    val totalSeconds = (millis.coerceAtLeast(0) + 999) / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        else String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}
