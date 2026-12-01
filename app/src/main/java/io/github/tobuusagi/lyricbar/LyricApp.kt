package io.github.tobuusagi.lyricbar

import android.app.Application

/**
 * Process entry: wires the auto-resume hook at every process start, so the
 * overlay + service can come back from a player notification even when the
 * user never opened the app UI in this process lifetime.
 */
class LyricApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AutoResumeHook.attach(this)
    }
}
