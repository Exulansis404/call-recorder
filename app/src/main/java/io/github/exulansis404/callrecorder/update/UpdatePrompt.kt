package io.github.exulansis404.callrecorder.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.BuildConfig
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import java.io.File

/** The "Update available" dialog and the download that follows. */
object UpdatePrompt {
    private const val REMIND_AFTER_MS = 24 * 60 * 60 * 1000L

    private var visible = false
    private var postponedAt = 0L

    /** Shows the dialog on its own accord, but not again for a day after "Later". */
    fun showIfWelcome(activity: Activity) {
        val info = Updater.available ?: return
        if (postponedAt != 0L && SystemClock.elapsedRealtime() - postponedAt < REMIND_AFTER_MS) return
        show(activity, info)
    }

    fun show(activity: Activity, info: Updater.UpdateInfo) {
        if (activity.isFinishing || visible) return
        visible = true
        val message = buildString {
            append(activity.getString(R.string.update_message, info.name, BuildConfig.VERSION_NAME))
            if (info.notes.isNotBlank()) append("\n\n").append(info.notes.replace("*", "").trim())
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_available)
            .setMessage(message)
            .setNegativeButton(R.string.update_later) { _, _ -> postponedAt = SystemClock.elapsedRealtime() }
            .setOnCancelListener { postponedAt = SystemClock.elapsedRealtime() }
            .setOnDismissListener { visible = false }
            .setPositiveButton(R.string.update_now) { _, _ -> start(activity, info) }
            .show()
    }

    private fun start(activity: Activity, info: Updater.UpdateInfo) {
        // Keep the notes so the first run of the new version can show what changed.
        activity.app.settings.pendingNotes = info.notes
        activity.app.settings.pendingNotesVersion = info.code
        if (!activity.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(activity, R.string.update_allow_install, Toast.LENGTH_LONG).show()
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
            )
            return
        }
        val status = TextView(activity).apply { setText(R.string.update_downloading) }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(60, 40, 60, 10)
            addView(status)
            addView(bar)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.update_updating)
            .setView(layout)
            .setCancelable(false)
            .show()

        Updater.download(
            context = activity,
            info = info,
            onProgress = { bar.progress = (it * 100).toInt() },
            onDone = { file ->
                dialog.dismiss()
                install(activity, file)
            },
            onError = { reason ->
                dialog.dismiss()
                Toast.makeText(activity, activity.getString(R.string.update_failed, reason), Toast.LENGTH_LONG).show()
            },
        )
    }

    private fun install(activity: Activity, file: File) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(ApkProvider.uriFor(activity, file), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(activity, R.string.update_install_failed, Toast.LENGTH_LONG).show()
        }
    }
}
