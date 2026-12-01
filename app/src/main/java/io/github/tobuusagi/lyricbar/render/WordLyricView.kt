package io.github.tobuusagi.lyricbar.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.text.TextUtils
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import android.view.WindowInsets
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
    private val backingPaint = Paint().apply { color = Color.BLACK }

    @Volatile private var line: LyricLine? = null
    @Volatile private var positionMs: Long = 0L
    @Volatile private var visible: Boolean = false
    @Volatile private var lengthScale: Float = 1f
    @Volatile private var align: Int = 0
    @Volatile private var strip: Bitmap? = null
    @Volatile private var stripDark: Boolean = false

    // Central capsule left edge from the root insets (px in view coordinates).
    // The capsule is system-drawn and always on top: text and background
    // never cross it, never reach the right-side icons.
    @Volatile private var capsuleLeft: Float = -1f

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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && width > 0) {
            val cutout = insets.displayCutout
            if (cutout != null) {
                var left = -1f
                for (rect in cutout.boundingRects) {
                    val cx = rect.centerX()
                    if (cx > width * 0.15f && cx < width * 0.85f) {
                        left = if (left < 0) rect.left.toFloat() else left.coerceAtMost(rect.left.toFloat())
                    }
                }
                capsuleLeft = left
            }
        }
        return super.onApplyWindowInsets(insets)
    }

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
        val basePx = 15f * scaledDensity * lengthScale
        textPaint.textSize = basePx
        sungPaint.textSize = basePx

        val full = l.text
        // 0.3.5: the whole line always lives in the LEFT empty strip —
        // clock right edge to capsule left edge. Never full width, never right.
        val (bandL, bandR) = LyricRender.textBand(
            w,
            capsuleLeft,
            capsuleLeft >= 0f,
            margin,
        )
        if (bandR <= bandL) return
        val fit = LyricRender.fitSize(basePx, textPaint.measureText(full), bandR - bandL, 8f * scaledDensity)
        textPaint.textSize = fit.sizePx
        sungPaint.textSize = fit.sizePx
        val shown = if (fit.truncate) {
            TextUtils.ellipsize(full, textPaint, bandR - bandL, TextUtils.TruncateAt.END).toString()
        } else {
            full
        }
        val textW = textPaint.measureText(shown)
        val desiredLeft = when (align) {
            -1 -> bandL
            1 -> bandR - textW
            else -> (bandL + bandR - textW) / 2f
        }
        val left = LyricRender.clampInBand(desiredLeft, textW, bandL, bandR)

        // Hard clip: text and background can never cross the capsule or icons.
        val checkpoint = canvas.save()
        canvas.clipRect(0f, 0f, bandR, h)

        // Clock-cover zone only: opaque strip (or flat black before the first
        // sample) hides the clock; text sits on the transparent remainder.
        val (clockL, clockR) = LyricRender.clockZone(w)
        val bg = strip
        if (bg != null && !bg.isRecycled && bg.width > 0 && bg.height > 0) {
            canvas.drawBitmap(bg, null, RectF(clockL, 0f, clockR, h), null)
        } else {
            canvas.drawRect(clockL, 0f, clockR, h, backingPaint)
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
            canvas.restoreToCount(checkpoint)
            return
        }
        val words = l.words
        if (words.isEmpty()) {
            sungPaint.color = base
            canvas.drawText(shown, left, y, sungPaint)
            canvas.restoreToCount(checkpoint)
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
        canvas.restoreToCount(checkpoint)
    }
}
