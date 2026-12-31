package io.github.exulansis404.callrecorder.ui

import android.Manifest.permission.RECORD_AUDIO
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import io.github.exulansis404.callrecorder.CallWatchService
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app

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
        // Root or Shizuku with accessibility-free on: the accessibility service isn't needed.
        val axFree = app.settings.accessibilityFree && CallWatchService.possible(this)
        options.clear()
        options.text(R.string.setup_intro)
        step(R.string.step_permissions, R.string.step_permissions_help, Setup.hasRequired(this)) {
            requestPermissions(Setup.required.toTypedArray(), REQUEST_PERMISSIONS)
        }
        // Contacts and Call log are optional — the app works without them, just with fewer names.
        step(R.string.step_optional, R.string.step_optional_help, Setup.hasOptional(this)) {
            requestPermissions(Setup.optional.toTypedArray(), REQUEST_OPTIONAL)
        }
        if (axFree) {
            options.text(R.string.step_service_not_needed)
        } else {
            // On root or Shizuku, offer the no-Accessibility path right here so it's not hidden.
            if (CallWatchService.possible(this)) {
                options.action(R.string.step_use_privileged, getString(R.string.step_use_privileged_help), R.drawable.ic_next) {
                    app.settings.accessibilityFree = true
                    CallWatchService.sync(this)
                    showSteps()
                }
            }
            step(R.string.step_service, R.string.step_service_help, serviceEnabled) {
                open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            // Since Android 13, apps from outside the Play Store need one more confirmation.
            if (Build.VERSION.SDK_INT >= 33 && !serviceEnabled) {
                step(R.string.step_restricted, R.string.step_restricted_help, done = false, ::openAppInfo)
            }
        }
        step(R.string.step_battery, R.string.step_battery_help, Setup.isBatteryUnrestricted(this), ::openAppInfo)
    }

    private fun step(title: Int, text: Int, done: Boolean, onClick: () -> Unit) = options.action(
        title, getString(text), if (done) R.drawable.ic_done else R.drawable.ic_next, onClick,
    )

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        // After two refusals Android stops asking, and only the app info screen can change it.
        // Only for the required microphone — the optional ones can simply be left ungranted.
        val refusedForGood = requestCode == REQUEST_PERMISSIONS &&
            checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED &&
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
        const val REQUEST_OPTIONAL = 2
    }
}
