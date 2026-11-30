package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class LyricDiagTest {

    @Test
    fun `formatMs renders mm ss`() {
        assertEquals("0:00", LyricDiag.formatMs(0))
        assertEquals("0:05", LyricDiag.formatMs(5010))
        assertEquals("4:03", LyricDiag.formatMs(243_000))
        assertEquals("0:00", LyricDiag.formatMs(-100))
    }

    @Test
    fun `update appends line suffix without logging`() {
        LyricDiag.reset()
        assertEquals("idle", LyricDiag.lastStatusLine)
        LyricDiag.update(" | 12/49 4:03")
        assertEquals("idle | 12/49 4:03", LyricDiag.lastStatusLine)
        LyricDiag.reset()
        assertEquals("idle", LyricDiag.lastStatusLine)
    }
}
