package io.github.tobuusagi.lyricbar.render

import org.junit.Assert.*
import org.junit.Test

class LyricRenderTest {

    @Test
    fun `short text keeps target size without truncation`() {
        val fit = LyricRender.fitSize(45f, 150f, 800f, 24f)
        assertEquals(45f, fit.sizePx, 0.001f)
        assertFalse(fit.truncate)
    }

    @Test
    fun `long text shrinks proportionally`() {
        // 900px text into 450px: half size, above the 8px floor.
        val fit = LyricRender.fitSize(45f, 900f, 450f, 8f)
        assertEquals(22.5f, fit.sizePx, 0.001f)
        assertFalse(fit.truncate)
    }

    @Test
    fun `tiny floor forces truncation`() {
        // Would shrink to 4.5px < 8px floor: clamp and truncate instead.
        val fit = LyricRender.fitSize(45f, 900f, 90f, 8f)
        assertEquals(8f, fit.sizePx, 0.001f)
        assertTrue(fit.truncate)
    }

    @Test
    fun `center and edges clamp on screen`() {
        // Centered 200px text in 1000px view with 8px margins.
        assertEquals(400f, LyricRender.clampLeft(400f, 200f, 1000f, 8f), 0.001f)
        // Desired left off screen clamps to the margin.
        assertEquals(8f, LyricRender.clampLeft(-50f, 200f, 1000f, 8f), 0.001f)
        // Desired right overflow clamps inside.
        assertEquals(792f, LyricRender.clampLeft(900f, 200f, 1000f, 8f), 0.001f)
        // Text wider than the view starts at the margin (truncation handles it).
        assertEquals(8f, LyricRender.clampLeft(0f, 1200f, 1000f, 8f), 0.001f)
    }

    @Test
    fun `luminance threshold picks black on bright white on dark`() {
        val white = IntArray(100) { -1 }
        assertFalse(LyricRender.isDarkBackground(white))
        val black = IntArray(100) { 0xFF000000.toInt() }
        assertTrue(LyricRender.isDarkBackground(black))
    }

    @Test
    fun `mid gray boundary follows the 0_5 rule`() {        // 128/255 = 0.502 >= 0.5 → bright background → white text.
        val gray128 = IntArray(64) { -0x7F7F80 }
        assertFalse(LyricRender.isDarkBackground(gray128))
        // 127/255 = 0.498 < 0.5 → dark background → black text.
        val gray127 = IntArray(64) { -0x808081 }
        assertTrue(LyricRender.isDarkBackground(gray127))
    }

    @Test
    fun `empty pixels default to bright`() {
        assertFalse(LyricRender.isDarkBackground(IntArray(0)))
    }

    @Test
    fun `luminance average matches rec709 weights`() {
        val red = IntArray(1) { 0xFFFF0000.toInt() }
        assertEquals(0.2126f, LyricRender.luminanceAvg(red), 0.001f)
        val green = IntArray(1) { 0xFF00FF00.toInt() }
        assertEquals(0.7152f, LyricRender.luminanceAvg(green), 0.001f)
        assertEquals(1f, LyricRender.luminanceAvg(IntArray(0)), 0.0001f)
    }

    @Test
    fun `flip debouncer holds state inside the hysteresis band`() {
        val f = LyricRender.FlipDebouncer()
        // Bright start: 0.5 alone does not flip.
        assertFalse(f.update(0.5f))
        // Drops to 0.44 → dark.
        assertTrue(f.update(0.44f))
        // Rises to 0.5 → still dark (needs 0.55).
        assertTrue(f.update(0.5f))
        assertTrue(f.update(0.54f))
        // Reaches 0.55 → bright.
        assertFalse(f.update(0.55f))
        // Bright holds at 0.46 (needs 0.45 strictly below... 0.46 > 0.45).
        assertFalse(f.update(0.46f))
        assertTrue(f.update(0.44f))
    }

    @Test
    fun `no cutout uses the conservative ratio band`() {
        // No capsule info: [clockRight, cloudLeft] by device proportions.
        val (l, r) = LyricRender.textBand(1216f, -1f, false, 8f)
        assertEquals(160f, l, 1f)
        assertEquals(428f, r, 1f)
    }

    @Test
    fun `whole line always goes into the left band`() {
        // Middle capsule inside the cap: left band wins, never across the
        // fluid cloud, never over the right-side icons.
        val (l, r) = LyricRender.textBand(1000f, 300f, true, 8f)
        assertEquals(1000f * 160f / 1216f, l, 0.5f)
        assertEquals(300f, r, 0.001f)
    }

    @Test
    fun `conservative cap is a hard upper bound over live cutouts`() {
        // 0.3.5 blocker: the physical hole (x=580 here) can sit inside the
        // wider fluid cloud — never lay out past the photographic cap.
        val (l, r) = LyricRender.textBand(1216f, 580f, true, 8f)
        assertEquals(160f, l, 1f)
        assertEquals(428f, r, 1f)
    }

    @Test
    fun `cutout inside the clock zone skips the lyric`() {
        // Effective edge inside the clock segment: empty band, no widening back.
        val (l, r) = LyricRender.textBand(1216f, 100f, true, 8f)
        assertEquals(r, l, 0.001f)
    }

    @Test
    fun `slider positions clamp inside the band`() {
        assertEquals(8f, LyricRender.clampInBand(-50f, 200f, 8f, 500f), 0.001f)
        assertEquals(300f, LyricRender.clampInBand(900f, 200f, 8f, 500f), 0.001f)
        assertEquals(154f, LyricRender.clampInBand(154f, 200f, 8f, 500f), 0.001f)
        assertEquals(8f, LyricRender.clampInBand(0f, 600f, 8f, 500f), 0.001f)
    }

    @Test
    fun `clock zone covers only the clock segment`() {
        val (l, r) = LyricRender.clockZone(1216f)
        assertEquals(0f, l, 0.001f)
        assertEquals(160f, r, 1f)
    }

    @Test
    fun `overlay route needs a really attached host window`() {
        // 0.3.3 regression: judging by mere host presence stranded both
        // windows detached when addView silently failed.
        assertEquals("a11y", LyricRender.pickRoute(hostPresent = true, hostAttached = true))
        assertEquals("local", LyricRender.pickRoute(hostPresent = true, hostAttached = false))
        assertEquals("local", LyricRender.pickRoute(hostPresent = false, hostAttached = false))
    }
}
