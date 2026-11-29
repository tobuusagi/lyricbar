package io.github.tobuusagi.lyricbar

import android.content.Context

/**
 * Wiring for the auto-resume chain (review fix #1): notification-listener
 * callbacks must be able to bring the overlay + service back after the
 * 30-minute stop. Assigned from MainActivity and the foreground service
 * (whichever runs); the lambda itself is idempotent and only fires when a
 * coneplayer notification arrives while playback is active but no window
 * is showing.
 */
object AutoResumeHook {
    fun attach(appContext: Context) {
        val app = appContext.applicationContext
        LyricNotificationListener.autoResume = { _ ->
            val showing = OverlayHost.peek()?.isAttached() == true
            val playing = SessionWatcher(app).playingSessions().isNotEmpty()
            if (playing && !showing) {
                PlaybackResumer.resumeFromBackground(app)
            }
        }
    }

    fun clearForTests() {
        LyricNotificationListener.autoResume = null
    }
}
