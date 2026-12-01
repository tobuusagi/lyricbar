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
}
