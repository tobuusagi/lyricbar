package io.github.tobuusagi.lyricbar

import android.os.SystemClock

/**
 * Local position interpolation between MediaController samples.
 *
 * Contract (§5.2): the single position source is
 * MediaController.getPlaybackState().getPosition(). This tracker holds the
 * last sample and interpolates with the local clock while playing; playback
 * state / track / seek changes must call [reset]. Drift beyond [DRIFT_TOLERANCE_MS]
 * against a fresh sample means [needsCorrection] (caller re-reads immediately).
 * Never uses duration: progress from duration is forbidden (duration is 0).
 */
class PositionTracker(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    companion object {
        const val DRIFT_TOLERANCE_MS = 500L
    }

    private var anchorPositionMs: Long = 0L
    private var anchorElapsedMs: Long = 0L
    private var playing: Boolean = false

    /** Adopt a fresh controller sample. Call on track change, seek, play/pause flips. */
    fun reset(positionMs: Long, playing: Boolean) {
        anchorPositionMs = positionMs.coerceAtLeast(0L)
        anchorElapsedMs = clockMs()
        this.playing = playing
    }

    /** Interpolated position right now. Frozen while paused. */
    fun currentPositionMs(): Long {
        if (!playing) return anchorPositionMs
        return anchorPositionMs + (clockMs() - anchorElapsedMs).coerceAtLeast(0L)
    }

    /** True when a fresh controller sample differs by more than the tolerance. */
    fun needsCorrection(actualPositionMs: Long): Boolean =
        kotlin.math.abs(actualPositionMs - currentPositionMs()) > DRIFT_TOLERANCE_MS

    /** Re-anchor onto a fresh controller sample. */
    fun correct(actualPositionMs: Long) = reset(actualPositionMs, playing)
}
