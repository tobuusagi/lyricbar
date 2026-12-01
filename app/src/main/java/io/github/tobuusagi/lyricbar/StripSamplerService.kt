package io.github.tobuusagi.lyricbar

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import io.github.tobuusagi.lyricbar.render.LyricRender

/**
 * Text geometry published by [render.WordLyricView] so the sampler screenshots
 * the screen strip directly below the lyric line (never the lyric itself).
 * Pixel units; [bandH] equals the overlay (status-bar) height.
 */
object StripRequest {
    @Volatile var active: Boolean = false
    @Volatile var x: Int = 0
    @Volatile var w: Int = 0
    @Volatile var bandH: Int = 0
}

/**
 * Latest sampled strip (in memory only — never saved, logged or transmitted)
 * plus whether its background counts as dark (black text) or bright.
 */
object StripResult {
    @Volatile var bitmap: Bitmap? = null
    @Volatile var dark: Boolean = false
}

/**
 * Accessibility sampler (0.3.0): screenshots only the narrow screen strip
 * below the lyric text via the system takeScreenshot API (Android 11+),
 * about 4 times a second, skipping while a capture is still in flight.
 * Screenshots below the status-bar band never include the lyric overlay.
 * When the service is off, lyrics still draw (white, no background).
 * Sampling failures keep the previous strip — never crash, never blank.
 */
class StripSamplerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var inFlight = false
    @Volatile private var flightStartMs = 0L
    private val flip = LyricRender.FlipDebouncer()
    private val loop = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 250)
        }
    }

    override fun onServiceConnected() {
        handler.removeCallbacks(loop)
        handler.post(loop)
    }

    override fun onInterrupt() {
        handler.removeCallbacks(loop)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        handler.removeCallbacks(loop)
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    private fun tick() {
        if (!StripRequest.active) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val now = SystemClock.elapsedRealtime()
        if (inFlight) {
            // A callback that never arrives must not wedge sampling forever.
            if (now - flightStartMs < 5000) return
            inFlight = false
        }
        val w = StripRequest.w
        val bandH = StripRequest.bandH
        if (w <= 0 || bandH <= 0) return
        inFlight = true
        flightStartMs = now
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        try {
                            handleScreenshot(result, StripRequest.x, w, bandH)
                        } catch (_: Exception) {
                            // Keep the previous strip on any failure.
                        } finally {
                            inFlight = false
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        android.util.Log.i(LyricDiag.TAG, "strip fail code=$errorCode")
                        inFlight = false
                    }
                },
            )
        } catch (_: Exception) {
            inFlight = false
        }
    }

    private fun handleScreenshot(result: ScreenshotResult, x: Int, w: Int, bandH: Int) {
        val buffer = result.hardwareBuffer ?: return
        val full = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: return
        try {
            val cx = x.coerceIn(0, (full.width - 1).coerceAtLeast(0))
            val cw = w.coerceAtMost(full.width - cx)
            if (cw <= 0) return
            // Source band: just below the status bar, so the lyric overlay
            // itself is never sampled.
            val cy = bandH.coerceIn(0, (full.height - 1).coerceAtLeast(0))
            val ch = bandH.coerceAtMost(full.height - cy)
            if (ch <= 0) return
            val crop = Bitmap.createBitmap(full, cx, cy, cw, ch)
            try {
                val small = Bitmap.createScaledBitmap(
                    crop,
                    (cw / 4).coerceAtLeast(1),
                    (ch / 4).coerceAtLeast(1),
                    true,
                )
                // Hardware bitmaps cannot be read back directly: copy to a
                // software bitmap first, otherwise getPixels throws and no
                // sample ever lands (white text + see-through background).
                val soft = small.copy(Bitmap.Config.ARGB_8888, false) ?: return
                try {
                    val buf = IntArray(soft.width * soft.height)
                    soft.getPixels(buf, 0, soft.width, 0, 0, soft.width, soft.height)
                    val lum = LyricRender.luminanceAvg(buf)
                    val dark = flip.update(lum)
                    StripResult.dark = dark
                    StripResult.bitmap = soft
                    // Diagnostic only: average luminance + decision, no image.
                    android.util.Log.i(
                        LyricDiag.TAG,
                        "strip lum=${"%.2f".format(lum)} text=${if (dark) "black" else "white"}",
                    )
                } finally {
                    if (soft !== small && !soft.isRecycled) soft.recycle()
                }
            } finally {
                if (!crop.isRecycled) crop.recycle()
            }
        } finally {
            // 'full' only aliases the hardware buffer; dropping the reference
            // lets GC reclaim the native memory. Never saved, logged or sent.
        }
    }
}
