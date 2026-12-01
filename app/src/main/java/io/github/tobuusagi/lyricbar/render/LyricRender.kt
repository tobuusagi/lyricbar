package io.github.tobuusagi.lyricbar.render

/**
 * Pure layout/luminance math for the status-bar lyric view (0.3.0).
 * No Android dependencies — fully JVM-unit-testable.
 */
object LyricRender {

    /** Result of fitting one lyric line into the available width. */
    data class FitResult(val sizePx: Float, val truncate: Boolean)

    /**
     * Shrink-to-fit: target size unless the text would overflow, down to
     * [minPx]; below that the text must be truncated.
     */
    fun fitSize(targetPx: Float, textWidthPx: Float, maxWidthPx: Float, minPx: Float): FitResult {
        if (textWidthPx <= 0f || maxWidthPx <= 0f) return FitResult(targetPx, false)
        if (textWidthPx <= maxWidthPx) return FitResult(targetPx, false)
        val shrunk = targetPx * (maxWidthPx / textWidthPx)
        return if (shrunk < minPx) FitResult(minPx, true) else FitResult(shrunk, false)
    }

    /** Clamp the text block so it stays fully on screen with [margin] each side. */
    fun clampLeft(desiredLeft: Float, textWidth: Float, viewWidth: Float, margin: Float): Float {
        if (textWidth >= viewWidth - 2 * margin) return margin
        return desiredLeft.coerceIn(margin, viewWidth - margin - textWidth)
    }

    /**
     * Rec.709 relative-luminance average over ARGB_8888 pixels; dark (black
     * text) below the 0.5 threshold, bright (white text) at or above it.
     */
    fun isDarkBackground(pixels: IntArray): Boolean =
        pixels.isNotEmpty() && luminanceAvg(pixels) < 0.5

    /** Clamps the text block inside [bandLeft, bandRight]. */
    fun clampInBand(desiredLeft: Float, textWidth: Float, bandLeft: Float, bandRight: Float): Float {
        if (textWidth >= bandRight - bandLeft) return bandLeft
        return desiredLeft.coerceIn(bandLeft, bandRight - textWidth)
    }

    /**
     * Conservative device proportions (OnePlus PKX110 screenshots, 1216px wide):
     * clock right edge ≈ x=160, fluid-cloud left edge ≈ x=428. Used only as
     * ratios; live cutout rects win whenever they are available.
     */
    const val CLOCK_RIGHT_RATIO = 160f / 1216f
    const val CLOUD_LEFT_RATIO = 428f / 1216f

    /**
     * Lyric text band (0.3.5, hardened): ALWAYS the left empty strip.
     * The conservative photographic cap (cloud left edge ratio) is a HARD
     * upper bound: a live punch-hole rect may only narrow it, never widen it,
     * because the hole can sit inside a wider fluid cloud. When the effective
     * edge lands inside the clock zone the band is empty and the caller must
     * skip the lyric instead of widening back.
     *
     * @param cloudLeft live capsule left edge, ignored unless [hasCloud].
     */
    fun textBand(viewWidth: Float, cloudLeft: Float, hasCloud: Boolean, margin: Float): Pair<Float, Float> {
        val start = maxOf(margin, viewWidth * CLOCK_RIGHT_RATIO)
        val cap = viewWidth * CLOUD_LEFT_RATIO
        if (!hasCloud) return if (cap > start) start to cap else start to start
        // A real hole may only narrow the conservative cap, never widen it.
        // A hole reaching into the clock zone leaves no band: skip the lyric.
        if (cloudLeft <= start) return start to start
        val end = minOf(cloudLeft, cap)
        return if (end > start) start to end else start to start
    }

    /** Clock-cover zone: the opaque background is painted here and only here. */
    fun clockZone(viewWidth: Float): Pair<Float, Float> = 0f to (viewWidth * CLOCK_RIGHT_RATIO)

    /** Rec.709 average luminance in 0..1 (empty defaults to bright 1). */
    fun luminanceAvg(pixels: IntArray): Float {
        if (pixels.isEmpty()) return 1f
        var sum = 0.0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
        }
        return (sum / pixels.size).toFloat()
    }

    /**
     * Hysteresis flip-flop against flicker at the threshold (0.5 ± 0.05):
     * dark stays dark until luminance reaches 0.55, bright stays bright
     * until it drops to 0.45, so a shimmering boundary sampled at 4Hz
     * cannot strobe black/white.
     */
    class FlipDebouncer(
        private val low: Float = 0.45f,
        private val high: Float = 0.55f,
        var dark: Boolean = false,
    ) {
        fun update(luminance: Float): Boolean {
            dark = if (dark) luminance < high else luminance < low
            return dark
        }
    }

    /**
     * Display route decision (0.3.3): the accessibility overlay is used only
     * when its host exists AND its window is really attached. Judging by mere
     * host presence strands both windows detached when addView silently fails.
     */
    fun pickRoute(hostPresent: Boolean, hostAttached: Boolean): String =
        if (hostPresent && hostAttached) "a11y" else "local"
}
