package io.github.exulansis404.callrecorder.ui

import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_APP_LOCALE_SETTINGS
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Settings
import io.github.exulansis404.callrecorder.record.CallRecorder
import io.github.exulansis404.callrecorder.shizuku.ShizukuLink

class SettingsActivity : BaseActivity() {
    private lateinit var options: OptionList
    private val settings: Settings
        get() = app.settings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.settings)
        options = OptionList(findViewById(R.id.options))
    }

    override fun onResume() {
        super.onResume()
        showOptions()
    }

    private fun showOptions() {
        options.clear()
        showAutomaticRecording()
        showQuality()
        showStorage()
        showAppOptions()
    }

    private fun showAutomaticRecording() {
        options.section(R.string.section_automatic)
        for (source in CallSource.entries) {
            val title = if (source == CallSource.PHONE) R.string.phone_calls else source.label
            options.switch(title, null, settings.autoRecord(source)) {
                settings.setAutoRecord(source, it)
                true
            }
        }
        options.action(R.string.skip_list, getString(R.string.skip_list_help), R.drawable.ic_next) {
            startActivity(Intent(this, SkipListActivity::class.java))
        }
    }

    private fun showQuality() {
        options.section(R.string.section_quality)
        options.switch(R.string.speaker_reminder, R.string.speaker_reminder_help, settings.speakerReminder) {
            settings.speakerReminder = it
            true
        }
        options.action(R.string.test_phone, getString(R.string.test_phone_help), R.drawable.ic_next) {
            startActivity(Intent(this, PhoneTestActivity::class.java))
        }
        val sources = listOf(Settings.AUTOMATIC) + CallRecorder.selectableSources
        options.action(R.string.audio_source, getString(audioSourceName(settings.audioSource))) {
            choose(
                R.string.audio_source,
                sources.map { getString(audioSourceName(it)) },
                sources.indexOf(settings.audioSource),
            ) { settings.audioSource = sources[it] }
        }
        showShizuku()
    }

    private fun showShizuku() {
        val state = ShizukuLink.state(this)
        val text = when (state) {
            ShizukuLink.State.UNSUPPORTED -> R.string.shizuku_unsupported
            ShizukuLink.State.NOT_INSTALLED -> R.string.shizuku_not_installed
            ShizukuLink.State.NOT_RUNNING -> R.string.shizuku_not_running
            ShizukuLink.State.NOT_ALLOWED -> R.string.shizuku_not_allowed
            ShizukuLink.State.READY -> R.string.shizuku_ready
        }
        when (state) {
            ShizukuLink.State.READY -> options.switch(R.string.shizuku, text, settings.useShizuku) {
                settings.useShizuku = it
                true
            }
            ShizukuLink.State.UNSUPPORTED -> options.action(R.string.shizuku, getString(text))
            else -> options.action(R.string.shizuku, getString(text), R.drawable.ic_next) { setUpShizuku(state) }
        }
    }

    private fun setUpShizuku(state: ShizukuLink.State) {
        // Anyone who sets Shizuku up for this app wants to use it.
        settings.useShizuku = true
        when (state) {
            ShizukuLink.State.NOT_ALLOWED -> ShizukuLink.requestPermission()
            ShizukuLink.State.NOT_RUNNING ->
                packageManager.getLaunchIntentForPackage(ShizukuLink.PACKAGE)?.let(::startActivity)
            else -> try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            } catch (_: ActivityNotFoundException) {
                // There is no browser on this phone.
            }
        }
    }

    private fun showStorage() {
        options.section(R.string.section_storage)
        options.action(R.string.auto_delete, autoDeleteText(settings.autoDeleteDays)) {
            choose(
                R.string.auto_delete,
                AUTO_DELETE_DAYS.map(::autoDeleteText),
                AUTO_DELETE_DAYS.indexOf(settings.autoDeleteDays),
            ) {
                settings.autoDeleteDays = AUTO_DELETE_DAYS[it]
                app.store.deleteOlderThan(settings.autoDeleteDays)
            }
        }
        options.switch(R.string.app_lock, R.string.app_lock_help, settings.appLock, ::setAppLock)
    }

    private fun setAppLock(enabled: Boolean): Boolean {
        if (enabled && !getSystemService(KeyguardManager::class.java).isDeviceSecure) {
            Toast.makeText(this, R.string.app_lock_unavailable, Toast.LENGTH_LONG).show()
            return false
        }
        settings.appLock = enabled
        unlocked = true
        if (enabled) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE)
        return true
    }

    private fun showAppOptions() {
        options.section(R.string.section_app)
        if (Build.VERSION.SDK_INT >= 33) {
            options.action(R.string.language, getString(R.string.language_help), R.drawable.ic_next) {
                startActivity(Intent(ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
        options.action(R.string.setup, getString(R.string.setup_help), R.drawable.ic_next) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
    }

    private fun autoDeleteText(days: Int) =
        if (days == 0) getString(R.string.auto_delete_never) else getString(R.string.auto_delete_days, days)

    private fun choose(title: Int, labels: List<String>, selected: Int, onChosen: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, index ->
                onChosen(index)
                dialog.dismiss()
                showOptions()
            }
            .show()
    }

    private companion object {
        val AUTO_DELETE_DAYS = listOf(0, 30, 60, 90)
    }
}
