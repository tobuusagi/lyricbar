package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.model.LyricLine
import io.github.tobuusagi.lyricbar.parse.LrcParser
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

    @Test
    fun `hit then current line follows position near four minutes`() {
        // 命中后按时间出行：解析一段行级歌词，4 分钟处应出当前行。
        val parsed = LrcParser.parse(
            "[03:55.00]第一行\n[04:02.00]第二行\n[04:10.00]第三行\n",
        )
        assertEquals(3, parsed.lines.size)
        assertEquals("第一行", WordLyricView.lookupLine(parsed.lines, 241_000)?.text)
        assertEquals("第二行", WordLyricView.lookupLine(parsed.lines, 242_000)?.text)
        assertEquals("第三行", WordLyricView.lookupLine(parsed.lines, 250_000)?.text)
    }

    @Test
    fun `credits headers flow by timestamp without sticking`() {
        // 作词/作曲头部行按时间戳正常走，过了进正文，绝不卡在头部行。
        val parsed = LrcParser.parse(
            "[00:02.00]作词 : 王可鑫 Eli.W\n[00:05.00]作曲 : 王可鑫 Eli.W\n[00:30.00]正文第一句\n",
        )
        assertEquals("作词 : 王可鑫 Eli.W", WordLyricView.lookupLine(parsed.lines, 3_000)?.text)
        assertEquals("作曲 : 王可鑫 Eli.W", WordLyricView.lookupLine(parsed.lines, 10_000)?.text)
        assertEquals("正文第一句", WordLyricView.lookupLine(parsed.lines, 35_000)?.text)
    }
}
