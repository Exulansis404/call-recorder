package io.github.exulansis404.callrecorder.adb

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.Signal
import io.github.exulansis404.callrecorder.app

/**
 * Pairs CallShed with this phone's own Wireless debugging. The user stays on Android's pairing
 * screen and answers a notification, so this has to go on without any of CallShed's screens.
 * Main thread only.
 */
@SuppressLint("StaticFieldLeak") // Only ever holds the application.
object ClearSoundSetup {
    private const val SEARCH_TIMEOUT_MS = 5 * 60 * 1000L

    private val main = Handler(Looper.getMainLooper())
    private var pairingPort: Int? = null

    var running = false
        private set

    /** Fires when [running] changes. */
    val changes = Signal()

    /** Waits for the pairing screen to open, then asks for its code. */
    fun start(context: Context) {
        if (running) return
        val app = context.app
        update(true)
        inBackground({ AdbDiscovery.findPort(app, AdbDiscovery.PAIRING, SEARCH_TIMEOUT_MS) }) { port ->
            pairingPort = port
            if (port != null) Notifications(app).askForPairingCode() else fail(app, app.getString(R.string.clear_sound_no_dialog))
        }
    }

    fun answer(context: Context, code: String) {
        val port = pairingPort ?: return
        val app = context.app
        pairingPort = null
        Notifications(app).showSetup(R.string.clear_sound_connecting, app.getString(R.string.clear_sound_connecting_help))
        inBackground({ ClearSound.pair(app, port, code) ?: ClearSound.check(app) }) { problem ->
            if (problem != null) {
                fail(app, app.getString(R.string.clear_sound_failed, problem))
            } else {
                app.settings.clearSound = true
                app.settings.clearSoundReady = true
                Notifications(app).showSetup(R.string.clear_sound_success, app.getString(R.string.clear_sound_success_help))
                update(false)
            }
        }
    }

    private fun fail(context: Context, reason: String) {
        Notifications(context).showSetup(R.string.clear_sound_problem, reason)
        update(false)
    }

    private fun update(value: Boolean) {
        running = value
        changes.emit()
    }

    private fun <T> inBackground(work: () -> T, onDone: (T) -> Unit) = Thread {
        val result = work()
        main.post { onDone(result) }
    }.start()
}
