package io.github.tobuusagi.lyricbar.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextUtils
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import io.github.tobuusagi.lyricbar.StripRequest
import io.github.tobuusagi.lyricbar.model.LyricLine

/**
 * Status-bar lyric view (0.3.0): no full-width backing — only a narrow
 * screenshot strip behind the text (when the sampler service provides one),
 * single line, shrink-to-fit down to 8sp then truncate, left/center/right
 * alignment clamped on screen, sung part opaque and unsung part same color
 * at ~0.45 alpha, black text on bright strips and white otherwise.
 */
class WordLyricView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f * scaledDensity
        textAlign = Paint.Align.LEFT
    }
    private val sungPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f * scaledDensity
        textAlign = Paint.Align.LEFT
    }

    @Volatile private var line: LyricLine? = null
    @Volatile private var positionMs: Long = 0L
    @Volatile private var visible: Boolean = false
    @Volatile private var lengthScale: Float = 1f
    @Volatile private var align: Int = 0
    @Volatile private var strip: Bitmap? = null
    @Volatile private var stripDark: Boolean = false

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

    /** Length multiplier (0.6–1.8) and alignment (-1 left, 0 center, 1 right). */
    fun setLyricStyle(lengthScale: Float, position: Int) {
        this.lengthScale = lengthScale.coerceIn(0.6f, 1.8f)
        this.align = position.coerceIn(-1, 1)
        invalidate()
    }

    /** Screenshot strip behind the text; null means transparent, white text. */
    fun setStrip(bitmap: Bitmap?, darkBackground: Boolean) {
        this.strip = bitmap
        this.stripDark = darkBackground
        invalidate()
    }

    /** Pure lookup used by tests and the service tick. */
    fun lineAt(lines: List<LyricLine>, positionMs: Long): LyricLine? =
        lookupLine(lines, positionMs)

    companion object {
        const val LAST_LINE_FALLBACK_MS = 10_000L
        const val UNSUNG_ALPHA = 115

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

        val margin = 8f * density
        val pad = 4f * density
        val basePx = 15f * scaledDensity * lengthScale
        textPaint.textSize = basePx
        sungPaint.textSize = basePx

        val full = l.text
        val fit = LyricRender.fitSize(basePx, textPaint.measureText(full), w - 2 * margin, 8f * scaledDensity)
        textPaint.textSize = fit.sizePx
        sungPaint.textSize = fit.sizePx
        val shown = if (fit.truncate) {
            TextUtils.ellipsize(full, textPaint, w - 2 * margin, TextUtils.TruncateAt.END).toString()
        } else {
            full
        }
        val textW = textPaint.measureText(shown)
        val desiredLeft = when (align) {
            -1 -> margin
            1 -> w - margin - textW
            else -> (w - textW) / 2f
        }
        val left = LyricRender.clampLeft(desiredLeft, textW, w, margin)

        // Narrow screenshot strip behind the text only (never full width).
        val bg = strip
        if (bg != null && !bg.isRecycled && bg.width > 0 && bg.height > 0) {
            val dw = textW + 2 * pad
            canvas.drawBitmap(bg, null, android.graphics.RectF(left - pad, 0f, left - pad + dw, h), null)
        }

        // Publish the text geometry so the sampler screenshots below it.
        StripRequest.x = left.toInt()
        StripRequest.w = textW.toInt()
        StripRequest.bandH = h.toInt()

        val base = if (stripDark) Color.BLACK else Color.WHITE
        val y = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        if (fit.truncate) {
            sungPaint.color = base
            canvas.drawText(shown, left, y, sungPaint)
            return
        }
        val words = l.words
        if (words.isEmpty()) {
            sungPaint.color = base
            canvas.drawText(shown, left, y, sungPaint)
            return
        }
        // Sung part opaque, unsung part same color at ~0.45 alpha.
        sungPaint.color = base
        textPaint.color = Color.argb(
            UNSUNG_ALPHA,
            Color.red(base), Color.green(base), Color.blue(base),
        )
        val fullJoined = words.joinToString("") { it.text }
        val sungLen = words.filter { it.beginMs <= positionMs }.sumOf { it.text.length }
        // Map word timings onto the shown (untruncated here) text.
        val shownSungLen = (sungLen * shown.length / fullJoined.length.coerceAtLeast(1)).coerceIn(0, shown.length)
        val sung = shown.take(shownSungLen)
        val rest = shown.drop(shownSungLen)
        var cx = left
        if (sung.isNotEmpty()) {
            canvas.drawText(sung, cx, y, sungPaint)
            cx += sungPaint.measureText(sung)
        }
        if (rest.isNotEmpty()) {
            canvas.drawText(rest, cx, y, textPaint)
        }
    }
}
