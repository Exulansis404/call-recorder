package io.github.exulansis404.callrecorder.update

import android.app.Activity
import android.app.AlertDialog
import io.github.exulansis404.callrecorder.BuildConfig
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app

/** Shows what changed, once, on the first run after an update. */
object WhatsNew {
    fun showIfUpdated(activity: Activity) {
        val settings = activity.app.settings
        val current = BuildConfig.VERSION_CODE
        val shown = settings.lastNotesVersion
        // A fresh install: start tracking, but don't greet with notes.
        if (shown == 0) {
            settings.lastNotesVersion = current
            return
        }
        if (current <= shown) return

        val notes = settings.pendingNotes
        val forVersion = settings.pendingNotesVersion
        settings.lastNotesVersion = current
        settings.pendingNotes = ""
        if (forVersion != current || notes.isBlank() || activity.isFinishing) return

        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.whats_new, BuildConfig.VERSION_NAME))
            .setMessage(notes.replace("*", "").trim())
            .setPositiveButton(R.string.close, null)
            .show()
    }
}
