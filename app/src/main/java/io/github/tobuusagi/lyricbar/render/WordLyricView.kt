package io.github.tobuusagi.lyricbar.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import io.github.tobuusagi.lyricbar.model.LyricLine

/**
 * Self-drawn word-highlight lyric view (no Lyricon dependency).
 *
 * - Lines with timed words: words at/after [positionMs] stay white, earlier
 *   words render highlighted. Lines without word timings render whole.
 * - Last-line fallback: a line with endMs == null stays until pause /
 *   track change, and hides 10s after its begin as a display兜底.
 */
class WordLyricView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f * resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }
    private val sungPaint = Paint(textPaint).apply {
        color = Color.parseColor("#FFD54F")
    }
    private val backingPaint = Paint().apply {
        color = 0x99000000.toInt()
    }

    @Volatile private var line: LyricLine? = null
    @Volatile private var positionMs: Long = 0L
    @Volatile private var visible: Boolean = false

    fun showLine(line: LyricLine?, positionMs: Long) {
        this.line = line
        this.positionMs = positionMs
        this.visible = line != null
        invalidate()
    }

    fun hideContent() {
        visible = false
        invalidate()
    }

    /** Pure lookup used by tests and the service tick. */
    fun lineAt(lines: List<LyricLine>, positionMs: Long): LyricLine? =
        lookupLine(lines, positionMs)

    companion object {
        const val LAST_LINE_FALLBACK_MS = 10_000L

        /** Pure line lookup: latest begin <= pos; ended lines only before end; open last line within fallback. */
        fun lookupLine(lines: List<LyricLine>, positionMs: Long, fallbackMs: Long = LAST_LINE_FALLBACK_MS): LyricLine? {
            var best: LyricLine? = null
            for (l in lines) {
                if (positionMs < l.beginMs) break
                best = l
            }
            if (best == null) return null
            val end = best.endMs
            if (end != null) return if (positionMs < end) best else null
            return if (positionMs - best.beginMs <= fallbackMs) best else null
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val l = line
        if (!visible || l == null || l.text.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        canvas.drawRect(0f, 0f, w, h, backingPaint)
        val x = w / 2f
        val y = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        val words = l.words
        if (words.isEmpty()) {
            canvas.drawText(l.text, x, y, textPaint)
            return
        }
        val full = words.joinToString("") { it.text }
        val sungLen = words.filter { it.beginMs <= positionMs }.sumOf { it.text.length }
        val sung = full.take(sungLen)
        val rest = full.drop(sungLen)
        // Center the whole line, then draw the sung part highlighted.
        var cx = x - (textPaint.measureText(sung) + textPaint.measureText(rest)) / 2
        if (sung.isNotEmpty()) {
            canvas.drawText(sung, cx + textPaint.measureText(sung) / 2, y, sungPaint)
            cx += textPaint.measureText(sung)
        }
        if (rest.isNotEmpty()) {
            canvas.drawText(rest, cx + textPaint.measureText(rest) / 2, y, textPaint)
        }
    }
}
