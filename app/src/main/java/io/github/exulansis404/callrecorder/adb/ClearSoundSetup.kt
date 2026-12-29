package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.RecorderService
import io.github.exulansis404.callrecorder.Signal
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.ui.ClearSoundActivity

/**
 * Pairs CallShed with this phone's own Wireless debugging. The user stays on Android's pairing
 * screen and types its code into a floating keypad. Without the recording service there is no
 * keypad, and a notification asks for the code instead. Main thread only.
 */
object ClearSoundSetup {
    private const val DONE_MS = 2_500L

    private val main = Handler(Looper.getMainLooper())
    private var working = false

    /** Fires when the setup has ended, well or not. */
    val changes = Signal()

    /** True when the code can be typed without a notification. */
    val hasPad: Boolean
        get() = RecorderService.instance != null

    fun start(context: Context) = ask(context.app)

    fun answer(context: Context, code: String) {
        if (working) return
        working = true
        val app = context.app
        tell(app, R.string.clear_sound_connecting, R.string.clear_sound_connecting_help)
        Thread {
            val problem = ClearSound.pair(app, code) ?: ClearSound.check(app)
            Log.i("CallRecorder", "Pairing: ${problem ?: "done"}")
            main.post { finish(app, problem) }
        }.start()
    }

    private fun finish(context: Context, problem: String?) {
        working = false
        if (problem == null) {
            context.app.settings.clearSound = true
            context.app.settings.clearSoundReady = true
            tell(context, R.string.clear_sound_success, R.string.clear_sound_success_help)
            main.postDelayed(::leave, DONE_MS)
        } else {
            ask(context, context.getString(R.string.clear_sound_failed, problem))
        }
        changes.emit()
    }

    private fun ask(context: Context, problem: String? = null) {
        main.removeCallbacksAndMessages(null)
        RecorderService.instance?.codePad?.ask(problem) ?: Notifications(context).askForPairingCode(problem)
    }

    private fun tell(context: Context, title: Int, text: Int) {
        RecorderService.instance?.codePad?.tell(title, text)
            ?: Notifications(context).showSetup(title, context.getString(text))
    }

    /** Back to CallShed, where the remaining options are. */
    private fun leave() {
        val service = RecorderService.instance ?: return
        service.codePad.close()
        service.startActivity(Intent(service, ClearSoundActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
