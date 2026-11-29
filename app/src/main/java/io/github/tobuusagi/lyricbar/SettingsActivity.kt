package io.github.tobuusagi.lyricbar

import android.os.Bundle
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Settings page. Currently hosts the lock-screen lyric switch
 * (default ON, persisted). ROMs that refuse the show-when-locked flag
 * hide the window automatically — see [LockScreenPolicy]/[OverlayWindow].
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)

        val label = TextView(this).apply {
            text = getString(R.string.lock_screen_title)
            setPadding(32, 32, 32, 8)
        }
        val toggle = Switch(this).apply {
            text = getString(R.string.lock_screen_summary)
            isChecked = settings.showOnLockScreen
            setOnCheckedChangeListener { _: CompoundButton, checked: Boolean ->
                settings.showOnLockScreen = checked
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(toggle)
        })
    }
}
