package io.github.tobuusagi.lyricbar

import android.util.Log

/**
 * Single diagnostics hub for the parsing layer (0.2.1).
 *
 * - [TAG] is the one logcat tag for every layer result code.
 * - [lastStatusLine] is the one-line resolve status shown in MainActivity.
 * Log lines never carry URLs, keys, or tokens — only result codes and counts.
 */
object LyricDiag {
    const val TAG = "LyricBar"

    @Volatile
    var lastStatusLine: String = "idle"
        private set

    @Volatile
    private var baseLine: String = "idle"

    fun report(statusLine: String) {
        baseLine = statusLine
        lastStatusLine = statusLine
        Log.i(TAG, statusLine)
    }

    /** Per-tick line refresh: updates the display without spamming logcat. */
    fun update(extra: String) {
        lastStatusLine = "$baseLine$extra"
    }

    fun reset() {
        baseLine = "idle"
        lastStatusLine = "idle"
    }

    /** mm:ss for the status line; pure and unit-tested. */
    fun formatMs(positionMs: Long): String {
        val totalSeconds = (positionMs.coerceAtLeast(0L) / 1000).toInt()
        val mm = totalSeconds / 60
        val ss = totalSeconds % 60
        return "%d:%02d".format(mm, ss)
    }
}
