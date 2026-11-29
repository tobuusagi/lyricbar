package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.ServiceLifecycle.State
import org.junit.Assert.*
import org.junit.Test

class ServiceLifecycleTest {

    @Test
    fun `pause hides window but keeps service`() {
        val lc = ServiceLifecycle(clockMs = { 0L })
        lc.onPlaybackActive()
        assertEquals(State.RUNNING_WINDOW_SHOWN, lc.state)
        lc.onPlaybackPaused()
        assertEquals(State.RUNNING_WINDOW_HIDDEN, lc.state)
        assertFalse(lc.onTick())
    }

    @Test
    fun `continuous playback refreshes the idle timer`() {
        var now = 0L
        val lc = ServiceLifecycle(clockMs = { now })
        lc.onPlaybackActive()
        // 29 minutes of playback: still running, then activity re-anchors.
        now = 29 * 60 * 1000L
        lc.onPlaybackActive()
        // Another 29 minutes from the re-anchor: still must not stop.
        now += 29 * 60 * 1000L
        assertFalse(lc.onTick())
        assertEquals(State.RUNNING_WINDOW_SHOWN, lc.state)
    }

    @Test
    fun `thirty minutes without active playback stops the service`() {
        var now = 0L
        val lc = ServiceLifecycle(clockMs = { now })
        lc.onPlaybackActive()
        now = 29 * 60 * 1000L
        assertFalse(lc.onTick())
        assertEquals(State.RUNNING_WINDOW_SHOWN, lc.state)
        now = 30 * 60 * 1000L + 1
        assertTrue(lc.onTick())
        assertEquals(State.STOPPED, lc.state)
        // Further ticks stay stopped.
        now += 60 * 60 * 1000L
        assertFalse(lc.onTick())
    }

    @Test
    fun `resume after stop brings the window back`() {
        var now = 0L
        val lc = ServiceLifecycle(clockMs = { now })
        lc.onPlaybackActive()
        now = 31 * 60 * 1000L
        assertTrue(lc.onTick())
        lc.onPlaybackActive()
        assertEquals(State.RUNNING_WINDOW_SHOWN, lc.state)
    }
}
