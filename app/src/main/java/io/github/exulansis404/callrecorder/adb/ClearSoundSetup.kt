package io.github.exulansis404.callrecorder.adb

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
object ClearSoundSetup {
    private val main = Handler(Looper.getMainLooper())
    private var working = false

    /** Fires when the setup has ended, well or not. */
    val changes = Signal()

    /** The notification is there before the pairing screen is, and says how to get to it. */
    fun start(context: Context) = Notifications(context.app).askForPairingCode()

    fun answer(context: Context, code: String) {
        if (working) return
        working = true
        val app = context.app
        Notifications(app).showSetup(R.string.clear_sound_connecting, app.getString(R.string.clear_sound_connecting_help))
        Thread {
            val problem = ClearSound.pair(app, code) ?: ClearSound.check(app)
            main.post { finish(app, problem) }
        }.start()
    }

    private fun finish(context: Context, problem: String?) {
        working = false
        val notifications = Notifications(context)
        if (problem == null) {
            context.app.settings.clearSound = true
            context.app.settings.clearSoundReady = true
            notifications.showSetup(R.string.clear_sound_success, context.getString(R.string.clear_sound_success_help))
        } else {
            notifications.askForPairingCode(context.getString(R.string.clear_sound_failed, problem))
        }
        changes.emit()
    }
}
