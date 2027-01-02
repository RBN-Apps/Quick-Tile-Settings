package com.rbn.qtsettings.platform.keepscreenon

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import com.rbn.qtsettings.feature.keepscreenon.domain.ScreenOnKeeper
import com.rbn.qtsettings.services.KeepScreenOnService

/**
 * Starts the foreground service once per session. A running service follows the controller's state
 * by itself, including the end of the session, so switching timeouts never asks Android for a second
 * foreground start and stopping never races a restart.
 */
class AndroidScreenOnKeeper(context: Context) : ScreenOnKeeper {
    private val context = context.applicationContext

    override fun hold(state: KeepScreenOnState): Boolean {
        if (KeepScreenOnService.running) return true
        return try {
            ContextCompat.startForegroundService(context, Intent(context, KeepScreenOnService::class.java))
            true
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException on Android 12+, or a background start below.
            Log.w(TAG, "Keep screen on could not start its foreground service", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Keep screen on could not start its foreground service", e)
            false
        }
    }

    private companion object {
        const val TAG = "KeepScreenOn"
    }
}
