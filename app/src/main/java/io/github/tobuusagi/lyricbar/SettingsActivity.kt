package io.github.tobuusagi.lyricbar

import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Settings page: lock-screen switch, lyric length (0.6–1.8) and position
 * (left/center/right) sliders — all persisted and applied immediately.
 * Also explains the optional accessibility sampler service that paints the
 * narrow screen strip behind the lyric text.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository
    private lateinit var lengthValue: TextView
    private lateinit var positionValue: TextView
    private lateinit var lengthBar: SeekBar
    private lateinit var positionBar: SeekBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)

        val lockLabel = TextView(this).apply {
            text = getString(R.string.lock_screen_title)
            setPadding(32, 32, 32, 8)
        }
        val toggle = Switch(this).apply {
            text = getString(R.string.lock_screen_summary)
            isChecked = settings.showOnLockScreen
            setOnCheckedChangeListener { _, checked ->
                settings.showOnLockScreen = checked
            }
        }
        val lengthLabel = TextView(this).apply {
            text = getString(R.string.length_title)
            setPadding(32, 32, 32, 8)
        }
        lengthValue = TextView(this).apply { setPadding(32, 0, 32, 0) }
        lengthBar = SeekBar(this).apply {
            max = 120
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) settings.lyricLengthScale = 0.6f + p / 120f * 1.2f
                    refreshLength()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        val positionLabel = TextView(this).apply {
            text = getString(R.string.position_title)
            setPadding(32, 32, 32, 8)
        }
        positionValue = TextView(this).apply { setPadding(32, 0, 32, 0) }
        positionBar = SeekBar(this).apply {
            max = 2
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) settings.lyricPosition = p - 1
                    refreshPosition()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        val a11yLabel = TextView(this).apply {
            text = getString(R.string.strip_a11y_title)
            setPadding(32, 32, 32, 8)
        }
        val a11ySummary = TextView(this).apply {
            text = getString(R.string.strip_a11y_summary)
            setPadding(32, 0, 32, 8)
        }
        val a11yButton = Button(this).apply {
            text = getString(R.string.open_accessibility)
            setOnClickListener {
                startActivity(android.content.Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(lockLabel)
            addView(toggle)
            addView(lengthLabel)
            addView(lengthValue)
            addView(lengthBar)
            addView(positionLabel)
            addView(positionValue)
            addView(positionBar)
            addView(a11yLabel)
            addView(a11ySummary)
            addView(a11yButton)
        })
    }

    override fun onResume() {
        super.onResume()
        refreshLength()
        refreshPosition()
    }

    private fun refreshLength() {
        val v = settings.lyricLengthScale
        lengthBar.progress = ((v - 0.6f) / 1.2f * 120f + 0.5f).toInt().coerceIn(0, 120)
        lengthValue.text = getString(R.string.length_summary) + "：×" + "%.2f".format(v)
    }

    private fun positionName(p: Int): String = when (p) {
        -1 -> getString(R.string.position_left)
        1 -> getString(R.string.position_right)
        else -> getString(R.string.position_center)
    }

    private fun refreshPosition() {
        val v = settings.lyricPosition
        positionBar.progress = (v + 1).coerceIn(0, 2)
        positionValue.text = positionName(v)
    }
}
