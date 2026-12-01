package io.github.tobuusagi.lyricbar

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Wiring for the auto-resume chain: notification-listener callbacks must be
 * able to bring the overlay + service back after the 30-minute stop.
 * Assigned from MainActivity, the foreground service and [LyricApp]
 * (whichever runs first in the process). The callback fires on a binder
 * thread, so the resume itself is marshalled onto the main thread —
 * windows may only be added there.
 */
object AutoResumeHook {
    // Lazy: creating a Handler at object-init time crashes plain JVM unit
    // tests (no Looper). shouldResume stays independently testable.
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    fun attach(appContext: Context) {
        val app = appContext.applicationContext
        LyricNotificationListener.autoResume = { _ ->
            mainHandler.post {
                val showing = OverlayHost.peek()?.isAttached() == true
                val playing = SessionWatcher(app).playingSessions().isNotEmpty()
                if (shouldResume(showing, playing)) {
                    PlaybackResumer.resumeFromBackground(app)
                }
            }
        }
    }

    /** Pure resume gate, unit-tested: only resume a playing session with no window. */
    internal fun shouldResume(windowShowing: Boolean, sessionPlaying: Boolean): Boolean =
        sessionPlaying && !windowShowing

    fun clearForTests() {
        LyricNotificationListener.autoResume = null
    }
}
