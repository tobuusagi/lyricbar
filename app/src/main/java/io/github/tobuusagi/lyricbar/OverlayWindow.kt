package io.github.tobuusagi.lyricbar

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Status-bar lyric strip (0.3.0): the window sits at the very top (y=0) with
 * the status-bar height so the lyric line lives inside the status bar;
 * still unfocusable/untouchable, full width, fully transparent, laid out
 * edge-to-edge (no system-bar inset push-down, cutout areas drawable).
 *
 * Lock-screen behavior follows [LockScreenPolicy]: the caller passes the
 * persisted switch; if the ROM rejects the show-when-locked flag the window
 * is hidden automatically without crashing or leaving residue.
 */
class OverlayWindow(
    private val context: Context,
    private val renderer: LyricRenderer,
    private val windowType: Int = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var attached = false
    private var lastLockRequest: Boolean = false

    /** Status-bar height in px, or 0 when the resource is missing. */
    internal fun statusBarHeightPx(): Int =
        context.resources.let { res ->
            val resId = res.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) res.getDimensionPixelSize(resId) else 0
        }

    private fun barHeightPx(): Int {
        val h = statusBarHeightPx()
        return if (h > 0) h else (24f * context.resources.displayMetrics.density + 0.5f).toInt()
    }

    private fun params(showOnLock: Boolean) =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            barHeightPx(),
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            if (showOnLock) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    // FLAG_SHOW_WHEN_LOCKED path; callers on Q+ may prefer
                    // setShowWhenLocked on the host Activity — the window flag
                    // is the overlay-safe equivalent.
                    flags = flags or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                }
            }
        }

    /** Show the strip. Safe to call repeatedly. */
    fun show(showOnLockScreen: Boolean) {
        lastLockRequest = showOnLockScreen
        if (attached) return
        try {
            windowManager.addView(renderer.contentView(), params(showOnLockScreen))
            attached = true
            Log.i(LyricDiag.TAG, "overlay add ok type=$windowType")
        } catch (e: WindowManager.BadTokenException) {
            attached = false
            Log.i(LyricDiag.TAG, "overlay add fail BadToken")
        } catch (e: SecurityException) {
            // The ROM may reject only the show-when-locked flag while the
            // plain overlay would be fine: retry once without the flag before
            // giving up. Either way there is no crash and no residue.
            if (!showOnLockScreen) {
                Log.i(LyricDiag.TAG, "overlay add fail Security")
                return
            }
            try {
                windowManager.addView(renderer.contentView(), params(false))
                attached = true
                Log.i(LyricDiag.TAG, "overlay add ok type=$windowType retry-nolock")
            } catch (ignored: SecurityException) {
                Log.i(LyricDiag.TAG, "overlay add fail Security")
            }
        }
    }

    /** Re-apply the lock-screen flag after a settings change. */
    fun applyLockScreenPref(showOnLockScreen: Boolean) {
        lastLockRequest = showOnLockScreen
        if (!attached) return
        hide()
        show(showOnLockScreen)
    }

    fun hide() {
        if (!attached) return
        try {
            windowManager.removeView(renderer.contentView())
        } catch (ignored: IllegalArgumentException) {
        } finally {
            attached = false
        }
    }

    fun isAttached(): Boolean = attached
    fun lastLockRequest(): Boolean = lastLockRequest

    /** Exposed for tests: effective window flags for a given request. */
    internal fun flagsFor(showOnLockScreen: Boolean): Int = params(showOnLockScreen).flags

    companion object {
        /** True when the effective params carry the show-when-locked flag. */
        fun hasShowWhenLockedFlag(flags: Int): Boolean =
            flags and WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED != 0
    }
}
