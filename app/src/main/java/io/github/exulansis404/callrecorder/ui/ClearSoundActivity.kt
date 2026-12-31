package io.github.exulansis404.callrecorder.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import io.github.exulansis404.callrecorder.CallWatchService
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.adb.ClearMode
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper
import io.github.exulansis404.callrecorder.adb.ClearSoundSetup
import io.github.exulansis404.callrecorder.adb.Privileged
import io.github.exulansis404.callrecorder.adb.Setup
import io.github.exulansis404.callrecorder.app
import rikka.shizuku.Shizuku

/**
 * Sets up the optional Clear sound mode. It can run three ways — root, Shizuku, or this phone's own
 * Wireless debugging — and this screen guides the user through whichever one they use. Nothing is
 * hidden: every privileged step is one the user turns on themselves.
 */
class ClearSoundActivity : BaseActivity() {
    private lateinit var options: OptionList
    private var checking = false
    private var checked: String? = null
    private var switching = false
    private var rootTesting = false
    private var rootResult: String? = null
    private var granting = false
    private val refresh = { show() }

    private val shizukuResult = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { show() } }
    private val shizukuBinder = Shizuku.OnBinderReceivedListener { runOnUiThread { show() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.clear_sound)
        options = OptionList(findViewById(R.id.options))
        runCatching {
            Shizuku.addRequestPermissionResultListener(shizukuResult)
            Shizuku.addBinderReceivedListenerSticky(shizukuBinder)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching {
            Shizuku.removeRequestPermissionResultListener(shizukuResult)
            Shizuku.removeBinderReceivedListener(shizukuBinder)
        }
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
        showMethod()
        showOneTap()
        val mode = Privileged.chosen(this)
        // On Automatic, if Shizuku is installed but not started, nudge instead of quietly using ADB.
        if (mode == ClearMode.ADB && app.settings.clearMode == "auto" &&
            Privileged.shizukuInstalled(this) && !Privileged.shizukuGranted()
        ) {
            showShizukuNudge()
        }
        when (mode) {
            ClearMode.ROOT -> showRoot()
            ClearMode.SHIZUKU -> showShizuku()
            ClearMode.ADB -> if (app.settings.clearSoundReady) showReady() else showSteps()
        }
        showAccessibilityFree()
        showRisk()
    }

    private fun showShizukuNudge() {
        options.card()
        if (Privileged.shizukuRunning()) {
            // Running, just not allowed yet: offer the grant right here.
            options.action(R.string.shizuku_allow, getString(R.string.shizuku_allow_help), R.drawable.ic_next) { askShizuku() }
        } else {
            options.action(R.string.shizuku_nudge, getString(R.string.shizuku_nudge_help), R.drawable.ic_next) {
                app.settings.clearMode = "shizuku"
                show()
            }
        }
    }

    // ---- one-tap setup (root / Shizuku) --------------------------------------

    private fun showOneTap() {
        if (!Setup.canSilentGrant(this)) return
        options.card()
        if (Setup.allGranted(this)) {
            options.text(R.string.setup_all_done)
            return
        }
        val help = if (granting) getString(R.string.please_wait)
            else getString(R.string.setup_onetap_help, methodLabel(Privileged.chosen(this)))
        options.action(R.string.setup_onetap, help, R.drawable.ic_next) { runSetup() }
    }

    private fun runSetup() {
        if (granting) return
        granting = true
        show()
        Thread {
            Setup.grantAll(applicationContext)
            runOnUiThread {
                granting = false
                val ok = Setup.allGranted(this)
                Toast.makeText(this, if (ok) R.string.setup_onetap_done else R.string.setup_onetap_some, Toast.LENGTH_LONG).show()
                show()
            }
        }.start()
    }

    // ---- method chooser ------------------------------------------------------

    private fun showMethod() {
        val mode = Privileged.chosen(this)
        options.card()
        options.text(
            when (mode) {
                ClearMode.ROOT -> R.string.clear_sound_using_root
                ClearMode.SHIZUKU -> R.string.clear_sound_using_shizuku
                ClearMode.ADB -> R.string.clear_sound_using_adb
            }
        )
        options.action(R.string.clear_sound_method_choose, getString(R.string.clear_sound_method_now, methodLabel(mode)), R.drawable.ic_next) {
            chooseMethod()
        }
        options.link(R.string.how_to_choose, null, R.drawable.ic_next) {
            GuideActivity.open(this, R.string.how_to_choose, R.string.how_to_choose_body)
        }
    }

    private fun methodLabel(mode: ClearMode) = getString(
        when (mode) {
            ClearMode.ROOT -> R.string.clear_sound_method_root
            ClearMode.SHIZUKU -> R.string.clear_sound_method_shizuku
            ClearMode.ADB -> R.string.clear_sound_method_adb
        }
    )

    private class Method(val value: String, val label: String, val enabled: Boolean)

    private fun chooseMethod() {
        val rootReady = Privileged.rootInstalled() || app.settings.rootReady
        val shizukuStatus = when {
            Privileged.shizukuGranted() -> R.string.method_status_ready
            Privileged.shizukuRunning() -> R.string.method_status_allow
            Privileged.shizukuInstalled(this) -> R.string.method_status_not_started
            else -> R.string.method_status_not_installed
        }
        // Root and Shizuku are greyed out and unselectable when the phone doesn't have them, with a
        // note saying why, so nobody picks a method that can't work.
        val items = listOf(
            Method("auto", getString(R.string.clear_sound_method_auto), true),
            Method(
                "root",
                note(R.string.clear_sound_method_root, if (rootReady) R.string.method_status_ready else R.string.method_status_no_root),
                rootReady,
            ),
            Method("shizuku", note(R.string.clear_sound_method_shizuku, shizukuStatus), Privileged.shizukuInstalled(this)),
            Method("adb", getString(R.string.clear_sound_method_adb), true),
        )
        val current = items.indexOfFirst { it.value == app.settings.clearMode }.coerceAtLeast(0)
        val adapter = object : android.widget.ArrayAdapter<Method>(this, android.R.layout.simple_list_item_single_choice, items) {
            override fun areAllItemsEnabled() = false
            override fun isEnabled(position: Int) = items[position].enabled
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
                val view = super.getView(position, convertView, parent) as android.widget.CheckedTextView
                view.text = items[position].label
                view.isEnabled = items[position].enabled
                view.alpha = if (items[position].enabled) 1f else 0.45f
                return view
            }
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_sound_method)
            .setSingleChoiceItems(adapter, current) { dialog, which ->
                if (!items[which].enabled) return@setSingleChoiceItems
                app.settings.clearMode = items[which].value
                dialog.dismiss()
                rootResult = null
                checked = null
                show()
            }
            .show()
    }

    private fun note(label: Int, status: Int) = "${getString(label)} \u2014 ${getString(status)}"

    // ---- root ----------------------------------------------------------------

    private fun showRoot() {
        options.card()
        // Always offer the test: Magisk often hides the su file, so file-detection can miss real root.
        val detected = Privileged.rootInstalled() || app.settings.rootReady
        val title = if (detected) R.string.clear_sound_root_found else R.string.clear_sound_root_test
        val result = if (rootTesting) getString(R.string.please_wait)
            else rootResult ?: getString(R.string.clear_sound_root_found_help)
        options.action(title, result, R.drawable.ic_next, ::testRoot)
        if (!detected) options.text(R.string.clear_sound_root_none_help)
        options.link(R.string.how_to_root, null, R.drawable.ic_next) {
            GuideActivity.open(this, R.string.how_to_root, R.string.how_to_root_body, showDevice = true)
        }
    }

    private fun testRoot() {
        if (rootTesting) return
        rootTesting = true
        show()
        Thread {
            val ok = Privileged.rootWorks()
            runOnUiThread {
                rootTesting = false
                app.settings.rootReady = ok
                rootResult = getString(if (ok) R.string.clear_sound_root_ok else R.string.clear_sound_root_denied, "su")
                if (ok) Notifications(this).withdrawClearSoundOff()
                show()
            }
        }.start()
    }

    // ---- Shizuku -------------------------------------------------------------

    private fun showShizuku() {
        options.card()
        when {
            !Privileged.shizukuInstalled(this) ->
                options.action(R.string.shizuku_install, getString(R.string.shizuku_install_help), R.drawable.ic_next) { installShizuku() }
            !Privileged.shizukuRunning() ->
                options.action(R.string.shizuku_start, getString(R.string.shizuku_start_help), R.drawable.ic_next) { openShizuku() }
            !Privileged.shizukuGranted() ->
                options.action(R.string.shizuku_allow, getString(R.string.shizuku_allow_help), R.drawable.ic_next) { askShizuku() }
            else ->
                options.text(R.string.shizuku_ready)
        }
        options.link(R.string.how_to_shizuku, null, R.drawable.ic_next) {
            GuideActivity.open(this, R.string.how_to_shizuku, R.string.how_to_shizuku_body, showDevice = true)
        }
    }

    private fun askShizuku() = runCatching {
        if (Shizuku.shouldShowRequestPermissionRationale()) {
            Toast.makeText(this, R.string.shizuku_denied, Toast.LENGTH_LONG).show()
        } else {
            Shizuku.requestPermission(SHIZUKU_REQUEST)
        }
    }.onFailure { show() }

    private fun installShizuku() {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${Privileged.SHIZUKU_PACKAGE}"))
        try {
            startActivity(market)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")))
        }
    }

    private fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(Privileged.SHIZUKU_PACKAGE)
        if (intent != null) startActivity(intent)
        else installShizuku()
    }

    // ---- accessibility-free mode ---------------------------------------------

    private fun showAccessibilityFree() {
        if (!CallWatchService.possible(this)) return
        options.card()
        options.section(R.string.axfree_title)
        options.switch(R.string.axfree_toggle, R.string.axfree_help, app.settings.accessibilityFree) { on ->
            when {
                // Turning off is always fine.
                !on -> setAccessibilityFree(false)
                // App calls can only be recorded without Accessibility through Clear sound, so it
                // must be set up and on first — otherwise refuse and say what to do.
                !ClearSound.methodReady(this) -> refuse(R.string.axfree_needs_method)
                !app.settings.clearSound -> refuse(R.string.axfree_needs_on, action = R.string.turn_on) {
                    app.settings.clearSound = true
                    setAccessibilityFree(true)
                }
                else -> setAccessibilityFree(true)
            }
            false
        }
        if (app.settings.accessibilityFree) options.text(R.string.axfree_on_note)
    }

    private fun setAccessibilityFree(on: Boolean) {
        app.settings.accessibilityFree = on
        CallWatchService.sync(this)
        show()
    }

    // ---- at your own risk ----------------------------------------------------

    private fun showRisk() {
        options.card()
        options.section(R.string.clear_sound_risk)
        options.text(R.string.clear_sound_risk_body)
    }

    // ---- Wireless debugging (ADB) --------------------------------------------

    private fun showReady() {
        val keep = app.settings.keepClearSound
        options.text(if (keep) R.string.clear_sound_done_kept else R.string.clear_sound_done)
        if (!keep) showWifiWarning()
        val result = if (checking) getString(R.string.please_wait) else checked ?: getString(R.string.clear_sound_check_help)
        options.action(R.string.clear_sound_check, result, null, ::check)
        val keepHelp = if (switching) R.string.please_wait else R.string.clear_sound_keep_help
        options.switch(R.string.clear_sound_keep, keepHelp, keep, onChange = ::setKeep)
        options.action(R.string.clear_sound_open_wireless, getString(R.string.clear_sound_open_wireless_help), R.drawable.ic_next) {
            openWirelessDebugging()
        }
        options.action(R.string.clear_sound_redo, getString(R.string.clear_sound_redo_help), R.drawable.ic_next) {
            app.settings.clearSoundReady = false
            ClearSoundKeeper.setEnabled(this, false)
            show()
        }
    }

    private fun showSteps() {
        options.text(R.string.clear_sound_intro)
        showWifiWarning()
        options.action(R.string.clear_sound_step_developer, getString(R.string.clear_sound_step_developer_help), R.drawable.ic_next) {
            open(Settings.ACTION_DEVICE_INFO_SETTINGS)
        }
        options.picture("Build number", times = 7)
        options.action(R.string.clear_sound_step_wireless, getString(R.string.clear_sound_step_wireless_help), R.drawable.ic_next) {
            openWirelessDebugging()
        }
        options.picture("Wireless debugging", withSwitch = true, tapSwitch = true)
        options.action(R.string.clear_sound_step_pair, getString(R.string.clear_sound_step_pair_help), R.drawable.ic_next, ::pair)
        options.picture("Wireless debugging", withSwitch = true)
        options.picture("Pair device with pairing code")
    }

    private fun showWifiWarning() {
        if (ClearSoundKeeper.isOnWifi(this)) return
        options.action(R.string.clear_sound_no_wifi, getString(R.string.clear_sound_no_wifi_help), R.drawable.ic_next) {
            open(Settings.ACTION_WIFI_SETTINGS)
        }
    }

    /** The switch moves when the change has really happened. */
    private fun setKeep(on: Boolean): Boolean {
        if (switching) return false
        switching = true
        show()
        ClearSoundKeeper.setEnabled(this, on) { problem ->
            switching = false
            if (problem != null) {
                Toast.makeText(this, getString(R.string.clear_sound_keep_failed, problem), Toast.LENGTH_LONG).show()
            }
            show()
        }
        return false
    }

    private fun pair() {
        if (!ClearSoundSetup.hasPad && !Notifications(this).canShowSetup()) {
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
                if (problem == null) Notifications(this).withdrawClearSoundOff()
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

    private companion object {
        const val SHIZUKU_REQUEST = 4231
    }
}
