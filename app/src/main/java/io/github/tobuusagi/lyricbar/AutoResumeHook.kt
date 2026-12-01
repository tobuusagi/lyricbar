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
 * windows may only be added there. A (re)bound listener with playback
 * already running also triggers a check, so an already-playing session is
 * never stuck silent waiting for the next notification.
 */
object AutoResumeHook {
    // Lazy: creating a Handler at object-init time crashes plain JVM unit
    // tests (no Looper). shouldResume stays independently testable.
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** Overridable seams for JVM tests (real wiring uses the defaults). */
    internal var sessionProbe: (Context) -> Boolean =
        { app -> SessionWatcher(app).playingSessions().isNotEmpty() }
    internal var windowShowing: () -> Boolean =
        { OverlayHost.peek()?.isAttached() == true }
    internal var starter: (Context) -> Unit =
        { app -> PlaybackResumer.resumeFromBackground(app) }

    fun attach(appContext: Context) {
        val app = appContext.applicationContext
        LyricNotificationListener.autoResume = { _ ->
            mainHandler.post { maybeResume(app) }
        }
    }

    /** Listener (re)bind entry: also used when the service rebinds mid-playback. */
    fun onListenerConnected(appContext: Context) {
        val app = appContext.applicationContext
        mainHandler.post { maybeResume(app) }
    }

    /** The real recovery entry: decide and act in one place, returns what happened. */
    internal fun maybeResume(app: Context): Boolean {
        val showing = try {
            windowShowing()
        } catch (_: Exception) {
            false
        }
        val playing = try {
            sessionProbe(app)
        } catch (_: Exception) {
            false
        }
        return decideAndAct(showing, playing) { starter(app) }
    }

    /**
     * Testable core of the recovery entry: decides on plain values and
     * invokes the starter exactly when a resume should happen (swallowing
     * starter failures so one bad call cannot wedge later retries).
     */
    internal fun decideAndAct(windowShowing: Boolean, sessionPlaying: Boolean, start: () -> Unit): Boolean {
        val go = shouldResume(windowShowing, sessionPlaying)
        if (go) {
            try {
                start()
            } catch (_: Exception) {
            }
        }
        return go
    }

    /** Pure resume gate, unit-tested: only resume a playing session with no window. */
    internal fun shouldResume(windowShowing: Boolean, sessionPlaying: Boolean): Boolean =
        sessionPlaying && !windowShowing

    fun clearForTests() {
        LyricNotificationListener.autoResume = null
    }
}
