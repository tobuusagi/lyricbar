package io.github.tobuusagi.lyricbar

import android.content.Context

/**
 * Fixed resume ordering (§5.6): when playback returns after the service was
 * stopped, the overlay window MUST be shown first and only then may the
 * foreground service start (targetSdk 35 background-start exemption via the
 * visible overlay). Every resume path goes through [resume].
 */
object PlaybackResumer {
    /**
     * Fixed ordering: show the window first, only then start the service
     * (targetSdk 35 background-start exemption via the visible overlay).
     * Every resume path funnels through here; unit-tested with recording lambdas.
     */
    fun showThenStart(showWindow: () -> Unit, startService: () -> Unit) {
        showWindow()
        startService()
    }

    fun resume(context: Context, overlay: OverlayWindow, settings: SettingsRepository) =
        showThenStart(
            showWindow = { overlay.show(settings.showOnLockScreen) },
            startService = { LyricPerceptionService.start(context) },
        )

    /** Auto-resume entry: notification-listener callback after 30-min stop. */
    fun resumeFromBackground(context: Context) {
        val app = context.applicationContext
        resume(app, OverlayHost.get(app), SettingsRepository(app))
    }
}
