package com.rbn.qtsettings.services

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rbn.qtsettings.MainActivity
import com.rbn.qtsettings.QuickTileSettingsApplication
import com.rbn.qtsettings.R
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnController
import com.rbn.qtsettings.feature.keepscreenon.domain.KeepScreenOnState
import com.rbn.qtsettings.feature.keepscreenon.presentation.label
import com.rbn.qtsettings.platform.keepscreenon.KeepScreenOnNotificationChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the screen on for the controller's session: a screen wake lock, the notification Android
 * requires for it, and the screen-off signal for "turn off when locked". The session itself and
 * its timer belong to [KeepScreenOnController]; this service only follows it.
 */
class KeepScreenOnService : Service() {
    private lateinit var controller: KeepScreenOnController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var foreground = false
    /** Set once this instance has decided to go, so a session started meanwhile is not its business. */
    private var leaving = false
    private val token = Any()

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> controller.onScreenOff()
                Intent.ACTION_SCREEN_ON -> controller.checkExpiry()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        current = token
        controller = (application as QuickTileSettingsApplication).container.keepScreenOn
        KeepScreenOnNotificationChannel.ensure(this)
        ContextCompat.registerReceiver(this, screenReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) },
            ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch { controller.state.collect(::follow) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Fulfil the foreground contract first, even when the session ended before we got here.
        enterForeground(controller.state.value)
        if (intent?.action == ACTION_STOP) controller.stop()
        if (!controller.state.value.isActive) leave()
        // A restarted process has no session to restore; never come back on our own.
        return START_NOT_STICKY
    }

    private fun follow(state: KeepScreenOnState) {
        if (leaving) return
        if (!state.isActive) {
            // Stopping before startForeground() would crash the app; onStartCommand leaves instead.
            if (foreground) leave()
        } else {
            holdWakeLock(state)
            if (foreground) notificationManager().notify(NOTIFICATION_ID, notification(state))
        }
        TileService.requestListeningState(this, ComponentName(this, KeepScreenOnTileService::class.java))
    }

    private fun enterForeground(state: KeepScreenOnState) {
        // Before Android 14 there is no special-use type; 0 lets the manifest speak for itself.
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(state), type)
        foreground = true
    }

    /**
     * SCREEN_BRIGHT is deprecated in favour of FLAG_KEEP_SCREEN_ON, which only works for a visible
     * window. A tile has none, so this remains the way to keep the screen on from the background.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("WakelockTimeout") // Unlimited sessions end on a tap, on lock or with the process.
    private fun holdWakeLock(state: KeepScreenOnState) {
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, WAKE_LOCK_TAG)
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }
        // A timed lock also expires on its own, should the controller's timer ever be late.
        val remaining = state.remainingMillis(SystemClock.elapsedRealtime())
        if (remaining == null) lock.acquire() else lock.acquire(remaining + WAKE_LOCK_GRACE_MILLIS)
    }

    /** Hands over at once: a tap right after this starts a fresh service instead of reusing this one. */
    private fun leave() {
        leaving = true
        if (current === token) current = null
        releaseWakeLock()
        stopSelf()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun notification(state: KeepScreenOnState): Notification {
        // Own request code: the monitoring notifications open the same activity without the extra.
        val open = PendingIntent.getActivity(this, NOTIFICATION_ID,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, KeepScreenOnTileService::class.java.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, KeepScreenOnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val remaining = state.remainingMillis(SystemClock.elapsedRealtime())
        val builder = NotificationCompat.Builder(this, KeepScreenOnNotificationChannel.ID)
            .setSmallIcon(R.drawable.ic_keep_screen_on_active)
            .setContentTitle(getString(R.string.keep_screen_on_notification_title))
            .setContentText(when {
                state.active == null -> getString(R.string.off_state)
                remaining == null -> getString(R.string.keep_screen_on_notification_unlimited)
                else -> getString(R.string.keep_screen_on_notification_timed, state.active.label(resources))
            })
            .setContentIntent(open)
            .addAction(0, getString(R.string.keep_screen_on_turn_off), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (remaining != null) {
            // The system draws the countdown, so the notification is not reposted every second.
            builder.setWhen(System.currentTimeMillis() + remaining)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }
        return builder.build()
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (current === token) current = null
        unregisterReceiver(screenReceiver)
        scope.cancel()
        releaseWakeLock()
        // Stopped by Android rather than by the session ending: the screen is no longer held.
        if (!leaving) controller.stop()
        super.onDestroy()
    }

    companion object {
        /** Main-thread only, like every caller of [KeepScreenOnController]. */
        private var current: Any? = null
        val running: Boolean get() = current != null
        private const val NOTIFICATION_ID = 3001
        private const val ACTION_STOP = "com.rbn.qtsettings.action.KEEP_SCREEN_ON_STOP"
        private const val WAKE_LOCK_TAG = "qtsettings:keep_screen_on"
        private const val WAKE_LOCK_GRACE_MILLIS = 5_000L
    }
}
