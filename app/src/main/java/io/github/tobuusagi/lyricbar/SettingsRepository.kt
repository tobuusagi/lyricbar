package io.github.tobuusagi.lyricbar

import android.content.Context
import android.content.SharedPreferences

/** Setting keys and defaults. Lock-screen display defaults to ON (§7). */
object SettingsKeys {
    const val FILE = "lyricbar_settings"
    const val LOCK_SCREEN = "lockscreen_show"
    const val DEFAULT_LOCK_SCREEN = true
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
}
