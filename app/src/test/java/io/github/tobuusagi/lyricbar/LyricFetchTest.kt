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
            if (id == "1") throw IllegalStateException("down") else lyric(null, "[00:01.00]la\n")
        }
        assertNotNull(found)
        assertEquals("fetch=fail", tried[0].result)
        assertEquals("lrc:1", tried[1].result)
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
