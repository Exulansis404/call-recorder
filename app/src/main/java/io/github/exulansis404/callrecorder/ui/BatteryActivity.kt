package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import io.github.exulansis404.callrecorder.R

/** Plain help for stopping Android from closing CallShed in the background, for every phone brand. */
class BatteryActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.battery_title)
        val options = OptionList(findViewById(R.id.options))
        options.text(R.string.battery_intro)

        options.card()
        options.action(R.string.battery_unrestrict, getString(R.string.battery_unrestrict_help), R.drawable.ic_next) {
            openAppDetails()
        }
        options.action(R.string.battery_lock, getString(R.string.battery_lock_help))
        options.action(R.string.battery_autostart, getString(R.string.battery_autostart_help))

        options.card()
        options.text(R.string.battery_brands)
    }

    private fun openAppDetails() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
