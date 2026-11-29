package io.github.tobuusagi.lyricbar

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Overlay lyric strip skeleton: status-bar bottom area, touch passthrough,
 * fixed white-on-backing style (see [PlaceholderLyricRenderer]).
 *
 * Lock-screen behavior follows [LockScreenPolicy]: the caller passes the
 * persisted switch; if the ROM rejects the show-when-locked flag the window
 * is hidden automatically without crashing or leaving residue.
 */
class OverlayWindow(
    private val context: Context,
    private val renderer: LyricRenderer,
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var attached = false
    private var lastLockRequest: Boolean = false

    private fun params(showOnLock: Boolean) =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = context.resources.let { res ->
                val resId = res.getIdentifier("status_bar_height", "dimen", "android")
                if (resId > 0) res.getDimensionPixelSize(resId) else 0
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
        } catch (e: WindowManager.BadTokenException) {
            attached = false
        } catch (e: SecurityException) {
            // The ROM may reject only the show-when-locked flag while the
            // plain overlay would be fine: retry once without the flag before
            // giving up. Either way there is no crash and no residue.
            if (!showOnLockScreen) return
            try {
                windowManager.addView(renderer.contentView(), params(false))
                attached = true
            } catch (ignored: SecurityException) {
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
