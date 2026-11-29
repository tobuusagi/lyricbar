package io.github.tobuusagi.lyricbar

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Placeholder renderer: fixed white text on a translucent backing, exactly the
 * §7 acceptance style (white + backing, readable on light/dark pages). Replaced
 * by the Lyricon LyricPlayerView binding once the parsing layer exists.
 */
class PlaceholderLyricRenderer(context: Context) : LyricRenderer {
    private val textView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 15f
        gravity = Gravity.CENTER
        setBackgroundColor(0x99000000.toInt())
        setPadding(24, 8, 24, 8)
    }
    private val root = FrameLayout(context).apply {
        addView(textView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ))
    }

    override fun contentView(): View = root

    override fun showPlaceholder(text: String) {
        textView.text = text
    }

    override fun clear() {
        textView.text = ""
    }
}
