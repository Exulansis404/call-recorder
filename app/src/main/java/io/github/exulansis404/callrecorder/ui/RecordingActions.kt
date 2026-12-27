package io.github.exulansis404.callrecorder.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Recording
import io.github.exulansis404.callrecorder.data.RecordingProvider

/** Actions available both in the list and in the player. */
class RecordingActions(private val activity: Activity) {

    fun share(recording: Recording) {
        val uri = RecordingProvider.uri(activity, recording.id)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(RecordingProvider.MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(null, uri)
        activity.startActivity(Intent.createChooser(intent, null))
    }

    fun delete(recording: Recording, onDeleted: () -> Unit = {}) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.delete_question)
            .setMessage(R.string.delete_warning)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                activity.app.store.delete(recording.id)
                onDeleted()
            }
            .show()
    }

    fun neverRecord(number: String) {
        activity.app.settings.skip(number)
        Toast.makeText(activity, R.string.added_to_skip_list, Toast.LENGTH_SHORT).show()
    }
}
