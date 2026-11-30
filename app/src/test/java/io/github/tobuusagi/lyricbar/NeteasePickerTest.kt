package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.source.NeteasePicker
import io.github.tobuusagi.lyricbar.source.SongCandidate
import org.junit.Assert.*
import org.junit.Test

class NeteasePickerTest {

    private fun cand(id: String, title: String, artist: String = "ilem") =
        SongCandidate(id = id, title = title, artist = artist)

    @Test
    fun `exact title match wins over fuzzy candidates`() {
        val list = listOf(
            cand("1", "告死鸟伴奏"),
            cand("2", "告死鸟"),
            cand("3", "告死鸟 Live"),
        )
        assertEquals("2", NeteasePicker.pick("告死鸟", "ilem", list)?.id)
    }

    @Test
    fun `mismatched title returns null instead of guessing`() {
        val list = listOf(cand("1", "白鸟过河滩"), cand("2", "来春打马"))
        assertNull(NeteasePicker.pick("告死鸟", "ilem", list))
    }

    @Test
    fun `live remix伴奏 and DJ are demoted unless requested`() {
        val list = listOf(
            cand("1", "飞松 (Live)"),
            cand("2", "飞松 Remix"),
            cand("3", "飞松"),
            cand("4", "飞松伴奏"),
            cand("5", "飞松 DJ版"),
        )
        assertEquals("3", NeteasePicker.pick("飞松", "陈粒", list.map { it.copy(artist = "陈粒") })?.id)
    }

    @Test
    fun `explicit live query keeps live versions`() {
        val list = listOf(cand("1", "昨夜书"), cand("2", "昨夜书 (Live)"))
        assertEquals("2", NeteasePicker.pick("昨夜书 Live", "许嵩", list.map { it.copy(artist = "许嵩") })?.id)
    }

    @Test
    fun `same title prefers matching singer then official version`() {
        val list = listOf(
            cand("1", "羡人间", "洛天依"),
            cand("2", "羡人间", "乐正绫"),
        )
        assertEquals("2", NeteasePicker.pick("羡人间", "乐正绫", list)?.id)
    }

    @Test
    fun `fullwidth and case are folded`() {
        val list = listOf(cand("1", "告死鸟"))
        assertEquals("1", NeteasePicker.pick("　告死鸟 ", "ILEM", list)?.id)
    }
}
