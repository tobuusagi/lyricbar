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
    fun `punctuation fullwidth and spaces are ignored in titles`() {
        // 「明天，你好」与「明天你好」视为同题；单候选也取官方并标 low。
        val list = listOf(cand("1", "明天你好", "牛奶咖啡"))
        val result = NeteasePicker.pickDetailed("明天，你好", "缇宝AI", list)
        assertNotNull(result)
        assertEquals("1", result!!.candidate.id)
        assertTrue(result.lowConfidence)
    }

    @Test
    fun `total mismatch still picks fallback low instead of abandoning`() {
        // 0.2.3 hard recall rule: nomatch only for zero candidates.
        val list = listOf(cand("1", "白鸟过河滩"), cand("2", "来春打马"))
        val result = NeteasePicker.pickDetailed("告死鸟!", "ilem", list)
        assertNotNull(result)
        assertTrue(result!!.lowConfidence)
        assertFalse(result.titleHit)
    }

    @Test
    fun `real shape single candidate with bracket suffix must be picked`() {
        // 真实形态：NetEase 对《明天，你好》只回 1 条且标题带括号附加词。
        val list = listOf(cand("1", "明天，你好（翻唱：缇宝AI）", "牛奶咖啡"))
        val result = NeteasePicker.pickDetailed("明天，你好", "缇宝AI", list)
        assertNotNull(result)
        assertEquals("1", result!!.candidate.id)
        assertTrue(result.titleHit)
    }

    @Test
    fun `dash suffixed extras do not block the title hit`() {
        val list = listOf(cand("1", "明天，你好 - 电视剧主题曲", "牛奶咖啡"))
        val result = NeteasePicker.pickDetailed("明天，你好", "缇宝AI", list)
        assertNotNull(result)
        assertEquals("1", result!!.candidate.id)
        assertTrue(result.titleHit)
        assertTrue(result.lowConfidence)
    }

    @Test
    fun `buildQueries covers full pure and pure alone`() {
        val qs = NeteasePicker.buildQueries("明天，你好（翻唱：缇宝AI）", "缇宝AI")
        assertEquals(3, qs.size)
        assertTrue(qs[0].contains("缇宝AI"))
        assertEquals("明天你好", qs[2])
        val plain = NeteasePicker.buildQueries("告死鸟", "ilem")
        assertEquals(listOf("告死鸟 ilem", "告死鸟"), plain)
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

    @Test
    fun `ai cover singer miss still picks official with low confidence`() {
        // 实测曲《明天，你好》由缇宝AI翻唱：曲库里没有该歌手时标题命中不放弃，
        // 取官方/标准版并标低置信度。
        val list = listOf(
            cand("1", "明天，你好", "牛奶咖啡"),
            cand("2", "明天，你好（翻唱版）", "路人甲"),
        )
        val result = NeteasePicker.pickDetailed("明天，你好", "缇宝AI", list)
        assertNotNull(result)
        assertEquals("1", result!!.candidate.id)
        assertTrue(result.lowConfidence)
        assertEquals("1", NeteasePicker.pick("明天，你好", "缇宝AI", list)?.id)
    }

    @Test
    fun `ai cover title with singer suffix still matches core title`() {
        val list = listOf(
            cand("1", "明天，你好", "牛奶咖啡"),
            cand("2", "明天，你好（缇宝AI翻唱）", "缇宝AI"),
        )
        // 歌手对上翻唱版时优先翻唱版，高置信。
        val result = NeteasePicker.pickDetailed("明天，你好", "缇宝AI", list)
        assertNotNull(result)
        assertEquals("2", result!!.candidate.id)
        assertFalse(result.lowConfidence)
    }
}
