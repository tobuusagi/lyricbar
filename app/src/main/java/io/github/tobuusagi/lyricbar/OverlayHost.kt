package io.github.tobuusagi.lyricbar

import android.content.Context

/**
 * Process-wide single overlay host: MainActivity (manual entry), the
 * foreground service and the auto-resume path all share one [OverlayWindow]
 * so resume paths can never stack duplicate bars.
 */
object OverlayHost {
    @Volatile
    private var overlay: OverlayWindow? = null

    @Synchronized
    fun get(context: Context): OverlayWindow {
        return overlay ?: OverlayWindow(
            context.applicationContext,
            PlaceholderLyricRenderer(context.applicationContext),
        ).also { overlay = it }
    }

    @Synchronized
    fun peek(): OverlayWindow? = overlay

    /** Test/seam hook only. */
    @Synchronized
    internal fun resetForTests() {
        overlay = null
    }
}
