package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class PositionTrackerTest {

    @Test
    fun `interpolates while playing`() {
        var now = 1000L
        val t = PositionTracker(clockMs = { now })
        t.reset(positionMs = 5000, playing = true)
        now = 1500
        assertEquals(5500, t.currentPositionMs())
    }

    @Test
    fun `freezes while paused`() {
        var now = 1000L
        val t = PositionTracker(clockMs = { now })
        t.reset(positionMs = 5000, playing = true)
        t.reset(positionMs = 5200, playing = false)
        now = 9000
        assertEquals(5200, t.currentPositionMs())
    }

    @Test
    fun `drift beyond 500ms needs correction`() {
        val t = PositionTracker(clockMs = { 0L })
        t.reset(positionMs = 10000, playing = false)
        assertFalse(t.needsCorrection(10499))
        assertTrue(t.needsCorrection(10501))
        t.correct(20000)
        assertEquals(20000, t.currentPositionMs())
    }

    @Test
    fun `seek resets the anchor`() {
        var now = 0L
        val t = PositionTracker(clockMs = { now })
        t.reset(positionMs = 10000, playing = true)
        now = 5000
        t.reset(positionMs = 30000, playing = true)
        now = 6000
        assertEquals(31000, t.currentPositionMs())
    }
}
