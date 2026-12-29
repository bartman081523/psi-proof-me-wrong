package com.psi.proofmewrong.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.psi.proofmewrong.R
import com.psi.proofmewrong.ui.OverlayPromptActivity

/**
 * Foreground service that immediately raises an opaque full-screen TYPE_APPLICATION_OVERLAY
 * shield over any incoming dialer / heads-up notification so zero caller info leaks
 * before the user makes their prediction in OverlayPromptActivity.
 */
class OverlayWindowService : Service() {

    companion object {
        private const val CHANNEL_ID = "psi_overlay_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_DISMISS_SHIELD = "com.psi.proofmewrong.ACTION_DISMISS_SHIELD"

        @Volatile
        private var activeInstance: OverlayWindowService? = null

        fun dismissShield() {
            activeInstance?.let { service ->
                service.removeShieldView()
                service.stopForeground(STOP_FOREGROUND_REMOVE)
                service.stopSelf()
            }
        }
    }

    private var windowManager: WindowManager? = null
    private var shieldView: View? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        windowManager = getSystemService(WindowManager::class.java)
        createNotificationChannel()
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.shield_notification_text))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS_SHIELD) {
            removeShieldView()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        // Immediately cover the entire screen (including dialer & heads-up area)
        if (Settings.canDrawOverlays(this)) {
            showOpaqueShield()
        }

        val promptIntent = Intent(this, OverlayPromptActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        startActivity(promptIntent)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeShieldView()
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun showOpaqueShield() {
        if (shieldView != null) return
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F19"))
            val label = TextView(this@OverlayWindowService).apply {
                text = getString(R.string.shield_loading_text)
                setTextColor(Color.parseColor("#E6EAF5"))
                textSize = 16f
                gravity = Gravity.CENTER
            }
            addView(
                label,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching {
            windowManager?.addView(container, params)
            shieldView = container
        }
    }

    private fun removeShieldView() {
        val view = shieldView ?: return
        shieldView = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Psi Overlay Service",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }
}
