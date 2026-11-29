package io.github.tobuusagi.lyricbar

/**
 * Foreground-service / overlay window state machine (§7 acceptance).
 *
 * - Pause hides the window but keeps the service (resume re-shows instantly).
 * - No active playback for [STOP_AFTER_INACTIVE_MS] stops the service; the user
 *   can re-enable it in-app. A later notification-listener callback (new
 *   playback) brings it back via [onPlaybackActive].
 * - The mandatory ordering "show window first, then start service" is enforced
 *   by callers ([PlaybackResumer]); this machine only tracks the result.
 */
class ServiceLifecycle(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        const val STOP_AFTER_INACTIVE_MS = 30 * 60 * 1000L
    }

    enum class State { STOPPED, RUNNING_WINDOW_HIDDEN, RUNNING_WINDOW_SHOWN }

    var state: State = State.STOPPED
        private set

    private var lastActiveMs: Long = clockMs()

    /** Active playback observed: service must run and the window must show. */
    fun onPlaybackActive() {
        lastActiveMs = clockMs()
        state = State.RUNNING_WINDOW_SHOWN
    }

    /** Playback paused: window hides, service stays. */
    fun onPlaybackPaused() {
        lastActiveMs = clockMs()
        if (state != State.STOPPED) state = State.RUNNING_WINDOW_HIDDEN
    }

    /** Playback gone entirely (no active session). */
    fun onNoActivePlayback() {
        if (state != State.STOPPED) state = State.RUNNING_WINDOW_HIDDEN
    }

    /**
     * Periodic check (called at least once per second while running).
     * Returns true when the service must now stop (idle longer than
     * [STOP_AFTER_INACTIVE_MS]).
     */
    fun onTick(): Boolean {
        if (state == State.STOPPED) return false
        if (clockMs() - lastActiveMs >= STOP_AFTER_INACTIVE_MS) {
            state = State.STOPPED
            return true
        }
        return false
    }

    fun onServiceStopped() {
        state = State.STOPPED
    }
}
