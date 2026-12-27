package io.github.exulansis404.callrecorder.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.BuildConfig
import io.github.exulansis404.callrecorder.R
import java.io.File

/** The "Update available" dialog, matching the behaviour of the user's other apps. */
object UpdatePrompt {

    fun show(activity: Activity, info: Updater.UpdateInfo) {
        if (activity.isFinishing) return
        val message = buildString {
            append(activity.getString(R.string.update_message, info.name, BuildConfig.VERSION_NAME))
            if (info.notes.isNotBlank()) append("\n\n").append(info.notes.replace("*", "").trim())
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_available)
            .setMessage(message)
            .setNegativeButton(R.string.update_later, null)
            .setPositiveButton(R.string.update_now) { _, _ -> start(activity, info) }
            .show()
    }

    private fun start(activity: Activity, info: Updater.UpdateInfo) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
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
