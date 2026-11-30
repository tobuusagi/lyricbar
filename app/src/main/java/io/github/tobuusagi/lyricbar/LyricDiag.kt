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

    fun report(statusLine: String) {
        lastStatusLine = statusLine
        Log.i(TAG, statusLine)
    }
}
