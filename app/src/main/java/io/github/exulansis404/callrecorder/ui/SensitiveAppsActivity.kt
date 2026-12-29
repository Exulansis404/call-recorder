package io.github.exulansis404.callrecorder.ui

import android.content.Intent
import android.os.Bundle
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app

/** The apps CallShed pauses for, chosen from the apps that are on the phone. */
class SensitiveAppsActivity : BaseActivity() {
    private lateinit var options: OptionList

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.pause_apps_title)
        options = OptionList(findViewById(R.id.options))
        showApps()
    }

    private fun showApps() {
        options.clear()
        options.card()
        options.text(R.string.pause_apps_help)
        options.card()
        val manager = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION") // The newer call is not available on the oldest supported version.
        val apps = manager.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { Triple(it.activityInfo.packageName, it.loadLabel(manager).toString(), it.loadIcon(manager)) }
            .sortedBy { (_, label) -> label.lowercase() }
        for ((appPackage, label, icon) in apps) {
            options.switch(label, null, appPackage in app.settings.pauseApps) { on ->
                app.settings.pauseApps = if (on) app.settings.pauseApps + appPackage else app.settings.pauseApps - appPackage
                true
            }
            options.lead(icon)
        }
    }
}
