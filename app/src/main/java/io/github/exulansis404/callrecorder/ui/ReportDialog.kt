package io.github.exulansis404.callrecorder.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app

/** Sends a description of a problem to the developer, with the phone model and app version. */
object ReportDialog {
    fun show(activity: Activity, draft: String = "") {
        val text = EditText(activity).apply {
            setHint(R.string.report_hint)
            setText(draft)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 8
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.report)
            .setMessage(R.string.report_message)
            .setView(activity.padded(text))
            .setPositiveButton(R.string.send) { _, _ -> send(activity, text.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun send(activity: Activity, text: String) = activity.app.account.report(text) { error ->
        if (!activity.isDestroyed) {
            val answer = error?.ifEmpty { activity.getString(R.string.no_connection) } ?: activity.getString(R.string.report_sent)
            Toast.makeText(activity, answer, Toast.LENGTH_LONG).show()
            // Nothing that was typed gets lost.
            if (error != null) show(activity, text)
        }
    }
}

/** Gives a dialog's text field the same margins as the text above it. */
fun Activity.padded(field: View) = FrameLayout(this).apply {
    setPadding(dp(20), dp(8), dp(20), 0)
    addView(field)
}
