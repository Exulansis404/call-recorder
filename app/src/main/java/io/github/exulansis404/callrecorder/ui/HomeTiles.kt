package io.github.exulansis404.callrecorder.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.data.Settings
import io.github.exulansis404.callrecorder.pause.ManualPause

/** A shortcut the user can place on the home screen: either an on/off toggle or a link to a screen. */
class HomeTile(
    val id: String,
    val titleRes: Int,
    val toggle: Toggle? = null,
    val open: (Activity) -> Unit,
) {
    class Toggle(
        val onRes: Int,
        val offRes: Int,
        val get: (Settings) -> Boolean,
        val set: (Settings, Boolean) -> Unit,
        /** When turning ON isn't possible yet, the reason to show instead of flipping it. */
        val guard: ((Context) -> Int?)? = null,
    )
}

/** Every shortcut the user can pick for a home tile. The first two are the defaults. */
object HomeTiles {
    val all: List<HomeTile> = listOf(
        HomeTile(
            "clear_sound", R.string.clear_sound,
            HomeTile.Toggle(
                R.string.dash_both_sides, R.string.state_off, { it.clearSound }, { s, v -> s.clearSound = v },
                guard = { if (ClearSound.methodReady(it)) null else R.string.both_needs_setup },
            ),
            { it.start(ClearSoundActivity::class.java) },
        ),
        HomeTile(
            "auto_record", R.string.dash_auto_record,
            HomeTile.Toggle(R.string.dash_all_calls, R.string.state_off, { it.callRecording }, { s, v -> s.callRecording = v }),
            { it.start(SettingsActivity::class.java) },
        ),
        HomeTile(
            "notice", R.string.call_notice,
            HomeTile.Toggle(R.string.state_on, R.string.state_off, { it.callNotice }, { s, v -> s.callNotice = v }),
            { it.start(SettingsActivity::class.java) },
        ),
        HomeTile(
            "ask_each", R.string.dash_ask,
            HomeTile.Toggle(R.string.state_on, R.string.state_off, { it.askFirst }, { s, v -> s.askFirst = v }),
            { it.start(SettingsActivity::class.java) },
        ),
        HomeTile(
            "skip_empty", R.string.skip_empty,
            HomeTile.Toggle(R.string.state_on, R.string.state_off, { it.skipEmpty }, { s, v -> s.skipEmpty = v }),
            { it.start(SettingsActivity::class.java) },
        ),
        HomeTile(
            "speaker", R.string.speaker_reminder,
            HomeTile.Toggle(R.string.state_on, R.string.state_off, { it.speakerReminder }, { s, v -> s.speakerReminder = v }),
            { it.start(SettingsActivity::class.java) },
        ),
        HomeTile(
            "pause", R.string.pause_title,
            HomeTile.Toggle(
                R.string.state_on, R.string.state_off, { it.pauseForApps }, { s, v -> s.pauseForApps = v },
                guard = { if (ManualPause.canPause(it)) null else R.string.autopause_needs_setup },
            ),
            { it.start(SensitiveAppsActivity::class.java) },
        ),
        HomeTile(
            "app_lock", R.string.app_lock,
            HomeTile.Toggle(R.string.state_on, R.string.state_off, { it.appLock }, { s, v -> s.appLock = v }),
            { it.start(SettingsActivity::class.java) },
        ),
        HomeTile("clear_setup", R.string.clear_sound_setup, null, { it.start(ClearSoundActivity::class.java) }),
        HomeTile("battery", R.string.battery_title, null, { it.start(BatteryActivity::class.java) }),
        HomeTile("test_phone", R.string.test_phone, null, { it.start(PhoneTestActivity::class.java) }),
    )

    fun byId(id: String): HomeTile = all.firstOrNull { it.id == id } ?: all.first()

    private fun Activity.start(target: Class<*>) = startActivity(Intent(this, target))
}
