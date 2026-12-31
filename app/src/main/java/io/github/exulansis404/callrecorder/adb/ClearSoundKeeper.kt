package io.github.exulansis404.callrecorder.adb

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import java.util.concurrent.Executors

/**
 * Notices when Clear sound has been turned off, which a restart of the phone does. With "Keep Clear
 * sound on" it is started again as soon as there is Wi-Fi; otherwise the user is told what to do.
 */
class ClearSoundKeeper(context: Context) {
    private val app = context.app
    private val helper = ClearSoundHelper(app)
    private val main = Handler(Looper.getMainLooper())
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val firstCheck = Runnable { check() }

    private val wifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = check()
    }

    fun start() {
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        connectivity.registerNetworkCallback(request, wifi)
        // A phone that has just started gets some time to find its Wi-Fi.
        main.postDelayed(firstCheck, FIRST_CHECK_MS)
    }

    fun stop() {
        main.removeCallbacks(firstCheck)
        connectivity.unregisterNetworkCallback(wifi)
    }

    private fun check() = worker.execute {
        val settings = app.settings
        val notifications = Notifications(app)
        if (!ClearSound.supported || !settings.clearSound) {
            notifications.withdrawClearSoundOff()
            return@execute
        }
        when (Privileged.chosen(app)) {
            // Root keeps working across restarts, so there is nothing to put right or warn about.
            ClearMode.ROOT -> notifications.withdrawClearSoundOff()
            // Shizuku does not use Wireless debugging; after a restart it must be started again.
            ClearMode.SHIZUKU ->
                if (Privileged.shizukuGranted()) notifications.withdrawClearSoundOff()
                else notifications.clearSoundOff(R.string.clear_sound_off_shizuku)
            // Wireless debugging: turn it back on if we can, else tell the user how.
            ClearMode.ADB -> {
                if (!settings.clearSoundReady) {
                    notifications.withdrawClearSoundOff()
                    return@execute
                }
                val working = if (settings.keepClearSound) restore() else isWirelessDebuggingOn(app)
                when {
                    working -> notifications.withdrawClearSoundOff()
                    settings.keepClearSound && !isOnWifi(app) -> notifications.clearSoundOff(R.string.clear_sound_off_waiting)
                    else -> notifications.clearSoundOff(R.string.clear_sound_off_help)
                }
            }
        }
    }

    private fun restore(): Boolean {
        val running = helper.isRunning()
        if (running && (helper.isCurrent || !isOnWifi(app))) return true
        repeat(ATTEMPTS) { attempt ->
            if (attempt > 0) Thread.sleep(RETRY_PAUSE_MS)
            if (!isOnWifi(app)) return false
            try {
                turnOnWirelessDebugging()
                helper.start()
                Log.i(TAG, "Clear sound is on again")
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Clear sound could not be turned on again: $e")
            }
        }
        return running && helper.isRunning()
    }

    private fun turnOnWirelessDebugging() {
        if (app.checkSelfPermission(WRITE_SECURE_SETTINGS) == PERMISSION_GRANTED && !isWirelessDebuggingOn(app)) {
            Settings.Global.putInt(app.contentResolver, WIRELESS_DEBUGGING, 1)
        }
    }

    companion object {
        private const val TAG = "CallRecorder"
        private const val WIRELESS_DEBUGGING = "adb_wifi_enabled"
        private const val FIRST_CHECK_MS = 30_000L
        private const val ATTEMPTS = 3
        private const val RETRY_PAUSE_MS = 10_000L

        /** One at a time, so that two helpers are never started together. */
        private val worker = Executors.newSingleThreadExecutor()

        /** Starts or ends the helper. [onDone] gets null, or what went wrong, on the main thread. */
        fun setEnabled(context: Context, enabled: Boolean, onDone: (String?) -> Unit = {}) {
            val app = context.app
            worker.execute {
                val helper = ClearSoundHelper(app)
                val problem = runCatching { if (enabled) helper.start() else helper.stop() }
                    .exceptionOrNull()?.let { it.message ?: it.toString() }
                Handler(Looper.getMainLooper()).post {
                    if (problem == null) app.settings.keepClearSound = enabled
                    onDone(problem)
                }
            }
        }

        /**
         * Shows or clears the "Clear sound is off" notice from the current state, from anywhere —
         * when the app opens, when a recording falls back to the microphone, or during a call. This
         * is how the user finds out Shizuku has stopped (after a reboot, or after Wireless/USB
         * debugging was toggled) instead of silently recording on the microphone.
         */
        fun refreshNotice(context: Context) {
            val app = context.app
            val notifications = Notifications(app)
            if (!ClearSound.supported || !app.settings.clearSound) {
                notifications.withdrawClearSoundOff()
                return
            }
            when (Privileged.chosen(app)) {
                // Root stays working across reboots, so there is nothing to warn about.
                ClearMode.ROOT -> notifications.withdrawClearSoundOff()
                ClearMode.SHIZUKU ->
                    if (Privileged.shizukuGranted()) notifications.withdrawClearSoundOff()
                    else notifications.clearSoundOff(R.string.clear_sound_off_shizuku)
                ClearMode.ADB ->
                    if (!app.settings.clearSoundReady || isWirelessDebuggingOn(app)) notifications.withdrawClearSoundOff()
                    else notifications.clearSoundOff(R.string.clear_sound_off_help)
            }
        }

        /** Android allows Wireless debugging only while the phone is on Wi-Fi. */
        fun isOnWifi(context: Context): Boolean {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            @Suppress("DEPRECATION") // The replacement only reports changes.
            return connectivity.allNetworks.any {
                connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }

        @SuppressLint("InlinedApi")
        private fun isWirelessDebuggingOn(context: Context) =
            runCatching { Settings.Global.getInt(context.contentResolver, WIRELESS_DEBUGGING, 0) == 1 }.getOrDefault(true)
    }
}
