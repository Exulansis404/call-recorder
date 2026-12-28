package io.github.exulansis404.callrecorder.adb

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Gets the pairing code that was typed into the notification. */
class PairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE) ?: return
        ClearSoundSetup.answer(context, typed.filter(Char::isDigit).toString())
    }

    companion object {
        const val CODE = "code"
    }
}
