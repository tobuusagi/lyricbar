package io.github.tobuusagi.lyricbar

import android.view.View

/**
 * Rendering contract for the overlay lyric line. The real implementation will
 * reuse the Lyricon LyricPlayerView (lyric/view); until the parsing layer
 * lands (gate F1), [PlaceholderLyricRenderer] holds the slot so the window
 * skeleton and lifecycle can ship and be tested now.
 *
 * Deliberately display-only: no duration, no matching, no parsing here.
 */
interface LyricRenderer {
    /** Attach the content view that [OverlayWindow] should show. */
    fun contentView(): View

    /** Show a plain placeholder line (parsing layer not ready). */
    fun showPlaceholder(text: String)

    /** Clear any shown content (track change / parse failure leaves no residue). */
    fun clear()
}
