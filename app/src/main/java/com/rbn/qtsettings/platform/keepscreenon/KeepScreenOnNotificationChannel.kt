package com.rbn.qtsettings.platform.keepscreenon

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.rbn.qtsettings.R

/**
 * The channel of the notification Android requires while the screen is kept on. Users who do
 * not want to see it can turn the channel off; the screen is still kept on.
 */
object KeepScreenOnNotificationChannel {
    const val ID = "keep_screen_on"

    fun ensure(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(ID, context.getString(R.string.keep_screen_on_channel_name),
                NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.keep_screen_on_channel_description)
                setShowBadge(false)
            })
    }

    /** Created first, so the settings page exists even before the screen was ever kept on. */
    fun openSettings(context: Context) {
        ensure(context)
        val channel = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, ID)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(channel)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
