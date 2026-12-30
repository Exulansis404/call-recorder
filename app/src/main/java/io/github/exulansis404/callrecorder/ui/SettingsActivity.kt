package io.github.exulansis404.callrecorder.ui

import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import io.github.exulansis404.callrecorder.BuildConfig
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.RecorderService
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Settings
import io.github.exulansis404.callrecorder.notice.CountryRules
import io.github.exulansis404.callrecorder.notice.Rule
import io.github.exulansis404.callrecorder.pause.ForegroundApp
import io.github.exulansis404.callrecorder.pause.SecureSettings
import io.github.exulansis404.callrecorder.record.CallRecorder
import io.github.exulansis404.callrecorder.update.UpdatePrompt
import io.github.exulansis404.callrecorder.update.Updater
import java.util.Locale

/** The settings: a short first page, and one page for each group. */
class SettingsActivity : BaseActivity() {
    private enum class Page(val title: Int, val icon: Int) {
        WHEN(R.string.settings_when, R.drawable.ic_clock),
        CALLS(R.string.section_automatic, R.drawable.ic_call),
        SOUND(R.string.section_quality, R.drawable.ic_sound),
        STORAGE(R.string.section_storage, R.drawable.ic_lock),
        LOOK(R.string.settings_look, R.drawable.ic_palette),
        HELP(R.string.settings_help, R.drawable.ic_help),
    }

    /** Null on the first page. */
    private var page: Page? = null

