package io.github.tobuusagi.lyricbar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * First-run guide: notification access is a prerequisite for the whole
 * perception layer. Also requests media/audio permissions and hosts the
 * manual perception entry point.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val REQUEST_MEDIA = 1001
    }

    private lateinit var statusView: TextView
    private lateinit var parseStatusView: TextView
    private lateinit var settings: SettingsRepository
    private lateinit var watcher: SessionWatcher
    private val uiHandler = Handler(Looper.getMainLooper())
    private val statusTicker = object : Runnable {
        override fun run() {
            refreshStatus()
            uiHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)
        watcher = SessionWatcher(this)
        AutoResumeHook.attach(this)
        requestMediaPermission()

        statusView = TextView(this).apply { setPadding(32, 32, 32, 32) }
        parseStatusView = TextView(this).apply { setPadding(32, 0, 32, 32) }
        val grantButton = Button(this).apply {
            text = getString(R.string.open_notification_access)
            setOnClickListener { LyricNotificationListener.openSettings(this@MainActivity) }
        }
        val startButton = Button(this).apply {
            text = getString(R.string.start_perception)
            setOnClickListener {
                // Manual entry: window first, then the service.
                PlaybackResumer.resume(
                    this@MainActivity,
                    OverlayHost.get(this@MainActivity),
                    settings,
                )
            }
        }
        val settingsButton = Button(this).apply {
            text = getString(R.string.open_settings)
            setOnClickListener {
                startActivity(android.content.Intent(this@MainActivity, SettingsActivity::class.java))
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(statusView)
            addView(parseStatusView)
            addView(grantButton)
            addView(startButton)
            addView(settingsButton)
        })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        uiHandler.removeCallbacks(statusTicker)
        uiHandler.post(statusTicker)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(statusTicker)
        super.onPause()
    }

    private fun refreshStatus() {
        val sysGranted = androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        val parsed = LyricNotificationListener.isAuthorized(this)
        statusView.text = if (sysGranted && parsed) {
            getString(R.string.status_ok)
        } else {
            getString(R.string.status_missing)
        }
        parseStatusView.text = LyricDiag.lastStatusLine
    }

    private fun requestMediaPermission() {
        val perm = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(perm), REQUEST_MEDIA)
        }
    }
}
