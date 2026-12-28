package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.adb.ClearSoundSetup
import io.github.exulansis404.callrecorder.app

/**
 * Sets up the optional Clear sound mode in plain steps. Nothing here is hidden: the phone has to
 * approve CallShed through its own Wireless debugging, and this screen only guides the user to it.
 */
class ClearSoundActivity : BaseActivity() {
    private lateinit var options: OptionList
    private var checking = false
    private var checked: String? = null
    private val refresh = { show() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.clear_sound)
        options = OptionList(findViewById(R.id.options))
    }

    override fun onStart() {
        super.onStart()
        ClearSoundSetup.changes.add(refresh)
        show()
    }

    override fun onStop() {
        super.onStop()
        ClearSoundSetup.changes.remove(refresh)
    }

    private fun show() {
        options.clear()
        if (app.settings.clearSoundReady) showReady() else showSteps()
    }

    private fun showReady() {
        options.text(R.string.clear_sound_done)
        val result = if (checking) getString(R.string.please_wait) else checked ?: getString(R.string.clear_sound_check_help)
        options.action(R.string.clear_sound_check, result, null, ::check)
        options.action(R.string.clear_sound_open_wireless, getString(R.string.clear_sound_open_wireless_help), R.drawable.ic_next) {
            openWirelessDebugging()
        }
        options.action(R.string.clear_sound_redo, getString(R.string.clear_sound_redo_help), R.drawable.ic_next) {
            app.settings.clearSoundReady = false
            show()
        }
    }

    private fun showSteps() {
        options.text(R.string.clear_sound_intro)
        options.action(R.string.clear_sound_step_developer, getString(R.string.clear_sound_step_developer_help), R.drawable.ic_next) {
            open(Settings.ACTION_DEVICE_INFO_SETTINGS)
        }
        options.action(R.string.clear_sound_step_wireless, getString(R.string.clear_sound_step_wireless_help), R.drawable.ic_next) {
            openWirelessDebugging()
        }
        val help = if (ClearSoundSetup.running) R.string.clear_sound_pairing else R.string.clear_sound_step_pair_help
        options.action(R.string.clear_sound_step_pair, getString(help), R.drawable.ic_next, ::pair)
    }

    private fun pair() {
        if (!Notifications(this).canShowSetup()) {
            Toast.makeText(this, R.string.clear_sound_allow_notifications, Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            return
        }
        ClearSoundSetup.start(this)
        openWirelessDebugging()
    }

    private fun check() {
        if (checking) return
        checking = true
        show()
        Thread {
            val problem = ClearSound.check(applicationContext)
            runOnUiThread {
                checking = false
                checked = if (problem == null) getString(R.string.clear_sound_works) else getString(R.string.clear_sound_failed, problem)
                show()
            }
        }.start()
    }

    /** Android has no direct way to that screen, but it can point at it in Developer options. */
    private fun openWirelessDebugging() {
        val key = "toggle_adb_wireless"
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(":settings:fragment_args_key", key)
            .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", key) })
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun open(action: String) = try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
