package io.github.tobuusagi.lyricbar

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

/**
 * First-run guide + persistent authorization status (§4.1).
 *
 * Notification access is a prerequisite for the whole perception layer: the
 * status row always shows the current state, and without authorization the
 * perception layer does not work — the app says so instead of dropping
 * lyrics silently.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var statusView: TextView
    private lateinit var settings: SettingsRepository
    private lateinit var watcher: SessionWatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)
        watcher = SessionWatcher(this)
        AutoResumeHook.attach(this)

        statusView = TextView(this).apply { setPadding(32, 32, 32, 32) }
        val grantButton = Button(this).apply {
            text = getString(R.string.open_notification_access)
            setOnClickListener { LyricNotificationListener.openSettings(this@MainActivity) }
        }
        val settingsButton = Button(this).apply {
            text = getString(R.string.open_settings)
            setOnClickListener {
                startActivity(android.content.Intent(this@MainActivity, SettingsActivity::class.java))
            }
        }
        val startButton = Button(this).apply {
            text = getString(R.string.start_perception)
            setOnClickListener {
                // Manual entry: same fixed ordering (window first, then service).
                PlaybackResumer.resume(
                    this@MainActivity,
                    OverlayHost.get(this@MainActivity),
                    settings,
                )
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(statusView)
            addView(grantButton)
            addView(startButton)
            addView(settingsButton)
        })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val sysGranted = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        val parsed = LyricNotificationListener.isAuthorized(this)
        statusView.text = if (sysGranted && parsed) {
            getString(R.string.status_ok)
        } else {
            getString(R.string.status_missing)
        }
    }
}
