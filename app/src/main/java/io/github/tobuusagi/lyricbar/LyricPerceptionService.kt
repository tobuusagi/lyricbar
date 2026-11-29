package io.github.tobuusagi.lyricbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Perception foreground service (§5.6 option A: one silent minimized
 * notification; IMPORTANCE_LOW, no badge, removed when the service stops).
 *
 * foregroundServiceType=specialUse + PROPERTY_SPECIAL_USE_FGS_SUBTYPE are
 * declared in the manifest (targetSdk 34 requirement).
 *
 * Ordering is fixed: whoever resumes playback MUST show the window first and
 * only then start this service (see [PlaybackResumer]). This service also
 * drives the 30-minute idle stop via [ServiceLifecycle].
 */
class LyricPerceptionService : Service() {

    companion object {
        const val CHANNEL_ID = "lyric_sync"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "io.github.tobuusagi.lyricbar.START"
        const val ACTION_STOP = "io.github.tobuusagi.lyricbar.STOP"

        fun start(context: Context) {
            val intent = Intent(context, LyricPerceptionService::class.java)
                .setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(
                Intent(context, LyricPerceptionService::class.java).setAction(ACTION_STOP),
            )
        }
    }

    private val lifecycle = ServiceLifecycle()
    private lateinit var overlay: OverlayWindow
    private lateinit var settings: SettingsRepository
    private lateinit var watcher: SessionWatcher
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            // fix-2: continuous playback must refresh the idle timer, or a
            // long session would be stopped at 30 minutes despite being active.
            if (watcher.playingSessions().isNotEmpty()) {
                lifecycle.onPlaybackActive()
            }
            if (lifecycle.onTick()) {
                stopSelf()
                return
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        overlay = OverlayHost.get(this)
        watcher = SessionWatcher(this)
        AutoResumeHook.attach(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        ensureChannel()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.fgs_title))
            .setContentText(getString(R.string.fgs_text))
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        lifecycle.onPlaybackActive()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000)
        return START_STICKY
    }

    /** Pause path: hide the window, keep the service (resume re-shows instantly). */
    fun onPlaybackPaused() {
        lifecycle.onPlaybackPaused()
        overlay.hide()
    }

    /** Resume path used together with [PlaybackResumer]: window first. */
    fun onPlaybackResumed() {
        lifecycle.onPlaybackActive()
        overlay.show(settings.showOnLockScreen)
    }

    private fun shutdown() {
        handler.removeCallbacks(ticker)
        lifecycle.onServiceStopped()
        overlay.hide()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.fgs_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                },
            )
        }
    }
}
