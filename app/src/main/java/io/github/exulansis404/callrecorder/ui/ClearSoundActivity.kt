package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.adb.AdbDiscovery
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.app

/**
 * Sets up the optional Clear sound mode in plain steps. Nothing here is hidden: the phone has to
 * approve CallShed through its own Wireless debugging, and this screen only guides the user to it.
 */
class ClearSoundActivity : BaseActivity() {
    private lateinit var options: OptionList
    private val main = Handler(Looper.getMainLooper())
    private var pairing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.clear_sound)
        options = OptionList(findViewById(R.id.options))
    }

    override fun onResume() {
        super.onResume()
        showSteps()
    }

    private fun showSteps() {
        options.clear()
        if (app.settings.clearSoundReady) {
            options.text(R.string.clear_sound_done)
            options.action(R.string.clear_sound_redo, getString(R.string.clear_sound_redo_help), R.drawable.ic_next) {
                app.settings.clearSoundReady = false
                showSteps()
            }
            return
        }
        options.text(R.string.clear_sound_intro)
        options.action(R.string.clear_sound_step_developer, getString(R.string.clear_sound_step_developer_help), R.drawable.ic_next) {
            open(Settings.ACTION_DEVICE_INFO_SETTINGS)
        }
        options.action(R.string.clear_sound_step_wireless, getString(R.string.clear_sound_step_wireless_help), R.drawable.ic_next) {
            openWirelessDebugging()
        }
        options.action(
            R.string.clear_sound_step_pair,
            getString(if (pairing) R.string.clear_sound_pairing else R.string.clear_sound_step_pair_help),
            R.drawable.ic_next,
        ) {
            if (!pairing) startPairing()
        }
        options.text(R.string.clear_sound_step_allow)
    }

    private fun startPairing() {
        pairing = true
        showSteps()
        // Discovery and pairing both talk to the network, so they stay off the main thread.
        Thread {
            val port = AdbDiscovery.findPort(this, AdbDiscovery.PAIRING, DISCOVERY_TIMEOUT_MS)
            main.post {
                if (port == null) {
                    finishPairing(getString(R.string.clear_sound_no_dialog))
                } else {
                    askForCode(port)
                }
            }
        }.start()
    }

    private fun askForCode(pairingPort: Int) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.clear_sound_code_hint)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.clear_sound_code_title)
            .setView(input)
            .setNegativeButton(R.string.cancel) { _, _ -> finishPairing(null) }
            .setPositiveButton(R.string.clear_sound_pair_button) { _, _ -> pair(pairingPort, input.text.toString().trim()) }
            .setOnCancelListener { finishPairing(null) }
            .show()
    }

    private fun pair(pairingPort: Int, code: String) {
        if (code.length < 6) {
            finishPairing(getString(R.string.clear_sound_bad_code))
            return
        }
        Thread {
            val problem = ClearSound.pairAndConnect(this, pairingPort, code)
            main.post { finishPairing(problem?.let { getString(R.string.clear_sound_failed, it) }) }
        }.start()
    }

    private fun finishPairing(error: String?) {
        pairing = false
        if (app.settings.clearSoundReady) {
            Toast.makeText(this, R.string.clear_sound_success, Toast.LENGTH_LONG).show()
        } else if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        }
        showSteps()
    }

    private fun openWirelessDebugging() {
        // The direct screen exists on most phones; fall back to Developer options, then Settings.
        try {
            startActivity(Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS"))
        } catch (_: ActivityNotFoundException) {
            open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        }
    }

    private fun open(action: String) = try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    private companion object {
        const val DISCOVERY_TIMEOUT_MS = 30_000L
    }
}
