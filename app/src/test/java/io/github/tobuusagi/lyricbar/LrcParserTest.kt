package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.parse.LrcParser
import org.junit.Assert.*
import org.junit.Test

class LrcParserTest {

    @Test
    fun `plain lines get begin from first stamp and end from next begin`() {
        val parsed = LrcParser.parse("[00:01.00]aaa\n[00:05.50]bbb\n[00:10.00]ccc\n")
        assertEquals(3, parsed.lines.size)
        assertEquals(1000L, parsed.lines[0].beginMs)
        assertEquals(5500L, parsed.lines[0].endMs)
        assertEquals(5500L, parsed.lines[1].beginMs)
        assertEquals("bbb", parsed.lines[1].text)
        assertEquals(10000L, parsed.lines[2].beginMs)
        assertEquals(null, parsed.lines[2].endMs)
    }

    @Test
    fun `enhanced lines carry per-word timings`() {
        val parsed = LrcParser.parse("[00:10.00]你[00:10.25]好[00:10.50]吗\n")
        assertEquals(1, parsed.lines.size)
        val words = parsed.lines[0].words
        assertEquals(3, words.size)
        assertEquals("你", words[0].text)
        assertEquals(10000L, words[0].beginMs)
        assertEquals(10250L, words[0].endMs)
        assertEquals(10500L, words[2].beginMs)
    }

    @Test
    fun `timestamp without text yields no line`() {
        // A bare timestamp carries no lyric text and is dropped; the repeated
        // timestamp still expands into one line each.
        val parsed = LrcParser.parse("[00:10.00][00:12.00]有词\n[00:15.00]\n")
        assertEquals(2, parsed.lines.size)
        assertEquals("有词", parsed.lines[0].text)
        assertEquals(10000L, parsed.lines[0].beginMs)
        assertEquals(12000L, parsed.lines[1].beginMs)
    }

    @Test
    fun `offset shifts every timestamp`() {
        val parsed = LrcParser.parse("[offset:+500]\n[00:10.00]a\n")
        assertEquals(10500L, parsed.lines[0].beginMs)
        val neg = LrcParser.parse("[offset:-250]\n[00:10.00]a\n")
        assertEquals(9750L, neg.lines[0].beginMs)
    }

    @Test
    fun `repeated timestamps expand into one line each`() {
        val parsed = LrcParser.parse("[00:01.00][00:02.00]repeat\n")
        assertEquals(2, parsed.lines.size)
        assertEquals(1000L, parsed.lines[0].beginMs)
        assertEquals(2000L, parsed.lines[1].beginMs)
    }

    @Test
    fun `yrc lines parse with absolute word times`() {
        val parsed = LrcParser.parse("[16930,2520](16930,470,0)蝉(17400,240,0)声\n")
        assertEquals(1, parsed.lines.size)
        assertEquals(16930L, parsed.lines[0].beginMs)
        assertEquals(2, parsed.lines[0].words.size)
        assertEquals(17400L, parsed.lines[0].words[1].beginMs)
    }
}
