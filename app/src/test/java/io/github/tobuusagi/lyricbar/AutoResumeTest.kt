package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class AutoResumeTest {

    @Test
    fun `resume only a playing session with no window`() {
        assertTrue(AutoResumeHook.shouldResume(windowShowing = false, sessionPlaying = true))
    }

    @Test
    fun `no resume when already showing`() {
        assertFalse(AutoResumeHook.shouldResume(windowShowing = true, sessionPlaying = true))
    }

    @Test
    fun `no resume when nothing is playing`() {
        assertFalse(AutoResumeHook.shouldResume(windowShowing = false, sessionPlaying = false))
        assertFalse(AutoResumeHook.shouldResume(windowShowing = true, sessionPlaying = false))
    }

    @Test
    fun `recovery entry starts exactly once when playing and hidden`() {
        var calls = 0
        val acted = AutoResumeHook.decideAndAct(windowShowing = false, sessionPlaying = true) { calls++ }
        assertTrue(acted)
        assertEquals(1, calls)
    }

    @Test
    fun `recovery entry stays quiet without playback or when already showing`() {
        var calls = 0
        assertFalse(AutoResumeHook.decideAndAct(windowShowing = false, sessionPlaying = false) { calls++ })
        assertFalse(AutoResumeHook.decideAndAct(windowShowing = true, sessionPlaying = true) { calls++ })
        assertEquals(0, calls)
    }

    @Test
    fun `failing starter does not wedge later retries`() {
        var calls = 0
        val acted = AutoResumeHook.decideAndAct(windowShowing = false, sessionPlaying = true) {
            calls++
            throw IllegalStateException("boom")
        }
        assertTrue(acted)
        assertEquals(1, calls)
        val acted2 = AutoResumeHook.decideAndAct(windowShowing = false, sessionPlaying = true) { calls++ }
        assertTrue(acted2)
        assertEquals(2, calls)
    }
}
