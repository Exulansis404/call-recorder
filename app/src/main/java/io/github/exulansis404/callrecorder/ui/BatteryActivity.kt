package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import io.github.exulansis404.callrecorder.R

/**
 * Help for stopping Android from closing CallShed in the background. Device-aware: it detects the
 * phone's brand, model and Android version and shows the steps that match, with a generic fallback
 * for brands we don't have hand-written steps for.
 */
class BatteryActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.battery_title)
        val options = OptionList(findViewById(R.id.options))
        options.text(R.string.battery_intro)

        // One-tap: jump straight to CallShed's own battery screen.
        options.card()
        options.action(R.string.battery_unrestrict, getString(R.string.battery_unrestrict_help), R.drawable.ic_next) {
            openAppDetails()
        }

        // The steps that match this exact phone.
        options.card()
        options.section(R.string.batt_your_phone)
        options.text(getString(R.string.batt_detected, Device.label))
        options.text(Device.batterySteps)
        if (!Device.isKnownBrand) options.text(R.string.batt_generic_note)

        // Lock in Recents applies to almost every phone.
        options.card()
        options.action(R.string.battery_lock, getString(R.string.battery_lock_help))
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
