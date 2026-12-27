package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.exulansis404.callrecorder.app

/**
 * The optional "Clear sound" mode. It records both sides of a call directly, through a connection
 * to this phone's own Wireless debugging, so the sound does not depend on the speaker. When it is
 * off, not set up, or not working on a given phone, CallShed records through the microphone instead.
 */
class ClearSound(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var connected = false
    private var source: AdbShellSource? = null

    /** The user turned the mode on and has paired the phone at least once before. */
    fun looksReady(): Boolean =
        supported && appContext.app.settings.clearSound && appContext.app.settings.clearSoundReady

    /** Opens the call audio off the main thread and returns the source on the main thread, or null. */
    fun open(internet: Boolean, onResult: (AdbShellSource?) -> Unit) {
        Thread {
            val opened = runCatching { openBlocking(internet) }
                .onFailure { Log.w(TAG, "Clear sound unavailable: $it"); connected = false }
                .getOrNull()
            main.post { onResult(opened) }
        }.start()
    }

    private fun openBlocking(internet: Boolean): AdbShellSource {
        val manager = AdbManager.get(appContext)
        if (!connected) {
            connected = manager.connectTls(appContext, CONNECT_TIMEOUT_MS)
            check(connected) { "could not connect to Wireless debugging" }
        }
        val apk = appContext.applicationInfo.sourceDir
        val mode = if (internet) "internet" else "phone"
        val command = "shell:export CLASSPATH=$apk; exec app_process /system/bin " +
            "--nice-name=callshed_capture io.github.exulansis404.callrecorder.capture.CaptureMain $mode 2>/dev/null"
        val opened = AdbShellSource(manager.openStream(command))
        source = opened
        return opened
    }

    fun hearsOtherSide(): Boolean = source?.heardOtherSide ?: false

    fun close() {
        runCatching { source?.close() }
        source = null
    }

    companion object {
        private const val TAG = "CallRecorder"
        private const val CONNECT_TIMEOUT_MS = 10_000L

        /** Wireless debugging pairing needs Android 11. */
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        /**
         * Pairs the phone with the code it shows, then connects once so Android asks the user to
         * allow it. Runs on a background thread. Returns null on success, or a short reason.
         */
        fun pairAndConnect(context: Context, pairingPort: Int, code: String): String? {
            val manager = AdbManager.get(context)
            return try {
                if (!manager.pair("127.0.0.1", pairingPort, code)) return "pairing was refused"
                if (!manager.connectTls(context, CONNECT_TIMEOUT_MS)) return "could not connect after pairing"
                context.app.settings.clearSoundReady = true
                null
            } catch (e: Exception) {
                e.message ?: e.toString()
            }
        }
    }
}
