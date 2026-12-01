package io.github.tobuusagi.lyricbar

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Perception-layer notification listener (§4.1).
 *
 * - Authorization gate: [isAuthorized] backs the first-run guide and the
 *   persistent status row. [SessionWatcher] refuses to enumerate sessions
 *   while this returns false, so the layer fails loudly, never silently.
 * - v1 only integrates 光锥 ([shouldObserve]); notifications from other
 *   apps are dropped before any callback.
 * - Auto-resume hook ([autoResume], static: the listener is created by the
 *   system): on a coneplayer notification, hands control to
 *   [PlaybackResumer] via [AutoResumeHook] (show window first, then service).
 * - Cross-check skeleton: title/artist delivered to [Listener] for
 *   song-identity cross-validation (parsing layer consumes).
 * - Fallback skeleton: notification text carrying the current lyric line,
 *   exposed via [Listener.onCurrentLineFallback].
 */
class LyricNotificationListener : NotificationListenerService() {

    interface Listener {
        fun onPlayerMeta(packageName: String, title: String?, artist: String?)
        fun onCurrentLineFallback(packageName: String, line: String)
    }

    data class PlayerMeta(
        val packageName: String,
        val title: String,
        val artist: String,
    )

    var listener: Listener? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Rebind while already playing must also kick off playback:
        // otherwise nothing happens until the *next* notification.
        try {
            AutoResumeHook.onListenerConnected(applicationContext)
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!shouldObserve(sbn.packageName)) return
        Log.i(LyricDiag.TAG, "observe pkg=${sbn.packageName}")
        autoResume?.invoke(applicationContext)
        val extras = sbn.notification.extras ?: Bundle()
        val title = extras.getCharSequence("android.title")?.toString()
        val artist = extras.getCharSequence("android.text")?.toString()
            ?: extras.getCharSequence("android.subText")?.toString()
        val textLines = extras.getCharSequenceArray("android.textLines")
        if (!title.isNullOrBlank() || !artist.isNullOrBlank()) {
            lastMeta = PlayerMeta(sbn.packageName, title.orEmpty(), artist.orEmpty())
            Log.i(LyricDiag.TAG, "meta pkg=${sbn.packageName} title=$title artist=$artist")
            listener?.onPlayerMeta(sbn.packageName, title, artist)
        }
        // Fallback hook only: a notification body that already is the current
        // lyric line. The parsing layer decides whether to display it; the
        // latest line is also stashed statically for the service fallback path.
        val bodyLine = textLines?.firstOrNull { !it.isNullOrBlank() }?.toString()
        if (!bodyLine.isNullOrBlank() && !title.isNullOrBlank()) {
            lastFallbackLine = bodyLine to SystemClock.elapsedRealtime()
            listener?.onCurrentLineFallback(sbn.packageName, bodyLine)
        }
    }

    companion object {
        /** v1 only integrates 光锥; other apps never enter the layer. */
        const val CONEPLAYER_PACKAGE = "ink.trantor.coneplayer.gp"
        const val CONEPLAYER_PACKAGE_ALT = "ink.trantor.android.mediaplayer"

        /** Both known 光锥 package names are accepted (gp + mediaplayer). */
        val CONEPLAYER_PACKAGES = setOf(CONEPLAYER_PACKAGE, CONEPLAYER_PACKAGE_ALT)

        /** Pure gate for tests: only the coneplayer packages are observed. */
        fun shouldObserve(packageName: String?): Boolean = packageName in CONEPLAYER_PACKAGES

        /**
         * Auto-resume hook, assigned by MainActivity / the foreground service.
         * Static because the listener instance is created by the system.
         */
        @Volatile
        var autoResume: ((Context) -> Unit)? = null

        /** Latest notification fallback line + arrival time (service fallback path). */
        @Volatile
        var lastFallbackLine: Pair<String, Long>? = null

        /**
         * Latest player metadata seen on a notification (identity fallback when
         * the media session carries no title/artist).
         */
        @Volatile
        var lastMeta: PlayerMeta? = null

        private const val SEP = ":"

        /** True when the user enabled notification access for this app. */
        fun isAuthorized(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver, "enabled_notification_listeners",
            ) ?: return false
            val me = ComponentName(context, LyricNotificationListener::class.java)
            return matchesComponent(flat, me.packageName, me.className)
        }

        fun openSettings(context: Context) {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }

        /**
         * Pure-Kotlin flattened-component match ("pkg/.Cls" or "pkg/pkg.Cls").
         * Kept free of framework statics so JVM unit tests can cover it.
         */
        internal fun matchesComponent(flat: String?, pkg: String, cls: String): Boolean {
            if (flat.isNullOrBlank() || pkg.isEmpty() || cls.isEmpty()) return false
            return flat.split(SEP).any { part ->
                val slash = part.indexOf('/')
                if (slash <= 0) return@any false
                val p = part.substring(0, slash)
                if (p != pkg) return@any false
                val c = part.substring(slash + 1)
                c == cls || (c.startsWith(".") && p + c == cls)
            }
        }
    }
}
