package io.github.tobuusagi.lyricbar.source

import org.junit.Assert.*
import org.junit.Test

/**
 * 换候选链路与合并去重（通用夹具，不写死任何真实候选名）。
 */
class LyricFetchTest {

    private fun pick(id: String, title: String, artist: String) =
        PickResult(SongCandidate(id, title, artist), lowConfidence = true, titleHit = false)

    private fun lyric(yrc: String?, lrc: String?) = NeteaseClient.LyricResult(yrc, lrc)

    @Test
    fun `empty first candidate falls through to the second with lyrics`() {
        val ranked = listOf(
            pick("1", "Song A", "Singer X"),
            pick("2", "Song A (Cover)", "Singer Y"),
        )
        var calls = 0
        val (found, tried) = firstPlayableLyrics(ranked) { id ->
            calls++
            if (id == "1") lyric("", "   ") else lyric(null, "[00:01.00]la\n[00:05.00]li\n")
        }
        assertNotNull(found)
        assertEquals(2, found!!.lines.size)
        assertEquals(2, calls)
        assertEquals(2, tried.size)
        assertEquals("empty", tried[0].result)
        assertEquals("lrc:2", tried[1].result)
    }

    @Test
    fun `all empty candidates yield null`() {
        val ranked = listOf(pick("1", "Song A", "Singer X"), pick("2", "Song B", "Singer Y"))
        val (found, tried) = firstPlayableLyrics(ranked) { lyric(null, "  ") }
        assertNull(found)
        assertEquals(2, tried.size)
        assertTrue(tried.all { it.result == "empty" })
    }

    @Test
    fun `fetch failure moves on to the next candidate`() {
        val ranked = listOf(pick("1", "Song A", "Singer X"), pick("2", "Song A", "Singer Z"))
        val (found, tried) = firstPlayableLyrics(ranked) { id ->
            if (id == "1") throw IllegalStateException("down") else lyric(null, "[00:01.00]la\n[00:05.00]li\n")
        }
        assertNotNull(found)
        assertEquals("fetch=fail", tried[0].result)
        assertEquals("lrc:2", tried[1].result)
    }

    @Test
    fun `placeholder body is skipped for the next candidate`() {
        val ranked = listOf(pick("1", "Song A", "Singer X"), pick("2", "Song A", "Singer Y"))
        val (found, tried) = firstPlayableLyrics(ranked) { id ->
            if (id == "1") lyric(null, "[00:01.00]纯音乐请欣赏\n")
            else lyric(null, "[00:01.00]la\n[00:05.00]li\n")
        }
        assertNotNull(found)
        assertEquals(2, found!!.lines.size)
        assertEquals("placeholder", tried[0].result)
        assertEquals("lrc:2", tried[1].result)
    }

    @Test
    fun `single line body is skipped for the next candidate`() {
        val ranked = listOf(pick("1", "Song A", "Singer X"), pick("2", "Song A", "Singer Y"))
        val (found, tried) = firstPlayableLyrics(ranked) { id ->
            if (id == "1") lyric(null, "[00:01.00]只有一句\n")
            else lyric(null, "[00:01.00]la\n[00:05.00]li\n")
        }
        assertNotNull(found)
        assertEquals("one-line", tried[0].result)
        assertEquals("lrc:2", tried[1].result)
    }

    @Test
    fun `credits headers plus body pass through untouched`() {
        val ranked = listOf(pick("1", "Song A", "Singer X"))
        val (found, tried) = firstPlayableLyrics(ranked) { _ ->
            lyric(null, "[00:02.00]作曲 : Wang\n[00:30.00]正文\n[00:35.00]正文二\n")
        }
        assertNotNull(found)
        assertEquals(3, found!!.lines.size)
        assertEquals("lrc:3", tried[0].result)
    }

    @Test
    fun `all placeholder pool exhausts to null`() {
        val ranked = listOf(pick("1", "Song A", "Singer X"), pick("2", "Song B", "Singer Y"))
        val (found, tried) = firstPlayableLyrics(ranked) { lyric(null, "[00:01.00]纯音乐\n") }
        assertNull(found)
        assertTrue(tried.all { it.result == "placeholder" })
    }

    @Test
    fun `effective lines drop blanks punct and placeholders`() {
        val lines = effectiveLyricLines(
            listOf(
                io.github.tobuusagi.lyricbar.model.LyricLine("", 0L, 1L),
                io.github.tobuusagi.lyricbar.model.LyricLine("......", 1000L, 2000L),
                io.github.tobuusagi.lyricbar.model.LyricLine("请欣赏", 2000L, 3000L),
                io.github.tobuusagi.lyricbar.model.LyricLine("作曲 : Wang", 3000L, 4000L),
            ),
        )
        assertEquals(1, lines.size)
        assertEquals("作曲 : Wang", lines[0].text)
    }

    @Test
    fun `merge dedups by song id keeping first seen order`() {
        val a = SongCandidate("1", "Song A", "Singer X")
        val b = SongCandidate("2", "Song B", "Singer Y")
        val b2 = SongCandidate("2", "Song B (Live)", "Singer Y")
        val merged = mergeDedup(listOf(listOf(a, b), listOf(b2)))
        assertEquals(listOf("1", "2"), merged.map { it.id })
        assertEquals("Song B", merged[1].title)
    }
}