    private lateinit var options: OptionList
    private val settings: Settings
        get() = app.settings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        page = intent.getStringExtra(PAGE)?.let(Page::valueOf)
        setTitle(page?.title ?: R.string.settings)
        options = OptionList(findViewById(R.id.options))
    }

    override fun onResume() {
        super.onResume()
        showOptions()
    }

    private fun showOptions() {
        options.clear()
        options.card()
        when (page) {
            null -> showFirstPage()
            Page.WHEN -> showWhen()
            Page.CALLS -> showCalls()
            Page.SOUND -> showSound()
            Page.STORAGE -> showStorage()
            Page.LOOK -> showLook()
            Page.HELP -> showHelp()
        }
    }

    private fun showFirstPage() {
        val email = if (app.account.signedIn) app.account.email else getString(R.string.sign_in_needed)
        options.link(R.string.account, email, R.drawable.ic_person) {
            startActivity(Intent(this, AccountActivity::class.java))
        }
        options.card()
        showMainSwitch()
        options.card()
        for (page in Page.entries) {
            options.link(page.title, summary(page), page.icon) {
                startActivity(Intent(this, SettingsActivity::class.java).putExtra(PAGE, page.name))
            }
        }
    }

    /** What is chosen on a page. */
    private fun summary(page: Page): String = when (page) {
        Page.WHEN -> getString(callStartName(settings.askFirst))
        Page.CALLS -> CallSource.entries.filter(settings::autoRecord).joinToString { getString(callName(it)) }
        Page.SOUND -> withState(R.string.clear_sound, settings.clearSound)
        Page.STORAGE -> getString(R.string.auto_delete) + ": " + autoDeleteText(settings.autoDeleteDays) + "\n" +
            withState(R.string.app_lock, settings.appLock)
        Page.LOOK -> getString(appearanceName(settings.themeMode)) + " · " + Languages.name(this)
        Page.HELP -> updateText()
    }

    private fun withState(title: Int, on: Boolean) =
        getString(title) + ": " + getString(if (on) R.string.state_on else R.string.state_off)

    private fun showMainSwitch() {
        val off = CountryRules.here(this) == Rule.OFF
        val recording = settings.callRecording && !off
        options.switch(
            R.string.call_recording,
            when {
                off -> R.string.country_off
                recording && settings.askFirst -> R.string.call_recording_ask
                recording -> R.string.call_recording_on
                else -> R.string.call_recording_off
            },
            recording,
            locked = off,
        ) {
            settings.callRecording = it
            if (!it) RecorderService.instance?.stopRecording()
            showOptions()
            false
        }
        options.lead(R.drawable.ic_mic)
    }

    private fun showWhen() {
        val country = CountryRules.country(this)
        val rule = CountryRules.here(this)
        val off = rule == Rule.OFF
        val notice = !off && (rule == Rule.NOTICE || settings.callNotice)
        val modes = listOf(false, true)
        options.action(R.string.call_start, getString(callStartName(settings.askFirst))) {
            choose(R.string.call_start, modes.map { getString(callStartName(it)) }, modes.indexOf(settings.askFirst)) {
                settings.askFirst = modes[it]
            }
        }
        options.switch(R.string.skip_empty, R.string.skip_empty_help, settings.skipEmpty) {
            settings.skipEmpty = it
            true
        }
        options.switch(
            R.string.call_notice,
            when {
                off -> R.string.call_notice_unneeded
                rule == Rule.NOTICE -> R.string.call_notice_locked
                notice -> R.string.call_notice_on
                else -> R.string.call_notice_off
            },
            notice,
            locked = rule != Rule.FREE,
        ) { on ->
            if (!on && country == UNCLEAR_LAW) confirmWithoutNotice() else setNotice(on)
            false
        }
        options.text(
            if (country == null) getString(R.string.country_unknown)
            else getString(R.string.country_here, Locale("", country).displayCountry),
        )
    }

    private fun callStartName(ask: Boolean) = if (ask) R.string.call_start_ask else R.string.call_start_auto

    private fun setNotice(on: Boolean) {
        settings.callNotice = on
        if (on) RecorderService.instance?.prepareNotice()
        showOptions()
    }

    private fun confirmWithoutNotice() {
        AlertDialog.Builder(this)
            .setTitle(R.string.call_notice)
            .setMessage(R.string.call_notice_unclear)
            .setPositiveButton(R.string.keep_on, null)
            .setNegativeButton(R.string.turn_off) { _, _ -> setNotice(false) }
            .show()
    }

    private fun showCalls() {
        for (source in CallSource.entries) {
            options.switch(callName(source), null, settings.autoRecord(source)) {
                settings.setAutoRecord(source, it)
                true
            }
        }
        options.card()
        options.action(R.string.skip_list, getString(R.string.skip_list_help), R.drawable.ic_next) {
            startActivity(Intent(this, SkipListActivity::class.java))
        }
    }

    private fun callName(source: CallSource) = if (source == CallSource.PHONE) R.string.phone_calls else source.label

    private fun showSound() {
        showClearSound()
        options.card()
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
    }

    private fun showClearSound() {
        val text = when {
            !ClearSound.supported -> R.string.clear_sound_unsupported
            settings.clearSoundReady -> R.string.clear_sound_ready
            else -> R.string.clear_sound_help
        }
        if (!ClearSound.supported) {
            options.action(R.string.clear_sound, getString(text))
        } else {
            options.switch(R.string.clear_sound, text, settings.clearSound) { on ->
                settings.clearSound = on
                if (on) {
                    startActivity(Intent(this, ClearSoundActivity::class.java))
                } else if (settings.keepClearSound) {
                    ClearSoundKeeper.setEnabled(this, false)
                }
                true
            }
            options.action(R.string.clear_sound_setup, getString(R.string.clear_sound_setup_help), R.drawable.ic_next) {
                startActivity(Intent(this, ClearSoundActivity::class.java))
            }
        }
    }

    private fun showStorage() {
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
        options.switch(R.string.app_lock, R.string.app_lock_help, settings.appLock, onChange = ::setAppLock)
        showPause()
    }

    private fun showPause() {
        options.card()
        options.switch(R.string.pause_title, R.string.pause_help, settings.pauseForApps) {
            settings.pauseForApps = it
            showOptions()
            true
        }
        if (!settings.pauseForApps) return
        val chosen = settings.pauseApps.size
        options.action(
            R.string.pause_apps,
            if (chosen == 0) getString(R.string.pause_apps_none) else getString(R.string.pause_apps_count, chosen),
            R.drawable.ic_next,
        ) { startActivity(Intent(this, SensitiveAppsActivity::class.java)) }
        when {
            !SecureSettings.canWrite(this) ->
                options.action(R.string.pause_needs_pairing, getString(R.string.pause_needs_pairing_help), R.drawable.ic_next) {
                    startActivity(Intent(this, ClearSoundActivity::class.java))
                }
            !ForegroundApp.hasAccess(this) ->
                options.action(R.string.pause_usage, getString(R.string.pause_usage_help), R.drawable.ic_next, ::openUsageAccess)
        }
        options.text(R.string.pause_tile_help)
    }

    private fun openUsageAccess() = try {
        startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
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

    private fun showLook() {
        val palettes = Palette.entries
        val palette = Palette.of(settings.palette)
        options.action(R.string.color_theme, getString(palette.label)) {
            choose(R.string.color_theme, palettes.map { getString(it.label) }, palettes.indexOf(palette)) {
                settings.palette = palettes[it].id
                recreate()
            }
        }
        options.action(R.string.appearance, getString(appearanceName(settings.themeMode))) {
            val modes = listOf(Settings.THEME_SYSTEM, Settings.THEME_LIGHT, Settings.THEME_DARK)
            AlertDialog.Builder(this)
                .setTitle(R.string.appearance)
                .setSingleChoiceItems(
                    modes.map { getString(appearanceName(it)) }.toTypedArray(),
                    modes.indexOf(settings.themeMode),
                ) { dialog, index ->
                    dialog.dismiss()
                    if (settings.themeMode != modes[index]) {
                        settings.themeMode = modes[index]
                        recreate()
                    }
                }
                .show()
        }
        options.action(R.string.language, Languages.name(this), R.drawable.ic_next) { Languages.choose(this) }
    }

    private fun showHelp() {
        options.action(R.string.setup, getString(R.string.setup_help), R.drawable.ic_next) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
        options.action(R.string.battery_title, getString(R.string.battery_help), R.drawable.ic_next) {
            startActivity(Intent(this, BatteryActivity::class.java))
        }
        if (app.account.signedIn) {
            options.action(R.string.report, getString(R.string.report_help), R.drawable.ic_next) { ReportDialog.show(this) }
        }
        options.action(R.string.update_check, updateText(), null, ::checkForUpdate)
        options.action(R.string.terms_open, getString(R.string.terms_open_help), R.drawable.ic_next) {
            startActivity(Intent(this, TermsActivity::class.java))
        }
        options.action(R.string.about, getString(R.string.about_sub), R.drawable.ic_next) {
            startActivity(Intent(this, AboutActivity::class.java))
        }
    }

    private fun updateText() = Updater.available?.let { getString(R.string.update_ready, it.name) }
        ?: getString(R.string.update_current, BuildConfig.VERSION_NAME)

    private fun checkForUpdate() {
        Toast.makeText(this, R.string.please_wait, Toast.LENGTH_SHORT).show()
        Updater.check(maxAgeMs = 0) { reached ->
            if (isDestroyed) return@check
            showOptions()
            val info = Updater.available
            when {
                !reached -> Toast.makeText(this, R.string.no_connection, Toast.LENGTH_LONG).show()
                info != null -> UpdatePrompt.show(this, info)
                else -> Toast.makeText(this, R.string.update_none, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun appearanceName(mode: Int) = when (mode) {
        Settings.THEME_LIGHT -> R.string.appearance_light
        Settings.THEME_DARK -> R.string.appearance_dark
        else -> R.string.appearance_system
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
        const val PAGE = "page"
        val AUTO_DELETE_DAYS = listOf(0, 30, 60, 90)

        /** Bangladesh, where no court has decided yet whether the other person must know. */
        const val UNCLEAR_LAW = "BD"
    }
}
