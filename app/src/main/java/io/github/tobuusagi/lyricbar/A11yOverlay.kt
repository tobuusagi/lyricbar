package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.render.WordLyricView

/**
 * Bridge to the accessibility-hosted overlay (0.3.2 z-order bet).
 *
 * TYPE_ACCESSIBILITY_OVERLAY windows must be added by an enabled
 * accessibility service, so [StripSamplerService] hosts the window while the
 * perception service keeps driving content and visibility through [Host].
 * When no host is connected (service off), the perception service falls back
 * to its own TYPE_APPLICATION_OVERLAY window.
 */
object A11yOverlay {

    interface Host {
        fun view(): WordLyricView
        fun setVisible(visible: Boolean, showOnLock: Boolean)
        fun isAttached(): Boolean
    }

    @Volatile
    var host: Host? = null
}
