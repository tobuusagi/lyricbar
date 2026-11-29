package io.github.tobuusagi.lyricbar

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Perception-layer notification listener (§4.1).
 *
 * - Authorization gate: [isAuthorized] backs the first-run guide and the
 *   persistent status row. [SessionWatcher] refuses to enumerate sessions
 *   while this returns false, so the layer fails loudly, never silently.
 * - v1 only integrates 光锥: [shouldObserve] drops every other package
 *   before any callback runs.
 * - Auto-resume: [autoResume] is a static hook (the listener instance is
 *   created by the system), assigned by MainActivity / the foreground
 *   service. It fires only for the coneplayer package and routes through
 *   [PlaybackResumer]'s fixed show-window-first ordering.
 * - Cross-check skeleton: title/artist from player notifications, delivered
 *   to [Listener] for song-identity cross-validation (parsing layer consumes).
 * - Fallback skeleton: notification text that already carries the current
 *   lyric line, exposed via [Listener.onCurrentLineFallback] for the
 *   last-resort path. Parsing/consuming it belongs to the parsing layer.
 */
class LyricNotificationListener : NotificationListenerService() {

    interface Listener {
        fun onPlayerMeta(packageName: String, title: String?, artist: String?)
        fun onCurrentLineFallback(packageName: String, line: String)
    }

    var listener: Listener? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!shouldObserve(sbn.packageName)) return
        autoResume?.invoke(applicationContext)
        val extras = sbn.notification.extras ?: Bundle()
        val title = extras.getCharSequence("android.title")?.toString()
        val artist = extras.getCharSequence("android.text")?.toString()
            ?: extras.getCharSequence("android.subText")?.toString()
        val textLines = extras.getCharSequenceArray("android.textLines")
        if (!title.isNullOrBlank() || !artist.isNullOrBlank()) {
            listener?.onPlayerMeta(sbn.packageName, title, artist)
        }
        // Fallback hook only: a notification body that already is the current
        // lyric line. The parsing layer decides whether to display it.
        val bodyLine = textLines?.firstOrNull { !it.isNullOrBlank() }?.toString()
        if (!bodyLine.isNullOrBlank() && !title.isNullOrBlank()) {
            listener?.onCurrentLineFallback(sbn.packageName, bodyLine)
        }
    }

    companion object {
        /** v1 only integrates 光锥; notifications from other apps never enter the layer. */
        const val CONEPLAYER_PACKAGE = "ink.trantor.coneplayer.gp"

        /** Pure gate for tests: only the coneplayer package is observed. */
        fun shouldObserve(packageName: String?): Boolean = packageName == CONEPLAYER_PACKAGE

        /**
         * Auto-resume hook, assigned by MainActivity / the foreground service.
         * Static because the listener instance is created by the system.
         */
        @Volatile
        var autoResume: ((Context) -> Unit)? = null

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
