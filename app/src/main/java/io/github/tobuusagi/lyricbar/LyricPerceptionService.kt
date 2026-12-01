package io.github.tobuusagi.lyricbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.tobuusagi.lyricbar.model.LyricSource
import io.github.tobuusagi.lyricbar.model.ParsedLyrics
import io.github.tobuusagi.lyricbar.render.LyricRender
import io.github.tobuusagi.lyricbar.render.WordLyricView
import io.github.tobuusagi.lyricbar.source.LyricRepository

/**
 * Perception foreground service (§5.6 option A: one silent minimized
 * notification; IMPORTANCE_LOW, no badge, removed when the service stops).
 *
 * Ticks every 500ms on the main thread but only computes position/line and
 * posts to the view: all parsing and network run in [LyricRepository]'s
 * background thread. Duration is never used (always 0 from the provider).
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
    private lateinit var wordView: WordLyricView
    private lateinit var settings: SettingsRepository
    private lateinit var watcher: SessionWatcher
    private lateinit var repository: LyricRepository
    private val tracker = PositionTracker { SystemClock.elapsedRealtime() }
    private var currentLyrics: ParsedLyrics? = null
    private var currentKey: String? = null
    private var lastPlaying: Boolean? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        wordView = WordLyricView(this)
        overlay = OverlayWindow(this, object : LyricRenderer {
            override fun contentView() = wordView
            override fun showPlaceholder(text: String) {
                wordView.showLine(
                    io.github.tobuusagi.lyricbar.model.LyricLine(text, 0L, null, emptyList()),
                    0L,
                )
            }
            override fun showLines(lines: List<io.github.tobuusagi.lyricbar.model.LyricLine>?, positionMs: Long) {
                wordView.showLine(lines?.let { wordView.lineAt(it, positionMs) }, positionMs)
            }
            override fun clear() = wordView.showLine(null, 0L)
        })
        watcher = SessionWatcher(this)
        repository = LyricRepository(applicationContext)
        AutoResumeHook.attach(this)
    }

    private fun fallbackLine(): String? =
        LyricNotificationListener.lastFallbackLine?.takeIf {
            SystemClock.elapsedRealtime() - it.second < 30_000
        }?.first

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        ensureChannel()
        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setContentTitle(getString(R.string.fgs_title))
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
        handler.post(ticker)
        Log.i(LyricDiag.TAG, "service start action=${intent?.action}")
        return START_STICKY
    }

    private val gate = ResolveGate()
    private var lastRawPos: Long? = null
    private var tickCount = 0L
    private var lastPkg: String? = null
    private var wasIdle = true

    /**
     * Display routing (0.3.3): the accessibility overlay is used only when
     * its host exists AND its window is really attached (judged by
     * isAttached, never by mere host presence — that stranded both windows
     * detached when addView silently failed). Otherwise fall back to the
     * local window so one of the two always shows.
     */
    private var lastRouteKey: String? = null

    private fun stageView(): WordLyricView = try {
        A11yOverlay.host?.view() ?: wordView
    } catch (_: Exception) {
        wordView
    }

    private fun stageShow(visible: Boolean) {
        val host = A11yOverlay.host
        var attached = false
        if (host != null) {
            overlay.hide()
            try {
                host.setVisible(visible, settings.showOnLockScreen)
                attached = host.isAttached()
            } catch (e: Exception) {
                Log.i(LyricDiag.TAG, "route=a11y fail ${e.javaClass.simpleName}")
            }
            if (!attached) {
                Log.i(LyricDiag.TAG, "route=a11y not-attached fallback=local")
            }
        }
        if (!attached) {
            if (visible) overlay.show(settings.showOnLockScreen) else overlay.hide()
        }
        val route = LyricRender.pickRoute(host != null, attached)
        val key = "$route:$visible"
        if (key != lastRouteKey) {
            lastRouteKey = key
            Log.i(LyricDiag.TAG, "route=$route visible=$visible")
        }
    }

    private fun tick() {
        val controllers = watcher.playingSessions()
        val coneplayer = controllers.filter { controller ->
            LyricNotificationListener.shouldObserve(controller.packageName)
        }
        if (coneplayer.isEmpty()) {
            if (controllers.isNotEmpty()) {
                Log.i(LyricDiag.TAG, "skip non-coneplayer sessions")
            }
            if (!wasIdle) {
                Log.i(LyricDiag.TAG, "idle no-session")
                wasIdle = true
            }
            lifecycle.onNoActivePlayback()
            if (lifecycle.onTick()) {
                stopSelf()
                return
            }
            stageShow(false)
            LyricDiag.reset()
            StripRequest.active = false
            return
        }
        val controller = coneplayer[0]
        val pkg = controller.packageName
        if (pkg != lastPkg || wasIdle) {
            Log.i(LyricDiag.TAG, "session pkg=$pkg")
            lastPkg = pkg
        }
        wasIdle = false
        val metadata: MediaMetadata? = controller.metadata
        var title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        var artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        var metaSource = "session"
        if (title.isBlank() && artist.isBlank()) {
            // Session carries no identity (T1): fall back to notification metadata.
            LyricNotificationListener.lastMeta?.takeIf { it.packageName == pkg }?.let {
                title = it.title
                artist = it.artist
                metaSource = "notify"
            }
        }
        val identity = SongIdentity(title, artist, album)
        val key = identity.matchKey()
        val state = controller.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val rawPos = state?.position ?: 0L
        val now = SystemClock.elapsedRealtime()

        if (key != currentKey) {
            currentKey = key
            currentLyrics = null
            lastRawPos = null
            gate.reset()
            StripRequest.active = false
            stageShow(false)
            stageView().showLine(null, 0L)
            val uri = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI)
            val fallback = fallbackLine()
            if (title.isNotBlank() || artist.isNotBlank()) {
                Log.i(LyricDiag.TAG, "identity meta=$metaSource title=$title artist=$artist")
                resolveNow(identity, uri, fallback, pkg, key)
            } else {
                Log.i(LyricDiag.TAG, "identity empty, waiting for metadata")
            }
            tracker.reset(rawPos, playing)
            lastPlaying = playing
        } else {
            // Pause→play re-anchors immediately onto the live position.
            if (lastPlaying == false && playing) {
                tracker.reset(rawPos, true)
                lastRawPos = rawPos
            } else if (adoptSample(rawPos, lastRawPos)) {
                lastRawPos = rawPos
                // Seek jumps re-anchor; small drift is corrected per tick.
                if (kotlin.math.abs(rawPos - tracker.currentPositionMs()) > 60_000) {
                    tracker.reset(rawPos, playing)
                } else if (tracker.needsCorrection(rawPos)) {
                    tracker.correct(rawPos)
                }
            }
            // Same track, still nothing: play events and cooldown retries
            // re-trigger resolve — a failure never shorts the track forever.
            val hasLyrics = !currentLyrics?.lines.isNullOrEmpty()
            if (gate.shouldResolve(playing, hasLyrics, now)) {
                if (title.isNotBlank() || artist.isNotBlank()) {
                    Log.i(LyricDiag.TAG, "retry resolve meta=$metaSource title=$title")
                    resolveNow(
                        identity,
                        metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI),
                        fallbackLine(), pkg, key,
                    )
                }
            }
            lastPlaying = playing
        }

        lifecycle.onPlaybackActive()
        val lines = currentLyrics?.lines
        if (lines.isNullOrEmpty()) {
            StripRequest.active = false
            return
        }
        val stage = stageView()
        stage.setLyricStyle(settings.lyricLengthScale, settings.lyricPosition)
        stage.setStrip(StripResult.bitmap, StripResult.dark)
        stageShow(true)
        StripRequest.active = true
        val pos = tracker.currentPositionMs()
        val line = stage.lineAt(lines, pos)
        // Unconditional redraw: the line must follow the position every tick.
        stage.showLine(line, pos)
        val idx = line?.let { lines.indexOf(it) } ?: -1
        LyricDiag.update(" | ${idx + 1}/${lines.size} ${LyricDiag.formatMs(pos)}")
        // Playback heartbeat (~every 5s): proves the render loop is alive.
        tickCount++
        if (tickCount % 10 == 0L) {
            Log.i(LyricDiag.TAG, "hb pkg=$pkg lines=${lines.size} ${idx + 1}/${lines.size} ${LyricDiag.formatMs(pos)}")
        }
    }

    private fun resolveNow(
        identity: SongIdentity,
        uri: String?,
        fallback: String?,
        pkg: String,
        key: String,
    ) {
        repository.resolve(
            identity, uri, fallback, pkg,
            object : LyricRepository.Callback {
                override fun onResolved(lyrics: ParsedLyrics?, status: String) {
                    if (key != currentKey) return
                    currentLyrics = lyrics
                    gate.onResolved(lyrics != null, SystemClock.elapsedRealtime())
                    Log.i(
                        LyricDiag.TAG,
                        "resolved lines=${lyrics?.lines?.size ?: 0} $status",
                    )
                    if (lyrics == null) {
                        StripRequest.active = false
                        stageShow(false)
                    } else {
                        stageShow(true)
                    }
                }
            },
        )
    }

    private fun voidGen(@Suppress("UNUSED_PARAMETER") gen: Long) = Unit

    /** Pause path: hide the window, keep the service (resume re-shows instantly). */
    fun onPlaybackPaused() {
        lifecycle.onPlaybackPaused()
        StripRequest.active = false
        stageShow(false)
    }

    /** Resume path used with [PlaybackResumer]: window first, then start. */
    fun onPlaybackResumed() {
        lifecycle.onPlaybackActive()
        stageShow(true)
    }

    private fun shutdown() {
        handler.removeCallbacks(ticker)
        lifecycle.onServiceStopped()
        StripRequest.active = false
        stageShow(false)
        currentLyrics = null
        currentKey = null
        repository.shutdown()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        try {
            shutdown()
        } catch (_: Exception) {
        }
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
