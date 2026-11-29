package io.github.tobuusagi.lyricbar

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.UserHandle

/**
 * Perception-layer session enumeration skeleton (§4.1).
 *
 * Hard requirement: enumerating active sessions requires an enabled
 * notification-listener service. If [LyricNotificationListener] is not
 * authorized, [activeControllers] returns empty — the perception layer
 * reports "not working" instead of silently dropping lyrics.
 */
class SessionWatcher(private val context: Context) {

    fun isListenerAuthorized(): Boolean =
        LyricNotificationListener.isAuthorized(context)

    fun activeControllers(): List<MediaController> {
        if (!isListenerAuthorized()) return emptyList()
        val manager =
            context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(context, LyricNotificationListener::class.java)
        return try {
            manager.getActiveSessions(component)
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** Snapshot of currently playing sessions for the cross-check UI. */
    fun playingSessions(): List<MediaController> =
        activeControllers().filter { controller ->
            controller.playbackState?.state ==
                android.media.session.PlaybackState.STATE_PLAYING
        }
}
