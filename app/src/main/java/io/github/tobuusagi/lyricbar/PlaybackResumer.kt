package io.github.tobuusagi.lyricbar

import android.content.Context

/**
 * Fixed resume ordering (§5.6): when playback returns after the service was
 * stopped, the overlay window MUST be shown first and only then may the
 * foreground service start (targetSdk 35 background-start exemption via the
 * visible overlay). Every resume path goes through [resume].
 */
object PlaybackResumer {
    fun resume(context: Context, overlay: OverlayWindow, settings: SettingsRepository) {
        overlay.show(settings.showOnLockScreen)
        LyricPerceptionService.start(context)
    }
}
