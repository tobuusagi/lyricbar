package io.github.tobuusagi.lyricbar

import android.content.Context
import android.content.SharedPreferences

/** Setting keys and defaults. Lock-screen display defaults to ON (§7). */
object SettingsKeys {
    const val FILE = "lyricbar_settings"
    const val LOCK_SCREEN = "lockscreen_show"
    const val DEFAULT_LOCK_SCREEN = true
    const val LYRIC_LENGTH = "lyric_length"
    const val DEFAULT_LYRIC_LENGTH = 1.0f
    const val MIN_LYRIC_LENGTH = 0.6f
    const val MAX_LYRIC_LENGTH = 1.8f
    const val LYRIC_POSITION = "lyric_position"
    const val DEFAULT_LYRIC_POSITION = -1
}

/** Thin SharedPreferences wrapper. Pure defaults live in [SettingsKeys].
 * Constructor injection keeps the real class unit-testable on the JVM. */
class SettingsRepository(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        context.getSharedPreferences(SettingsKeys.FILE, Context.MODE_PRIVATE),
    )

    var showOnLockScreen: Boolean
        get() = prefs.getBoolean(SettingsKeys.LOCK_SCREEN, SettingsKeys.DEFAULT_LOCK_SCREEN)
        set(value) {
            prefs.edit().putBoolean(SettingsKeys.LOCK_SCREEN, value).apply()
        }

    /** Lyric length multiplier, clamped to 0.6–1.8, default 1. */
    var lyricLengthScale: Float
        get() = prefs.getFloat(SettingsKeys.LYRIC_LENGTH, SettingsKeys.DEFAULT_LYRIC_LENGTH)
            .coerceIn(SettingsKeys.MIN_LYRIC_LENGTH, SettingsKeys.MAX_LYRIC_LENGTH)
        set(value) {
            prefs.edit().putFloat(
                SettingsKeys.LYRIC_LENGTH,
                value.coerceIn(SettingsKeys.MIN_LYRIC_LENGTH, SettingsKeys.MAX_LYRIC_LENGTH),
            ).apply()
        }

    /** Lyric horizontal position: -1 left, 0 center, 1 right; default 0. */
    var lyricPosition: Int
        get() = prefs.getInt(SettingsKeys.LYRIC_POSITION, SettingsKeys.DEFAULT_LYRIC_POSITION)
            .let { if (it in -1..1) it else SettingsKeys.DEFAULT_LYRIC_POSITION }
        set(value) {
            prefs.edit().putInt(SettingsKeys.LYRIC_POSITION, value.coerceIn(-1, 1)).apply()
        }
}
