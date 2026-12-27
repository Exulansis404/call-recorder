package io.github.exulansis404.callrecorder.ui

import android.Manifest.permission.RECORD_AUDIO
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import io.github.exulansis404.callrecorder.R

/** Leads through everything Android wants the user to allow. */
class SetupActivity : BaseActivity() {
    private lateinit var options: OptionList

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.setup)
        options = OptionList(findViewById(R.id.options))
    }

    override fun onResume() {
        super.onResume()
        showSteps()
    }

    private fun showSteps() {
        val serviceEnabled = Setup.isServiceEnabled(this)
        options.clear()
        options.text(R.string.setup_intro)
        step(R.string.step_permissions, R.string.step_permissions_help, Setup.hasAllPermissions(this)) {
            requestPermissions(Setup.permissions.toTypedArray(), REQUEST_PERMISSIONS)
        }
        step(R.string.step_service, R.string.step_service_help, serviceEnabled) {
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        // Since Android 13, apps from outside the Play Store need one more confirmation.
        if (Build.VERSION.SDK_INT >= 33 && !serviceEnabled) {
            step(R.string.step_restricted, R.string.step_restricted_help, done = false, ::openAppInfo)
        }
        step(R.string.step_battery, R.string.step_battery_help, Setup.isBatteryUnrestricted(this), ::openAppInfo)
        options.text(R.string.setup_consent)
    }

    private fun step(title: Int, text: Int, done: Boolean, onClick: () -> Unit) = options.action(
        title, getString(text), if (done) R.drawable.ic_done else R.drawable.ic_next, onClick,
    )

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        // After two refusals Android stops asking, and only the app info screen can change it.
        val refusedForGood = checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(RECORD_AUDIO)
        if (refusedForGood && grantResults.isNotEmpty()) openAppInfo()
        showSteps()
    }

    private fun openAppInfo() =
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private fun open(intent: Intent) = try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    private companion object {
        const val REQUEST_PERMISSIONS = 1
    }
}
