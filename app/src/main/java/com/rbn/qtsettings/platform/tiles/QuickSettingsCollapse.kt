package com.rbn.qtsettings.platform.tiles

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService

internal fun TileService.collapseQuickSettings() {
    // An activity launch from the locked shade can trigger an unlock prompt.
    if (isLocked) return
    launchAndCollapse(Intent(this, CloseQuickSettingsActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@SuppressLint("StartActivityAndCollapseDeprecated") // The Intent overload is required below API 34.
internal fun TileService.launchAndCollapse(intent: Intent) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(intent)
    }
}

/** Gives TileService an activity to launch when the tap only needs to close the shade. */
class CloseQuickSettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
