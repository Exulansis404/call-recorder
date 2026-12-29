package io.github.exulansis404.callrecorder.pause

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.app

/**
 * Keeps CallShed switched off while one of the chosen apps (usually a banking app) is open, then
 * switches it back on. A foreground service so the phone does not stop it while it waits; it watches
 * the front app itself, because the accessibility service that normally does that is off meanwhile.
 */
class PauseService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var restoreWireless = false
    private var endBy = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (started) return START_NOT_STICKY
        started = true
        goForeground()
        restoreWireless = SecureSettings.isWirelessDebuggingOn(this)
        SecureSettings.setWirelessDebugging(this, false)
        SecureSettings.setAccessibility(this, false)
        endBy = SystemClock.elapsedRealtime() + MAX_MS
        handler.post(watch)
        return START_NOT_STICKY
    }

    private val watch = object : Runnable {
        override fun run() {
            val awake = getSystemService(PowerManager::class.java)?.isInteractive ?: true
            val front = ForegroundApp.current(this@PauseService)
            val keepPaused = awake && front != null && front in app.settings.pauseApps &&
                SystemClock.elapsedRealtime() < endBy
            if (keepPaused) handler.postDelayed(this, INTERVAL_MS) else resume()
        }
    }

    private fun resume() {
        handler.removeCallbacksAndMessages(null)
        SecureSettings.setAccessibility(this, true)
        // Only when Clear sound is kept on; Android allows this only on Wi-Fi, so it is best effort.
        if (restoreWireless && app.settings.keepClearSound) SecureSettings.setWirelessDebugging(this, true)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        started = false
        super.onDestroy()
    }

    private fun goForeground() {
        val notification = Notifications(this).paused()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifications.ID_PAUSED, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifications.ID_PAUSED, notification)
        }
    }

    companion object {
        /** True while CallShed is paused for an app. */
        @Volatile
        var started = false
            private set

        private const val INTERVAL_MS = 1_500L
        private const val MAX_MS = 30 * 60 * 1000L

        fun start(context: Context) {
            if (!started) context.startForegroundService(Intent(context, PauseService::class.java))
        }
    }
}
