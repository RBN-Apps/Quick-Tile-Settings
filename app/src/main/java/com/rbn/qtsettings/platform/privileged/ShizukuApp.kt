package com.rbn.qtsettings.platform.privileged

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.widget.Toast
import com.rbn.qtsettings.R

/** The Shizuku manager app is the only place where Shizuku is started; this app can only send users there. */
object ShizukuApp {
    private const val PACKAGE = "moe.shizuku.privileged.api"
    private const val GUIDE = "https://shizuku.rikka.app/guide/setup/"

    /** The manager's launcher entry, or null when Shizuku is not installed. */
    fun launchIntent(context: Context): Intent? = context.packageManager.getLaunchIntentForPackage(PACKAGE)

    /** Opens the manager, or its setup guide when it is not installed. */
    fun open(activity: Activity) {
        val launch = launchIntent(activity)
        if (launch == null) openGuide(activity) else activity.startActivity(launch)
    }

    fun openGuide(activity: Activity) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, GUIDE.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.privileged_no_browser, Toast.LENGTH_LONG).show()
        }
    }
}
