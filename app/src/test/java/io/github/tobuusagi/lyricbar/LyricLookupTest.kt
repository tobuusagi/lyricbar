package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.model.LyricLine
import io.github.tobuusagi.lyricbar.render.WordLyricView
import org.junit.Assert.*
import org.junit.Test

class LyricLookupTest {

    private fun line(text: String, begin: Long, end: Long?) =
        LyricLine(text, begin, end, emptyList())

    @Test
    fun `current line follows position and ends at next begin`() {
        val lines = listOf(line("a", 1000, 5000), line("b", 5000, 9000), line("c", 9000, null))
        assertNull(WordLyricView.lookupLine(lines, 999))
        assertEquals("a", WordLyricView.lookupLine(lines, 1000)?.text)
        assertEquals("b", WordLyricView.lookupLine(lines, 5000)?.text)
        assertEquals("c", WordLyricView.lookupLine(lines, 9000)?.text)
    }

    @Test
    fun `last open line hides after the 10s fallback`() {
        val lines = listOf(line("a", 1000, 5000), line("c", 9000, null))
        assertEquals("c", WordLyricView.lookupLine(lines, 9000)?.text)
        assertEquals("c", WordLyricView.lookupLine(lines, 19000)?.text)
        assertNull(WordLyricView.lookupLine(lines, 19001))
    }

    @Test
    fun `ended line no longer matches past its end`() {
        val lines = listOf(line("a", 1000, 5000), line("b", 5000, 9000))
        assertNull(WordLyricView.lookupLine(lines, 9000))
    }
}
