package io.github.tobuusagi.lyricbar

import android.view.View
import io.github.tobuusagi.lyricbar.model.LyricLine

/**
 * Rendering contract for the overlay lyric strip.
 *
 * Implementations: [io.github.tobuusagi.lyricbar.render.WordLyricView]
 * (real rendering, self-drawn word highlight), [PlaceholderLyricRenderer]
 * (pre-parsing placeholder).
 */
interface LyricRenderer {
    /** Content view that [OverlayWindow] shows. */
    fun contentView(): View

    /** Show a plain placeholder line (parsing layer not ready / resolving). */
    fun showPlaceholder(text: String)

    /** Show parsed lines at the given position; null hides content. */
    fun showLines(lines: List<LyricLine>?, positionMs: Long)

    /** Clear any shown content (track change / parse failure leaves no residue). */
    fun clear()
}
