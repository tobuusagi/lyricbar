package io.github.tobuusagi.lyricbar

import android.content.Context
import android.view.View
import io.github.tobuusagi.lyricbar.model.LyricLine
import io.github.tobuusagi.lyricbar.render.WordLyricView

/**
 * Pre-parsing placeholder: white text on a backing. Used until the parsing
 * layer resolves real lines; then the service swaps in [WordLyricView].
 */
class PlaceholderLyricRenderer(context: Context) : LyricRenderer {
    private val view = WordLyricView(context)

    override fun contentView(): View = view

    override fun showPlaceholder(text: String) {
        view.showLine(
            LyricLine(text = text, beginMs = 0L, endMs = null, words = emptyList()),
            0L,
        )
    }

    override fun showLines(lines: List<LyricLine>?, positionMs: Long) {
        val line = lines?.let { view.lineAt(it, positionMs) }
        view.showLine(line, positionMs)
    }

    override fun clear() {
        view.showLine(null, 0L)
    }
}
